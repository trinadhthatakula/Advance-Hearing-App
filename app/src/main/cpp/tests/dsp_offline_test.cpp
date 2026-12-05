// Offline harness for the hearing DSP. Runs the SAME enhancer + SpeechChain code as the
// Oboe callback over a WAV file, in callback-sized blocks, so the processing can be
// measured without a microphone. Not part of the app; see tests/README.md.
//
//   dsp_offline_test <in.wav> <outPrefix> <ns 0..1> <dyn 0..1> <boostDb> [blockFrames] [ownVoice 0..1] [async 0|1]
//
// async=1 runs the denoiser on its worker thread exactly as the app does, feeding blocks
// at real-time pace (the run then takes as long as the audio).
//
// in.wav: 48 kHz mono 16-bit PCM. Writes <outPrefix>_out.wav (processed, left channel),
// <outPrefix>_dry.wav and <outPrefix>_wet.wav (the two signals the chain mixes).

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <time.h>
#include <vector>

#include "../wav_file.h"
#include "../dsp/speech_chain.h"
#include "../enhance/audio_enhancer.h"

// Resolve each component relative to an open directory, without following symlinks.
static FILE *openTestWav(std::filesystem::path path, bool output) {
    if (path.is_absolute()) {
        std::error_code error;
        const auto cwd = std::filesystem::current_path(error);
        if (error) return nullptr;
        path = path.lexically_relative(cwd);
    }
    const auto name = path.filename();
    if (name.empty() || name == "." || name == "..") return nullptr;
    int directory = open(".", O_RDONLY | O_DIRECTORY | O_CLOEXEC);
    if (directory < 0) return nullptr;
    for (const auto &part : path.parent_path()) {
        if (part == ".") continue;
        const int next = part == ".." ? -1 :
                openat(directory, part.c_str(), O_RDONLY | O_DIRECTORY | O_NOFOLLOW | O_CLOEXEC);
        close(directory);
        if (next < 0) return nullptr;
        directory = next;
    }
    FILE *file = nullptr;
    if (output) {
        file = openPrivateWavAt(directory, name.c_str());
    } else {
        const int fd = openat(directory, name.c_str(), O_RDONLY | O_NOFOLLOW | O_NONBLOCK | O_CLOEXEC);
        if (fd >= 0) {
            struct stat info{};
            if (fstat(fd, &info) == 0 && S_ISREG(info.st_mode)) file = fdopen(fd, "rb");
            if (!file) close(fd);
        }
    }
    close(directory);
    return file;
}

static bool readWav(const char *path, std::vector<float> &out, uint32_t &rate) {
    FILE *f = openTestWav(path, false);
    if (!f) return false;
    std::vector<uint8_t> buf;
    uint8_t tmp[65536];
    size_t got;
    while ((got = fread(tmp, 1, sizeof(tmp), f)) > 0) buf.insert(buf.end(), tmp, tmp + got);
    const bool readOk = !ferror(f);
    fclose(f);
    if (!readOk || buf.size() < 44 || memcmp(buf.data(), "RIFF", 4) != 0) return false;
    uint16_t channels = 1, bits = 16;
    size_t pos = 12;
    while (pos + 8 <= buf.size()) {
        uint32_t size;
        memcpy(&size, &buf[pos + 4], 4);
        const size_t remaining = buf.size() - pos - 8;
        if (size > remaining) return false;
        if (memcmp(&buf[pos], "fmt ", 4) == 0) {
            if (size < 16) return false;
            memcpy(&channels, &buf[pos + 10], 2);
            memcpy(&rate, &buf[pos + 12], 4);
            memcpy(&bits, &buf[pos + 22], 2);
        } else if (memcmp(&buf[pos], "data", 4) == 0) {
            if (bits != 16 || channels == 0) return false;
            size_t n = std::min<size_t>(size, buf.size() - pos - 8) / (2 * channels);
            out.resize(n);
            for (size_t i = 0; i < n; ++i) {
                int16_t v;
                memcpy(&v, &buf[pos + 8 + i * 2 * channels], 2);
                out[i] = static_cast<float>(v) / 32768.0f;
            }
            return true;
        }
        pos += 8 + static_cast<size_t>(size) + (size & 1);
    }
    return false;
}

