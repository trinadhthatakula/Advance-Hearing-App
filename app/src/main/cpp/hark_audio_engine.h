#ifndef HARK_AUDIO_ENGINE_H
#define HARK_AUDIO_ENGINE_H

#include <oboe/Oboe.h>
#include <oboe/FullDuplexStream.h>
#include <mutex>
#include <atomic>
#include <memory>
#include <cstdint>
#include <vector>
#include "enhance/audio_enhancer.h"
#include "dsp/speech_chain.h"
#include "wav_recorder.h"

namespace oboe {
    class FifoBuffer;
}

// Updated by Oboe on in-place route changes. Unknown and mirrored routes stay silent.
class MonitorRoute : public oboe::AudioStreamRoutingCallback, public oboe::AudioStreamErrorCallback {
public:
    std::atomic<int32_t> device{-1};
    std::atomic<bool> disconnected{false};
    void onErrorAfterClose(oboe::AudioStream*, oboe::Result error) override;
    void onRoutingChanged(oboe::AudioStream*, const int32_t* ids, int32_t count) override {
        device.store(count == 1 ? ids[0] : 0);
    }
};

class HarkDuplex; // FullDuplexStream subclass defined in the .cpp

class HarkAudioEngine {
public:
    HarkAudioEngine();
    ~HarkAudioEngine();

    bool start(int32_t sampleRate, int32_t framesPerBurst);
    void stop();

    int32_t readTranscriptionData(float *target, int32_t numFrames);
    float getTranscriptionLevel();
    float getSoundHue();   // 0..1 spectral-character hue for the waveform colouring

    void setMicrophoneGain(float gain);
    void setInputGain(float gain);   // mic input sensitivity (applied before processing)
    void setInputDeviceId(int32_t deviceId); // <=0 = auto/system default; >0 = force this mic
    void setOutputDeviceId(int32_t deviceId); // <=0 = auto/system default; >0 = force this output
    void setAmbientGain(float gain);
    void setNoiseSuppressionEnabled(bool enabled);
    void setDynamicsProcessingEnabled(bool enabled);
    void setTranscriptModeEnabled(bool enabled);
    // -1.0 = full LEFT ear, 0 = centred, +1.0 = full RIGHT ear.
    void setEarBalance(float balance);
    // Unused: the gate is now driven by the denoiser speech detector, not a level
    // threshold. Kept so the JNI surface stays stable.
    void setNoiseGateThreshold(float threshold);
    // 0..1 amount controls: noise suppression (denoiser depth + speech-gate depth)
    // and dynamics (WDRC: lifts quiet speech, turns loud sounds down).
    void setNoiseSuppressionLevel(float amount);
    void setDynamicsLevel(float amount);
    // -1 = emphasise FAR sounds (e.g. a TV), 0 = neutral, +1 = emphasise NEAR (own voice).
    void setProximityFocus(float focus);
    // 0..1 depth of the own-voice ducker: sound much louder than a normal-distance talker
    // (the wearer's own voice at the phone) is turned down. 0 = off.
    void setOwnVoiceReduction(float amount);
    // Silence the monitor output while still capturing, processing, metering and
    // recording. Used whenever the output is the phone's own loudspeaker (mic + speaker
    // in one body = feedback howl), and for measurement runs.
    int32_t routedOutput() const { return mRoute->disconnected.load() ? -2 : mRoute->device.load(); }
    void approveOutput(int32_t id) { mApprovedDevice.store(id); }
    float playbackLevel() const { return mPlaybackLevel.load(); }

    // When enabled (BEFORE start), the output stream allocates an audio session id so
    // Java audio effects (LoudnessEnhancer, DynamicsProcessing) can attach. This may
    // disable the lowest-latency MMAP path, so it's opt-in (driven by "extra loudness").
    void setUseSessionEffects(bool enabled);
    // The allocated output session id, or -1 if none / not started.
    int32_t getOutputSessionId() const;

    // Record raw mic input + processed output to two WAV files (for analysis).
    bool startRecording(const char *micPath, const char *outPath, int32_t rate);
    void stopRecording();
    bool isRecording() const;

    // Called by HarkDuplex (the FullDuplexStream) when both streams have data ready.
    // input = mono mic (numInputFrames), output = stereo speaker (numOutputFrames).
    oboe::DataCallbackResult processDuplex(
            const float *input, int numInputFrames,
            float *output, int numOutputFrames);

private:
    std::shared_ptr<oboe::AudioStream> mInStream;
    std::shared_ptr<oboe::AudioStream> mOutStream;

