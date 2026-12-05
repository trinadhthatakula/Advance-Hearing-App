#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

static inline bool float_buffer_count(const std::vector<float> & data, int64_t rows, int64_t columns, size_t & count) {
    if (rows < 0 || columns <= 0 || static_cast<uint64_t>(columns) > data.max_size() ||
            static_cast<uint64_t>(rows) > data.max_size() / static_cast<size_t>(columns)) {
        return false;
    }
    count = static_cast<size_t>(rows) * static_cast<size_t>(columns);
    return true;
}

static inline bool resize_float_buffer(std::vector<float> & data, int64_t rows, int64_t columns) {
    size_t count;
    if (!float_buffer_count(data, rows, columns, count)) return false;
    data.resize(count);
    return true;
}

static inline bool reserve_float_buffer(std::vector<float> & data, int64_t rows, int64_t columns) {
    size_t count;
    if (!float_buffer_count(data, rows, columns, count)) return false;
    data.reserve(count);
    return true;
}
