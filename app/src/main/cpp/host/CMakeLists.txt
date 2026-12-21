# Host (Linux/macOS) build of libnigun with a headless audio host, loaded by the JVM unit tests
# (Robolectric UI tests drive the real engine through the real JNI layer).
cmake_minimum_required(VERSION 3.16)
project(nigun_host CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()
find_package(JNI REQUIRED)
set(SRC ${CMAKE_CURRENT_SOURCE_DIR}/..)
file(GLOB ENGINE_SOURCES CONFIGURE_DEPENDS ${SRC}/engine/*.cpp)
add_library(nigun SHARED ${ENGINE_SOURCES} ${SRC}/android/Jni.cpp)
target_compile_definitions(nigun PRIVATE NIGUN_HOST=1)
target_include_directories(nigun PRIVATE ${SRC}/engine ${SRC}/android ${JNI_INCLUDE_DIRS})
target_compile_options(nigun PRIVATE -O2 -ffast-math -fPIC)
# Offline analysis (pitch tracking, vocal PSOLA) is built with IEEE semantics: under -ffast-math the
# compiler may assume no NaN/infinity ever occurs, and a newer GCC (the Ubuntu 26.04 CI image, Dec 2026)
# used that in the pitch tracker's Viterbi pass so every frame came out unvoiced. Not on the audio thread.
set_source_files_properties(${SRC}/engine/PitchTracker.cpp ${SRC}/engine/Vocal.cpp PROPERTIES COMPILE_OPTIONS "-fno-fast-math")
find_package(Threads REQUIRED)
target_link_libraries(nigun PRIVATE Threads::Threads)
