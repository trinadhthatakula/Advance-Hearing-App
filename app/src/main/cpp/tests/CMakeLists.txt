cmake_minimum_required(VERSION 4.1.2)

# Standalone build of the offline DSP harness. NOT part of the app build (the app's
# CMakeLists.txt does not include this directory). See README.md for how to run it.
project(hark_dsp_tests C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(CPP_DIR ${CMAKE_CURRENT_SOURCE_DIR}/..)
set(RNNOISE_DIR ${CPP_DIR}/enhance/rnnoise)

add_executable(dsp_offline_test
    dsp_offline_test.cpp
    ${CPP_DIR}/enhance/audio_enhancer.cpp
    ${RNNOISE_DIR}/src/denoise.c
    ${RNNOISE_DIR}/src/rnn.c
    ${RNNOISE_DIR}/src/pitch.c
    ${RNNOISE_DIR}/src/kiss_fft.c
    ${RNNOISE_DIR}/src/celt_lpc.c
    ${RNNOISE_DIR}/src/nnet.c
    ${RNNOISE_DIR}/src/nnet_default.c
    ${RNNOISE_DIR}/src/parse_lpcnet_weights.c
    ${RNNOISE_DIR}/src/rnnoise_data.c
    ${RNNOISE_DIR}/src/rnnoise_tables.c
)
# Exercise the same quantized RNNoise matrices as the app.
set_source_files_properties(${RNNOISE_DIR}/src/rnnoise_data.c PROPERTIES
    COMPILE_OPTIONS "-O0" COMPILE_DEFINITIONS DISABLE_DEBUG_FLOAT)

target_include_directories(dsp_offline_test PRIVATE
    ${CPP_DIR}/enhance ${RNNOISE_DIR}/include ${RNNOISE_DIR}/src)
target_compile_definitions(dsp_offline_test PRIVATE HARK_USE_RNNOISE)
# Same optimisation flags as the app's native library.
target_compile_options(dsp_offline_test PRIVATE -O3 -ffast-math -fno-finite-math-only)
target_link_libraries(dsp_offline_test log m)
