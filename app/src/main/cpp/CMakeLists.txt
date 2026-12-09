cmake_minimum_required(VERSION 4.1.2)

project("hark")

# Required for Android 16KB page size compatibility
set(CMAKE_SHARED_LINKER_FLAGS "${CMAKE_SHARED_LINKER_FLAGS} -Wl,-z,max-page-size=16384")

# Set C++ standard
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Use the release's CPU targets and version definitions in the JNI library.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "Link Oboe, whisper and ggml into libhark")
add_subdirectory(oboe EXCLUDE_FROM_ALL)
set(WHISPER_BUILD_IS_DEV OFF CACHE BOOL "Vendored whisper.cpp release")
set(GGML_NATIVE OFF CACHE BOOL "Use the target Android ABI's baseline instruction set")
set(GGML_OPENMP OFF CACHE BOOL "Use ggml's thread pool")
add_subdirectory(whisper EXCLUDE_FROM_ALL)

# Noise-reduction stage. audio_enhancer wraps RNNoise (vendored below).
include_directories(${CMAKE_CURRENT_SOURCE_DIR}/enhance)
set(ENHANCE_SRCS ${CMAKE_CURRENT_SOURCE_DIR}/enhance/audio_enhancer.cpp)

# --- RNNoise (BSD-3): real-time neural denoiser ---------------------------
set(RNNOISE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/enhance/rnnoise)
include_directories(${RNNOISE_DIR}/include ${RNNOISE_DIR}/src)
list(APPEND ENHANCE_SRCS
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
# The 75 MB model table file doesn't benefit from optimisation; -O0 keeps the
# compiler fast and low-memory. (NEON is auto-used on arm64; no x86 RTCD.)
# Use the quantized matrices where available. Float-only layers are still included.
set_source_files_properties(${RNNOISE_DIR}/src/rnnoise_data.c PROPERTIES
    COMPILE_OPTIONS "-O0" COMPILE_DEFINITIONS DISABLE_DEBUG_FLOAT)

add_library(hark SHARED
    hark_audio_engine.cpp
    jni_bridge.cpp
    whisper_bridge.cpp
    ${ENHANCE_SRCS}
)
target_compile_definitions(hark PRIVATE HARK_USE_RNNOISE)
target_compile_options(hark PRIVATE -O3 -ffast-math -fno-finite-math-only)
# The debug app also runs real-time audio and on-device inference.
foreach(inference_target IN ITEMS whisper ggml-base ggml-cpu ggml)
    target_compile_options(${inference_target} PRIVATE -O3)
endforeach()

# Only the JNI entry points need to be visible outside the engine. Let the
# linker discard unused code from the static Oboe, inference and STL archives.
target_link_options(hark PRIVATE "LINKER:--exclude-libs,ALL")
target_link_libraries(hark PRIVATE whisper oboe log android m dl)