static bool writeWav(const std::string &path, const std::vector<float> &x, uint32_t rate) {
    FILE *f = openTestWav(path, true);
    if (!f) return false;
    uint32_t dataBytes = static_cast<uint32_t>(x.size() * 2);
    uint32_t riff = 36 + dataBytes, fmtSize = 16, byteRate = rate * 2;
    uint16_t pcm = 1, ch = 1, align = 2, bits = 16;
    fwrite("RIFF", 1, 4, f); fwrite(&riff, 4, 1, f); fwrite("WAVE", 1, 4, f);
    fwrite("fmt ", 1, 4, f); fwrite(&fmtSize, 4, 1, f); fwrite(&pcm, 2, 1, f);
    fwrite(&ch, 2, 1, f); fwrite(&rate, 4, 1, f); fwrite(&byteRate, 4, 1, f);
    fwrite(&align, 2, 1, f); fwrite(&bits, 2, 1, f);
    fwrite("data", 1, 4, f); fwrite(&dataBytes, 4, 1, f);
    for (float v : x) {
        int16_t s = static_cast<int16_t>(std::lrint(std::clamp(v, -1.0f, 1.0f) * 32767.0f));
        fwrite(&s, 2, 1, f);
    }
    const bool writeOk = !ferror(f);
    return fclose(f) == 0 && writeOk;
}

int main(int argc, char **argv) {
    if (argc < 6) {
        fprintf(stderr, "usage: %s in.wav outPrefix ns dyn boostDb [blockFrames]\n", argv[0]);
        return 2;
    }
    const float ns = static_cast<float>(atof(argv[3]));
    const float dyn = static_cast<float>(atof(argv[4]));
    const float boostDb = static_cast<float>(atof(argv[5]));
    const int block = argc > 6 ? atoi(argv[6]) : 192;
    const float ownVoice = argc > 7 ? static_cast<float>(atof(argv[7])) : 0.0f;
    const bool async = argc > 8 && atoi(argv[8]) != 0;

    if (block <= 0) return 2;
    std::vector<float> in;
    uint32_t rate = 0;
    if (!readWav(argv[1], in, rate)) { fprintf(stderr, "cannot read %s\n", argv[1]); return 1; }
    if (rate != 48000) { fprintf(stderr, "need 48 kHz input, got %u\n", rate); return 1; }

    hark::AudioEnhancer enhancer;
    enhancer.configure(static_cast<int32_t>(rate), 1, async);
    enhancer.setMode(ns > 0.001f ? hark::NrMode::Rnnoise : hark::NrMode::Off);
    hark::SpeechChain chain;
    chain.configure(static_cast<float>(rate));

    const size_t total = in.size();
    std::vector<float> dry(total), wet(total), outL(total), outR(total);
    float minLimiter = 1.0f, minGate = 1.0f, peak = 0.0f;
    double vadSum = 0.0;
    size_t blocks = 0;
    for (size_t pos = 0; pos < total; pos += block) {
        const int n = static_cast<int>(std::min<size_t>(block, total - pos));
        if (async) {   // pace like an audio callback
            timespec ts{0, static_cast<long>(1000000000LL * n / rate)};
            nanosleep(&ts, nullptr);
        }
        enhancer.process(&in[pos], &dry[pos], &wet[pos], n);
        hark::ChainParams p;
        p.nsAmount = ns;
        p.dynAmount = dyn;
        p.makeupGain = std::pow(10.0f, boostDb / 20.0f);
        p.speechProb = enhancer.speechProbability();
        p.ownVoiceAmount = ownVoice;
        p.denoiserActive = enhancer.latencyFrames() > 0;
        chain.process(&dry[pos], &wet[pos], n, p, &outL[pos], &outR[pos]);
        minLimiter = std::min(minLimiter, chain.limiterGain());
        minGate = std::min(minGate, chain.gateGain());
        vadSum += p.speechProb;
        ++blocks;
        for (int i = 0; i < n; ++i) peak = std::max(peak, std::fabs(outL[pos + i]));
    }

    const std::string prefix(argv[2]);
    if (!writeWav(prefix + "_out.wav", outL, rate) ||
        !writeWav(prefix + "_dry.wav", dry, rate) ||
        !writeWav(prefix + "_wet.wav", wet, rate)) {
        fprintf(stderr, "cannot write output WAV files in the working directory\n");
        return 1;
    }

    printf("frames=%zu block=%d latencyFrames=%d neural=%d async=%d denoiserMissedFrames=%lld\n",
           total, block, enhancer.latencyFrames(),
           hark::AudioEnhancer::isNeuralAvailable() ? 1 : 0, async ? 1 : 0,
           static_cast<long long>(enhancer.missedFrames()));
    enhancer.shutdown();
    printf("outPeak=%.4f minLimiterGain=%.4f minGateGain=%.4f meanSpeechProb=%.3f\n",
           peak, minLimiter, minGate, blocks ? vadSum / static_cast<double>(blocks) : 0.0);
    return 0;
}
