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
target_link_libraries(nigun oboe::oboe log android)
# 16 KB page alignment (Android 15+ devices with 16 KB pages)
target_link_options(nigun PRIVATE "-Wl,-z,max-page-size=16384")
