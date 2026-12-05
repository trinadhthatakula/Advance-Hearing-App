#pragma once

#include <cstddef>
#include <vector>

static inline bool resize_mel_buffer(std::vector<float> & data, int rows, int columns) {
    if (rows < 0 || columns <= 0 || static_cast<std::size_t>(rows) > data.max_size() / columns) {
        return false;
    }
    data.resize(static_cast<std::size_t>(rows) * columns);
    return true;
}
