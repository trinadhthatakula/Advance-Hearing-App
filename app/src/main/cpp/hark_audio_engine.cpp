#include "hark_audio_engine.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <oboe/FifoBuffer.h>
#include <sys/system_properties.h>
#include <cstdlib>
#include <ctime>

#define TAG "HarkAudioEngine"

namespace {
// Integer system property, for bench runs over adb (`setprop debug.hark.<name> <n>`).
// Returns `fallback` when unset. Never set on a user's phone in normal use.
int32_t debugProp(const char *name, int32_t fallback) {
    char value[PROP_VALUE_MAX] = {0};
    if (__system_property_get(name, value) <= 0) return fallback;
    return static_cast<int32_t>(atoi(value));
}

int64_t nowNanos() {
    timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}
} // namespace

// Oboe's official FullDuplexStream handles input/output synchronisation (drain, cushion,
// equilibrium) — the robust replacement for the old two-stream + FIFO design.
class HarkDuplex : public oboe::FullDuplexStream {
public:
    explicit HarkDuplex(HarkAudioEngine *engine) : mEngine(engine) {}
    oboe::DataCallbackResult onBothStreamsReady(
            const void *inputData, int numInputFrames,
            void *outputData, int numOutputFrames) override {
        return mEngine->processDuplex(static_cast<const float *>(inputData), numInputFrames,
                                      static_cast<float *>(outputData), numOutputFrames);
    }
private:
    HarkAudioEngine *mEngine;
};

HarkAudioEngine::HarkAudioEngine() = default;

HarkAudioEngine::~HarkAudioEngine() {
    stop();
}

