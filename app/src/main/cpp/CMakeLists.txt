cmake_minimum_required(VERSION 3.22.1)
project(nigun CXX)

find_package(oboe REQUIRED CONFIG)

file(GLOB ENGINE_SOURCES CONFIGURE_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/engine/*.cpp)
add_library(nigun SHARED
    ${ENGINE_SOURCES}
    android/OboeHost.cpp
    android/Jni.cpp)
target_include_directories(nigun PRIVATE engine android)
target_compile_options(nigun PRIVATE -Wall -Wno-unused-variable -O3 -ffast-math)
# Offline analysis (pitch tracking, vocal PSOLA) is built with IEEE semantics: under -ffast-math the
# compiler may assume no NaN/infinity ever occurs, and a newer GCC (the Ubuntu 26.04 CI image, Dec 2026)
# used that in the pitch tracker's Viterbi pass so every frame came out unvoiced. Not on the audio thread.
set_source_files_properties(${CMAKE_CURRENT_SOURCE_DIR}/engine/PitchTracker.cpp ${CMAKE_CURRENT_SOURCE_DIR}/engine/Vocal.cpp PROPERTIES COMPILE_OPTIONS "-fno-fast-math")
target_link_libraries(nigun oboe::oboe log android)
# 16 KB page alignment (Android 15+ devices with 16 KB pages)
target_link_options(nigun PRIVATE "-Wl,-z,max-page-size=16384")
