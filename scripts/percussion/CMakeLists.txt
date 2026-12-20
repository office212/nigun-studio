# Builds perc_render (renders drum notes to WAV) against an engine source tree:
#   cmake -S scripts/percussion -B build/perc -DENGINE_DIR=<.../app/src/main/cpp/engine>
cmake_minimum_required(VERSION 3.16)
project(perc_render CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_BUILD_TYPE Release)
file(GLOB ENGINE_SOURCES CONFIGURE_DEPENDS ${ENGINE_DIR}/*.cpp)
add_executable(perc_render perc_render.cpp ${ENGINE_SOURCES})
target_include_directories(perc_render PRIVATE ${ENGINE_DIR})
target_compile_options(perc_render PRIVATE -O2 -w)
find_package(Threads REQUIRED)
target_link_libraries(perc_render PRIVATE Threads::Threads)