bool HarkAudioEngine::start(int32_t sampleRate, int32_t framesPerBurst) {
    std::lock_guard<std::mutex> lock(mStreamLock);
    closeStreams();

    // The denoiser is a 48 kHz model, so the engine always runs at 48 kHz and lets Oboe
    // resample on the rare device whose native rate differs. The device-native rate that
    // Kotlin passes in is ignored on purpose.
    (void) sampleRate;
    (void) framesPerBurst;
    mSampleRate = kEngineSampleRate;
    mResampleAccumulator = 0;
    mPreviousXRuns = 0;

    // Whisper.cpp expects 16 kHz; 10 s capacity.
    mTranscriptionFifo = std::make_unique<oboe::FifoBuffer>(sizeof(float), 160000);

    // Each stream pair owns its callbacks, even if the platform delivers a late disconnect.
    mRoute = std::make_shared<MonitorRoute>();
    mDuplex = std::make_unique<HarkDuplex>(this);

    // ---- FULL-DUPLEX: open OUTPUT first; its callback is the FullDuplexStream ----
    oboe::AudioStreamBuilder outBuilder;
    outBuilder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(oboe::SharingMode::Exclusive)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo) // mono mic duplicated to L/R
            ->setSampleRate(kEngineSampleRate)
            ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
            // Route as MEDIA/MOVIE so the OS sends us to the LOUDSPEAKER (or wired/BT), never
            // the quiet call EARPIECE or a telephony path. (No usage => some OEMs pick earpiece.)
            ->setUsage(oboe::Usage::Media)
            ->setContentType(oboe::ContentType::Movie)
            ->setRoutingCallback(mRoute)
            ->setDataCallback(mDuplex.get())
            ->setErrorCallback(mRoute);

    if (mUseSessionEffects.load(std::memory_order_acquire)) {
        outBuilder.setSessionId(oboe::SessionId::Allocate);
    }

    // Optionally pin a specific OUTPUT device (e.g. force the phone speaker or a wired headset
    // while the mic is on a Bluetooth earbud) — separating mic and speaker kills feedback howl.
    int32_t outDev = mOutputDeviceId.load(std::memory_order_acquire);
    if (outDev > 0) outBuilder.setDeviceId(outDev);

    oboe::Result result = outBuilder.openStream(mOutStream);
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Error opening output stream: %s", oboe::convertToText(result));
        closeStreams();
        return false;
    }

    // AAudio reports the opened device. An OpenSL ES builder can echo the requested ID.
    if (mOutStream->usesAAudio()) {
        const auto devices = mOutStream->getDeviceIds();
        int32_t initial = -1;
        mRoute->device.compare_exchange_strong(initial, devices.size() == 1 ? devices.front() : 0);
    }
    int32_t actualRate = mOutStream->getSampleRate();
    int32_t outBurst = mOutStream->getFramesPerBurst();
    mSampleRate = actualRate;
    mOutStream->setBufferSizeInFrames(outBurst * 2);

    // DSP state. Configured here, off the audio hot path, once the real rate is known.
    mEnhancer.configure(actualRate, 1, true);  // denoise on a worker thread
    mEnhancer.setMode(mIsNoiseSuppressionEnabled.load(std::memory_order_acquire)
                          ? hark::NrMode::Rnnoise
                          : hark::NrMode::Off);
    mChain.configure(static_cast<float>(actualRate));
    mTapLp1.setLowPass(static_cast<float>(actualRate), 7000.0f, 0.5412f);
    mTapLp2.setLowPass(static_cast<float>(actualRate), 7000.0f, 1.3066f);
    mTapLp1.reset();
    mTapLp2.reset();

    mOutputSessionId = mUseSessionEffects.load(std::memory_order_acquire)
                       ? static_cast<int32_t>(mOutStream->getSessionId())
                       : -1;

    // ---- open INPUT second, with NO data callback (FullDuplexStream reads it) ----
    // Optionally pin a specific mic (e.g. the phone's built-in mic) instead of letting the
    // system route to a connected headset/BT mic. <=0 means auto/system default.
    const int32_t inDev = mInputDeviceId.load(std::memory_order_acquire);
    const int32_t inCapacity = mOutStream->getBufferCapacityInFrames() * 2;

    // Some phones refuse an input stream for a particular combination of pinned device,
    // exclusive sharing and buffer capacity (seen on a Redmi 2311DRK48I: ErrorInternal, after
    // which the app fell back to the plain Kotlin engine with none of this DSP). So step
    // down through safer requests rather than giving up on the first refusal.
    const auto inPerf = static_cast<oboe::PerformanceMode>(debugProp(
            "debug.hark.inperf", static_cast<int32_t>(oboe::PerformanceMode::LowLatency)));
    const auto inPreset = static_cast<oboe::InputPreset>(debugProp(
            "debug.hark.inpreset", static_cast<int32_t>(oboe::InputPreset::VoiceRecognition)));
    struct InputAttempt { bool pinDevice; bool exclusive; bool setCapacity; };
    const InputAttempt attempts[] = {
            {true,  true,  true},
            {true,  false, true},
            {false, true,  true},
            {false, false, true},
            {false, false, false},
    };
    result = oboe::Result::ErrorInternal;
    for (const InputAttempt &at : attempts) {
        if (at.pinDevice && inDev <= 0) continue;   // nothing to pin: same as the unpinned try
        oboe::AudioStreamBuilder inBuilder;
        inBuilder.setDirection(oboe::Direction::Input)
                ->setPerformanceMode(inPerf)
                ->setSharingMode(at.exclusive ? oboe::SharingMode::Exclusive
                                              : oboe::SharingMode::Shared)
                ->setFormat(oboe::AudioFormat::Float)
                ->setChannelCount(oboe::ChannelCount::Mono)
                ->setSampleRate(actualRate)
                ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
                // NOT VoiceCommunication: that routes through the telephony/comms path, which
                // (with our playback active) makes the OS mute the uplink mic — the cause of
                // the silent/flat-waveform bug. VoiceRecognition captures ambient with minimal
                // processing and is widely supported.
                ->setInputPreset(inPreset)
                ->setErrorCallback(mRoute);
        if (at.setCapacity) inBuilder.setBufferCapacityInFrames(inCapacity);
        if (at.pinDevice) inBuilder.setDeviceId(inDev);

        result = inBuilder.openStream(mInStream);
        __android_log_print(result == oboe::Result::OK ? ANDROID_LOG_INFO : ANDROID_LOG_WARN, TAG,
                            "Input open (device=%d exclusive=%d capacity=%d): %s",
                            at.pinDevice ? inDev : -1, at.exclusive ? 1 : 0,
                            at.setCapacity ? inCapacity : -1, oboe::convertToText(result));
        if (result == oboe::Result::OK) break;
        mInStream.reset();
    }
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "Error opening input stream: %s", oboe::convertToText(result));
        closeStreams();
        return false;
    }
    __android_log_print(ANDROID_LOG_INFO, TAG,
                        "Streams open: rate=%d outBurst=%d inBurst=%d inDevice=%d outDevice=%d "
                        "inPerf=%d inPreset=%d inRate=%d inAAudio=%d outAAudio=%d",
                        actualRate, outBurst, mInStream->getFramesPerBurst(),
                        mInStream->getDeviceId(), mOutStream->getDeviceId(),
                        static_cast<int>(mInStream->getPerformanceMode()),
                        static_cast<int>(mInStream->getInputPreset()), mInStream->getSampleRate(),
                        mInStream->usesAAudio() ? 1 : 0, mOutStream->usesAAudio() ? 1 : 0);
    mStatCallbacks.store(0);
    mStatInFrames.store(0);
    mStatOutFrames.store(0);
    mStatShortReads.store(0);
    mStatBusyNanos.store(0);
    mStatMaxNanos.store(0);
    mStatLate.store(0);
    mDebugBypass = debugProp("debug.hark.bypass", 0);
    mStartNanos = nowNanos();

    mDuplex->setSharedInputStream(mInStream);
    mDuplex->setSharedOutputStream(mOutStream);
    mDuplex->setNumInputBurstsCushion(1); // stability over absolute-lowest latency

    result = mDuplex->start(); // starts input then output, with drain/cushion warm-up
    if (result != oboe::Result::OK) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "FullDuplex start failed: %s", oboe::convertToText(result));
        closeStreams();
        return false;
    }
    return true;
}

