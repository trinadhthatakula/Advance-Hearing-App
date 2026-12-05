#ifndef HARK_WAV_RECORDER_H
#define HARK_WAV_RECORDER_H

#include "wav_file.h"

#include <atomic>
#include <thread>
#include <chrono>
#include <cstdio>
#include <cstdint>
#include <cmath>
#include <vector>

// Real-time-safe WAV recorder: the audio thread only writes floats into a lock-free ring
// (push()); a worker thread drains it to a 16-bit PCM mono WAV file. No file I/O, locks or
// allocation on the audio thread. Used to capture raw mic vs processed output for analysis.
class WavRecorder {
public:
    static constexpr int CAP = 1 << 18; // 262144 floats (~5.4 s @ 48 kHz), power of two

    ~WavRecorder() { stop(); }

    bool start(const char *path, uint32_t rate) {
        if (running_.load()) return false;
        file_ = openPrivateWavAt(AT_FDCWD, path);
        if (!file_) return false;
        rate_ = rate;
        dataBytes_ = 0;
        wr_.store(0, std::memory_order_relaxed);
        rd_.store(0, std::memory_order_relaxed);
        writeHeader(0);
        running_.store(true, std::memory_order_release);
        worker_ = std::thread([this] { drain(); });
        return true;
    }

    // AUDIO THREAD ONLY — never blocks; drops samples if the ring is full.
    void push(const float *src, int n) {
        if (!running_.load(std::memory_order_acquire)) return;
        uint32_t w = wr_.load(std::memory_order_relaxed);
        uint32_t r = rd_.load(std::memory_order_acquire);
        for (int i = 0; i < n; ++i) {
            if (w - r >= (uint32_t) CAP) break;
            ring_[w & (CAP - 1)] = src[i];
            ++w;
        }
        wr_.store(w, std::memory_order_release);
    }

    void stop() {
        bool was = running_.exchange(false, std::memory_order_acq_rel);
        if (was && worker_.joinable()) worker_.join();
        if (file_) {
            fseek(file_, 4, SEEK_SET);  writeLE32(36 + dataBytes_);
            fseek(file_, 40, SEEK_SET); writeLE32(dataBytes_);
            fclose(file_);
            file_ = nullptr;
        }
    }

    bool active() const { return running_.load(std::memory_order_acquire); }

private:
    void writeLE16(uint16_t v) { fputc(v & 0xFF, file_); fputc((v >> 8) & 0xFF, file_); }
    void writeLE32(uint32_t v) { for (int i = 0; i < 4; ++i) fputc((v >> (8 * i)) & 0xFF, file_); }

    void writeHeader(uint32_t dataBytes) {
        const uint16_t ch = 1, bps = 16;
        const uint32_t byteRate = rate_ * ch * bps / 8;
        const uint16_t blockAlign = ch * bps / 8;
        fwrite("RIFF", 1, 4, file_); writeLE32(36 + dataBytes); fwrite("WAVE", 1, 4, file_);
        fwrite("fmt ", 1, 4, file_); writeLE32(16); writeLE16(1); writeLE16(ch);
        writeLE32(rate_); writeLE32(byteRate); writeLE16(blockAlign); writeLE16(bps);
        fwrite("data", 1, 4, file_); writeLE32(dataBytes);
    }

    static int16_t f2i(float s) {
        if (s > 1.0f) s = 1.0f;
        if (s < -1.0f) s = -1.0f;
        return (int16_t) lrintf(s * 32767.0f);
    }

    void drain() {
        std::vector<int16_t> out(4096);
        while (running_.load(std::memory_order_acquire) || rd_.load() != wr_.load()) {
            uint32_t r = rd_.load(std::memory_order_relaxed);
            uint32_t w = wr_.load(std::memory_order_acquire);
            uint32_t avail = w - r;
            if (avail == 0) { std::this_thread::sleep_for(std::chrono::milliseconds(5)); continue; }
            uint32_t chunk = avail < (uint32_t) out.size() ? avail : (uint32_t) out.size();
            for (uint32_t i = 0; i < chunk; ++i) out[i] = f2i(ring_[(r + i) & (CAP - 1)]);
            fwrite(out.data(), sizeof(int16_t), chunk, file_);
            dataBytes_ += chunk * sizeof(int16_t);
            rd_.store(r + chunk, std::memory_order_release);
        }
    }

    FILE *file_ = nullptr;
    uint32_t rate_ = 48000;
    uint32_t dataBytes_ = 0;
    float ring_[CAP];
    std::atomic<uint32_t> wr_{0};
    std::atomic<uint32_t> rd_{0};
    std::atomic<bool> running_{false};
    std::thread worker_;
};

#endif // HARK_WAV_RECORDER_H
