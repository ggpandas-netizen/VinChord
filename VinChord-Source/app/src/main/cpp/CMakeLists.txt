cmake_minimum_required(VERSION 3.22.1)
project(vinchord_audio LANGUAGES CXX)

set(CMAKE_SUPPRESS_REGENERATION ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(vinchord_audio SHARED
    vinchord_audio_engine.cpp
    usb_audio_transport.cpp
    alac_decoder.cpp
    dsd_decoder.cpp
)

target_compile_options(vinchord_audio PRIVATE
    -O3
    -fno-math-errno
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
    -Wall
    -Wextra
)

target_link_options(vinchord_audio PRIVATE
    "-Wl,--gc-sections"
)
if(ANDROID_ABI STREQUAL "arm64-v8a" OR ANDROID_ABI STREQUAL "x86_64")
    target_link_options(vinchord_audio PRIVATE
        "-Wl,-z,max-page-size=16384"
    )
endif()

target_link_libraries(vinchord_audio
    oboe::oboe
    log
)