void HarkAudioEngine::stop() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    closeStreams();
}

void HarkAudioEngine::logStreamStats() {
    const int64_t cb = mStatCallbacks.load();
    if (cb == 0 || mStartNanos == 0) return;
    const double secs = static_cast<double>(nowNanos() - mStartNanos) / 1e9;
    const int64_t in = mStatInFrames.load(), out = mStatOutFrames.load();
    int32_t inX = -1, outX = -1;
    if (mInStream) { auto r = mInStream->getXRunCount(); if (r) inX = r.value(); }
    if (mOutStream) { auto r = mOutStream->getXRunCount(); if (r) outX = r.value(); }
    __android_log_print(ANDROID_LOG_INFO, TAG,
                        "Stream stats: %.2f s, callbacks=%lld, inFrames=%lld (%.0f/s), "
                        "outFrames=%lld (%.0f/s), shortReads=%lld, inXRuns=%d, outXRuns=%d, "
                        "cpu=%.1f%% of real time, slowest callback=%.2f ms, late callbacks=%lld, bypass=%d, "
                        "denoiserMissedFrames=%lld",
                        secs, static_cast<long long>(cb), static_cast<long long>(in),
                        secs > 0 ? in / secs : 0.0, static_cast<long long>(out),
                        secs > 0 ? out / secs : 0.0,
                        static_cast<long long>(mStatShortReads.load()), inX, outX,
                        secs > 0 ? 100.0 * (mStatBusyNanos.load() / 1e9) / secs : 0.0,
                        mStatMaxNanos.load() / 1e6, static_cast<long long>(mStatLate.load()),
                        mDebugBypass, static_cast<long long>(mEnhancer.missedFrames()));
    mStartNanos = 0;
}

void HarkAudioEngine::closeStreams() {
    logStreamStats();
    if (mDuplex && mInStream && mOutStream) mDuplex->stop();
    if (mOutStream) { mOutStream->stop(); mOutStream->close(); mOutStream.reset(); }
    if (mInStream) { mInStream->stop(); mInStream->close(); mInStream.reset(); }
    mRoute->device.store(-1);
    mApprovedDevice.store(0);
    mPlaybackLevel.store(0);
    mDuplex.reset();   // releases its shared_ptr copies of the streams
    mEnhancer.shutdown();
    mInputRec.stop();
    mOutputRec.stop();
    mTranscriptionFifo.reset();
    mFifoBuffer.reset();
    mOutputSessionId = -1;
}

int32_t HarkAudioEngine::readTranscriptionData(float *target, int32_t numFrames) {
    if (!mTranscriptionFifo) return 0;
    return mTranscriptionFifo->read(target, numFrames);
}

float HarkAudioEngine::getTranscriptionLevel() {
    return mTranscriptionLevel.load(std::memory_order_acquire);
}
float HarkAudioEngine::getSoundHue() {
    return mSoundHue.load(std::memory_order_acquire);
}