    std::unique_ptr<oboe::FifoBuffer> mFifoBuffer;
    std::unique_ptr<oboe::FifoBuffer> mTranscriptionFifo;
    std::unique_ptr<HarkDuplex> mDuplex;

    // Use atomic for thread-safe access from audio thread without locking
    std::atomic<float> mGain{1.0f};
    std::atomic<float> mInputGain{1.0f};
    std::atomic<int32_t> mInputDeviceId{-1};
    std::atomic<int32_t> mOutputDeviceId{-1};
    std::atomic<float> mAmbientGain{0.0f};
    std::atomic<bool> mIsNoiseSuppressionEnabled{false};
    std::atomic<bool> mIsDynamicsProcessingEnabled{false};
    std::atomic<bool> mIsTranscriptModeEnabled{false};
    std::atomic<float> mEarBalance{0.0f};          // -1 left .. +1 right
    std::atomic<float> mNoiseGateThreshold{0.0f};  // linear; 0 = off
    std::atomic<float> mNoiseSuppressionAmount{0.0f}; // 0..1
    std::atomic<float> mDynamicsAmount{0.0f};         // 0..1 (WDRC depth)
    std::atomic<bool> mUseSessionEffects{false};
    int32_t mOutputSessionId = -1;
    std::atomic<float> mProximityFocus{0.0f}; // -1 far .. +1 near
    std::atomic<float> mOwnVoiceAmount{0.0f}; // 0..1
    std::shared_ptr<MonitorRoute> mRoute = std::make_shared<MonitorRoute>();
    std::atomic<int32_t> mApprovedDevice{0};
    std::atomic<float> mPlaybackLevel{0.0f};

    // Live audio level for transcription gating/visuals
    std::atomic<float> mTranscriptionLevel{0.0f};
    // "Sound character" hue 0..1 (cheap zero-crossing-rate proxy): tonal/voiced sounds
    // (music, speech) sit low; broadband noise/hiss sits high. Same sound -> same hue.
    std::atomic<float> mSoundHue{0.0f};
    int mPrevSign = 0; // audio-thread only, for ZCR

    // The hearing DSP itself (high-pass, speech gate, WDRC, presence, limiter). Lives in
    // dsp/speech_chain.h so it can also be run offline on WAV files. Audio thread only.
    hark::SpeechChain mChain;
    // 4th-order low-pass ahead of the 16 kHz transcription decimator (anti-aliasing).
    hark::Biquad mTapLp1, mTapLp2;

    // Stream health counters (written on the audio thread, read at stop). They exist
    // because a capture path that silently delivers half the frames looks fine in the UI.
    std::atomic<int64_t> mStatCallbacks{0};
    std::atomic<int64_t> mStatInFrames{0};
    std::atomic<int64_t> mStatOutFrames{0};
    std::atomic<int64_t> mStatShortReads{0};
    std::atomic<int64_t> mStatBusyNanos{0};   // time spent inside the callback
    std::atomic<int64_t> mStatMaxNanos{0};    // slowest single callback
    std::atomic<int64_t> mStatLate{0};        // callbacks slower than their own audio
    int32_t mDebugBypass = 0;                 // bench: 1 = skip denoiser, 2 = skip all DSP
    int64_t mStartNanos = 0;
    void logStreamStats();

    std::mutex mStreamLock;

    void closeStreams();

    void tapTranscription(const float* input, int32_t numFrames);

    // Resampling for transcription
    void pushToTranscriptionFifo(const float* data, int32_t numFrames);
    static constexpr int32_t kEngineSampleRate = 48000; // RNNoise is a 48 kHz model
    int32_t mSampleRate = kEngineSampleRate;
    double mResampleAccumulator = 0;

    // Pre-allocated buffers for audio processing to avoid heap allocation in callback
    static constexpr int32_t kMaxFrames = 2048;
    float mResampleBuffer[kMaxFrames]{};
    float mGainedBuffer[kMaxFrames]{};
    float mMonoOut[kMaxFrames]{};      // mono copy of the output for the recorder
    float mInBuf[kMaxFrames]{};        // mic after the input-gain slider
    float mDryBuf[kMaxFrames]{};       // mic delayed to line up with the denoiser output
    float mWetBuf[kMaxFrames]{};       // denoiser output
    float mOutL[kMaxFrames]{};
    float mOutR[kMaxFrames]{};
    int32_t mPreviousXRuns = 0;        // for adaptive buffer growth

    // Neural noise reduction (RNNoise). Driven by the noise-suppression slider.
    hark::AudioEnhancer mEnhancer;

    WavRecorder mInputRec;   // raw mic
    WavRecorder mOutputRec;  // processed output (mono)
};

#endif //HARK_AUDIO_ENGINE_H
