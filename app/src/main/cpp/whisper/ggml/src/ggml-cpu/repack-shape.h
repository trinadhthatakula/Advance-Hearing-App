#pragma once

#include "ggml.h"

struct ggml_repack_shape {
    int64_t rows;
    int64_t blocks_per_row;
};

// Check the source byte count before using a tensor dimension in a pointer offset.
static inline ggml_repack_shape ggml_checked_repack_shape(const ggml_tensor * t, size_t data_size) {
    const int64_t block_length = ggml_blck_size(t->type);
    const size_t block_bytes = ggml_type_size(t->type);
    for (int dim = 0; dim < GGML_MAX_DIMS; ++dim) {
        GGML_ASSERT(t->ne[dim] >= 0);
    }
    GGML_ASSERT(t->ne[0] % block_length == 0);
    if (ggml_is_empty(t)) {
        GGML_ASSERT(data_size == 0);
        return {0, 0};
    }

    const int64_t blocks = t->ne[0] / block_length;
    GGML_ASSERT((uint64_t) blocks <= data_size / block_bytes);
    const size_t row_bytes = (size_t) blocks * block_bytes;
    size_t expected = row_bytes;
    for (int dim = 1; dim < GGML_MAX_DIMS; ++dim) {
        GGML_ASSERT((uint64_t) t->ne[dim] <= data_size / expected);
        expected *= (size_t) t->ne[dim];
    }
    GGML_ASSERT(expected == data_size);
    const size_t rows = data_size / row_bytes;
#if SIZE_MAX > INT64_MAX
    GGML_ASSERT(rows <= INT64_MAX);
#endif
    return {(int64_t) rows, blocks};
}