void HarkAudioEngine::setMicrophoneGain(float gain) { mGain.store(gain, std::memory_order_release); }
void HarkAudioEngine::setInputGain(float gain) { mInputGain.store(gain, std::memory_order_release); }
void HarkAudioEngine::setInputDeviceId(int32_t deviceId) { mInputDeviceId.store(deviceId, std::memory_order_release); }
void HarkAudioEngine::setOutputDeviceId(int32_t deviceId) { mOutputDeviceId.store(deviceId, std::memory_order_release); }
void HarkAudioEngine::setAmbientGain(float gain) { mAmbientGain.store(gain, std::memory_order_release); }
void HarkAudioEngine::setNoiseSuppressionEnabled(bool enabled) {
    setNoiseSuppressionLevel(enabled ? 1.0f : 0.0f);
}
void HarkAudioEngine::setNoiseSuppressionLevel(float amount) {
    if (amount < 0.0f) amount = 0.0f;
    if (amount > 1.0f) amount = 1.0f;
    mNoiseSuppressionAmount.store(amount, std::memory_order_release);
    bool on = amount > 0.001f;
    mIsNoiseSuppressionEnabled.store(on, std::memory_order_release);
    // RNNoise only (never stack two suppressors). The slider sets the depth of the
    // dry/wet mix and of the speech gate in dsp/speech_chain.h; neither can mute speech.
    mEnhancer.setMode(on ? hark::NrMode::Rnnoise : hark::NrMode::Off);
}
void HarkAudioEngine::setEarBalance(float balance) {
    if (balance < -1.0f) balance = -1.0f;
    if (balance > 1.0f) balance = 1.0f;
    mEarBalance.store(balance, std::memory_order_release);
}
void HarkAudioEngine::setNoiseGateThreshold(float threshold) {
    mNoiseGateThreshold.store(threshold, std::memory_order_release);
}
void HarkAudioEngine::setDynamicsProcessingEnabled(bool enabled) {
    setDynamicsLevel(enabled ? 1.0f : 0.0f);
}
void HarkAudioEngine::setDynamicsLevel(float amount) {
    if (amount < 0.0f) amount = 0.0f;
    if (amount > 1.0f) amount = 1.0f;
    mDynamicsAmount.store(amount, std::memory_order_release);
    mIsDynamicsProcessingEnabled.store(amount > 0.001f, std::memory_order_release);
}
void HarkAudioEngine::setProximityFocus(float focus) {
    if (focus < -1.0f) focus = -1.0f;
    if (focus > 1.0f) focus = 1.0f;
    mProximityFocus.store(focus, std::memory_order_release);
}
void HarkAudioEngine::setOwnVoiceReduction(float amount) {
    if (amount < 0.0f) amount = 0.0f;
    if (amount > 1.0f) amount = 1.0f;
    mOwnVoiceAmount.store(amount, std::memory_order_release);
}
void HarkAudioEngine::setUseSessionEffects(bool enabled) {
    mUseSessionEffects.store(enabled, std::memory_order_release);
}
int32_t HarkAudioEngine::getOutputSessionId() const {
    return mOutputSessionId;
}
bool HarkAudioEngine::startRecording(const char *micPath, const char *outPath, int32_t rate) {
    (void) rate; // the WAV header must carry the rate the engine really runs at
    std::lock_guard<std::mutex> lock(mStreamLock);
    if (!mOutStream) return false;
    bool a = mInputRec.start(micPath, static_cast<uint32_t>(mSampleRate));
    if (!a) return false;
    bool b = mOutputRec.start(outPath, static_cast<uint32_t>(mSampleRate));
    if (!b) mInputRec.stop();
    return b;
}
void HarkAudioEngine::stopRecording() {
    std::lock_guard<std::mutex> lock(mStreamLock);
    mInputRec.stop();
    mOutputRec.stop();
}
bool HarkAudioEngine::isRecording() const {
    return mInputRec.active() || mOutputRec.active();
}
void HarkAudioEngine::setTranscriptModeEnabled(bool enabled) {
    mIsTranscriptModeEnabled.store(enabled, std::memory_order_release);
}

// Feed the 16 kHz transcription tap + update the RMS level meter from mic input.
void HarkAudioEngine::tapTranscription(const float *input, int32_t numFrames) {
    float inGain = mInputGain.load(std::memory_order_acquire);
    // Fixed +20 dB for Whisper (phone mics capture speech around -50 dBFS). Deliberately
    // independent of the Boost slider: boost is for the listener, and feeding it to
    // Whisper clipped the caption audio at high boost.
    float transcriptionGain = inGain * 10.0f;
    int32_t n = std::min(numFrames, kMaxFrames);
    float rawSum = 0.0f;
    int crossings = 0;
    for (int i = 0; i < n; ++i) {
        float s = input[i];
        // Low-pass at 7 kHz before decimating to 16 kHz, so content above 8 kHz does not
        // fold back into the speech band.
        float lp = mTapLp2.process(mTapLp1.process(s));
        mGainedBuffer[i] = std::clamp(lp * transcriptionGain, -1.0f, 1.0f);
        float gi = s * inGain;                      // level meter reflects MIC input gain
        rawSum += gi * gi;                          // (so the mic waveform grows with mic gain)
        int sign = (s > 0.0f) ? 1 : (s < 0.0f ? -1 : mPrevSign);
        if (sign != 0 && mPrevSign != 0 && sign != mPrevSign) crossings++;
        if (sign != 0) mPrevSign = sign;
    }
    // Zero-crossing rate -> sound-character hue. High ZCR (broadband noise/hiss) -> high hue;
    // low ZCR (tonal music / voiced speech) -> low hue. Smoothed so a given sound is stable.
    if (n > 0) {
        float zcr = static_cast<float>(crossings) / static_cast<float>(n); // ~0..0.5
        float hue = zcr * 2.5f;
        if (hue > 1.0f) hue = 1.0f;
        float curHue = mSoundHue.load(std::memory_order_acquire);
        mSoundHue.store(curHue * 0.85f + hue * 0.15f, std::memory_order_release);
    }
    // Level meter reflects the actual mic input (independent of Boost), so the
    // waveform stays responsive and never saturates when the gain is cranked.
    float rms = (n > 0) ? std::sqrt(rawSum / static_cast<float>(n)) : 0.0f;
    float alpha = 0.1f;
    float cur = mTranscriptionLevel.load(std::memory_order_acquire);
    mTranscriptionLevel.store(cur * (1.0f - alpha) + rms * alpha, std::memory_order_release);
    pushToTranscriptionFifo(mGainedBuffer, n);
}

oboe::DataCallbackResult HarkAudioEngine::processDuplex(
        const float *input, int numInputFrames,
        float *output, int numOutputFrames) {

    int32_t channels = mOutStream ? mOutStream->getChannelCount() : 2;
    if (channels < 1) channels = 1;

    const int64_t cbStart = nowNanos();
    struct CallbackTimer {
        HarkAudioEngine *e; int64_t t0; int frames; int32_t rate;
        ~CallbackTimer() {
            const int64_t dt = nowNanos() - t0;
            e->mStatBusyNanos.fetch_add(dt, std::memory_order_relaxed);
            if (dt > e->mStatMaxNanos.load(std::memory_order_relaxed)) e->mStatMaxNanos.store(dt, std::memory_order_relaxed);
            if (dt > static_cast<int64_t>(frames) * 1000000000LL / rate) e->mStatLate.fetch_add(1, std::memory_order_relaxed);
        }
    } cbTimer{this, cbStart, numOutputFrames, mSampleRate > 0 ? mSampleRate : 48000};
    mStatCallbacks.fetch_add(1, std::memory_order_relaxed);
    mStatInFrames.fetch_add(numInputFrames > 0 ? numInputFrames : 0, std::memory_order_relaxed);
    mStatOutFrames.fetch_add(numOutputFrames, std::memory_order_relaxed);
    if (numInputFrames < numOutputFrames) mStatShortReads.fetch_add(1, std::memory_order_relaxed);

    // FullDuplexStream already silenced `output`. n = frames we can actually process.
    int n = std::min(std::min(numInputFrames, numOutputFrames), kMaxFrames);
    if (n <= 0 || input == nullptr) {
        mPlaybackLevel.store(0);
        return oboe::DataCallbackResult::Continue;
    }

    // Transcription tap + level meter from the raw mic.
    tapTranscription(input, n);
    mInputRec.push(input, n);   // record raw mic (no-op unless recording)

    if (mIsTranscriptModeEnabled.load(std::memory_order_acquire)) {
        mPlaybackLevel.store(0);
        return oboe::DataCallbackResult::Continue; // monitor stays silent in transcript mode
    }

    // Input-gain slider first, so the denoiser and every level threshold downstream see
    // the mic at the level the user dialled in.
    float inGain = mInputGain.load(std::memory_order_acquire);
    for (int i = 0; i < n; ++i) mInBuf[i] = std::clamp(input[i] * inGain, -1.0f, 1.0f);

    // Denoise. mDryBuf comes back delayed to line up with mWetBuf, so the chain can mix them.
    if (mDebugBypass >= 1) {
        for (int i = 0; i < n; ++i) { mDryBuf[i] = mInBuf[i]; mWetBuf[i] = mInBuf[i]; }
    } else {
        mEnhancer.process(mInBuf, mDryBuf, mWetBuf, n);
    }

    hark::ChainParams params;
    params.nsAmount = mNoiseSuppressionAmount.load(std::memory_order_acquire);
    params.dynAmount = mDynamicsAmount.load(std::memory_order_acquire);
    params.makeupGain = mGain.load(std::memory_order_acquire);
    params.earBalance = mEarBalance.load(std::memory_order_acquire);
    params.proximityFocus = mProximityFocus.load(std::memory_order_acquire);
    params.ambientGain = mAmbientGain.load(std::memory_order_acquire);
    params.speechProb = mEnhancer.speechProbability();
    params.ownVoiceAmount = mOwnVoiceAmount.load(std::memory_order_acquire);
    params.denoiserActive = mDebugBypass == 0 && mEnhancer.latencyFrames() > 0;
    if (mDebugBypass >= 2) {
        for (int i = 0; i < n; ++i) { mOutL[i] = mInBuf[i]; mOutR[i] = mInBuf[i]; }
    } else {
        mChain.process(mDryBuf, mWetBuf, n, params, mOutL, mOutR);
    }

    // A muted stream may still record the processed signal. The playback meter stays at zero.
    const int32_t route = routedOutput();
    const bool muted = route <= 0 || route != mApprovedDevice.load();
    float peak = 0.0f;
    for (int i = 0; i < n; ++i) {
        float l = mOutL[i];
        float r = mOutR[i];
        mMonoOut[i] = 0.5f * (l + r); // mono copy for the output recorder
        if (muted) continue;          // output buffer was already zeroed by FullDuplexStream
        peak = std::max(peak, std::max(std::abs(l), std::abs(r)));
        if (channels >= 2) {
            output[i * channels] = l;
            output[i * channels + 1] = r;
            for (int c = 2; c < channels; ++c) output[i * channels + c] = l;
        } else {
            output[i] = 0.5f * (l + r);
        }
    }
    mPlaybackLevel.store(peak);
    mOutputRec.push(mMonoOut, n);  // record processed output (no-op unless recording)
    // Frames beyond n are already silent (FullDuplexStream memset the output buffer).

    if (mOutStream) {
        auto xr = mOutStream->getXRunCount();
        if (xr && xr.value() > mPreviousXRuns) {
            mPreviousXRuns = xr.value();
            int32_t newSize = mOutStream->getBufferSizeInFrames() + mOutStream->getFramesPerBurst();
            mOutStream->setBufferSizeInFrames(newSize);
        }
    }

    return oboe::DataCallbackResult::Continue;
}

void HarkAudioEngine::pushToTranscriptionFifo(const float* data, int32_t numFrames) {
    if (!mTranscriptionFifo || !data || numFrames <= 0) return;

    double skip = (double)mSampleRate / 16000.0;
    int32_t resampledCount = 0;

    while (mResampleAccumulator < (double)numFrames) {
        int index = (int)mResampleAccumulator;
        if (index >= 0 && index < numFrames) {
            mResampleBuffer[resampledCount++] = data[index];
            if (resampledCount >= kMaxFrames) break;
        }
        mResampleAccumulator += skip;
    }
    mResampleAccumulator -= (double)numFrames;

    if (resampledCount > 0) {
        // Only the inference worker drains this single-reader FIFO.
        mTranscriptionFifo->write(mResampleBuffer, resampledCount);
    }
}

void MonitorRoute::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    disconnected.store(true);
    __android_log_print(ANDROID_LOG_ERROR, TAG, "Stream error: %s", oboe::convertToText(error));
}
