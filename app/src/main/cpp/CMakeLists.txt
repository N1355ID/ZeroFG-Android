cmake_minimum_required(VERSION 3.22.1)
project(zerofg_android LANGUAGES C CXX)

include(FetchContent)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Use the NDK's Vulkan headers directly. This avoids requiring a desktop Vulkan SDK
# on GitHub Actions and keeps the Android loader provided by the OS.
set(_ndk_vulkan_include "")
if(DEFINED CMAKE_ANDROID_NDK AND EXISTS "${CMAKE_ANDROID_NDK}/toolchains/llvm/prebuilt")
    file(GLOB _ndk_hosts LIST_DIRECTORIES true
        "${CMAKE_ANDROID_NDK}/toolchains/llvm/prebuilt/*")
    foreach(_host IN LISTS _ndk_hosts)
        if(EXISTS "${_host}/sysroot/usr/include/vulkan/vulkan.h")
            set(_ndk_vulkan_include "${_host}/sysroot/usr/include")
            break()
        endif()
    endforeach()
endif()

if(_ndk_vulkan_include STREQUAL "")
    message(FATAL_ERROR "Could not locate Vulkan headers in the Android NDK.")
endif()

set(ZEROFG_VULKAN_HEADERS_DIR "${_ndk_vulkan_include}" CACHE PATH
    "Vulkan headers from Android NDK" FORCE)
set(ZEROFG_PREBUILT_SHADERS ON CACHE STRING "Use upstream precompiled SPIR-V" FORCE)

FetchContent_Declare(
    zerofg
    GIT_REPOSITORY https://github.com/ZeroFGLabs/ZeroFG.git
    GIT_TAG v1.3.0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(zerofg)
include(patch_engine.cmake)
patch_zerofg("${zerofg_SOURCE_DIR}")

# Pemuat driver Vulkan kustom (hanya arm64).
if(NOT CMAKE_ANDROID_ARCH_ABI)
    set(CMAKE_ANDROID_ARCH_ABI ${ANDROID_ABI})
endif()
FetchContent_Declare(
    adrenotools
    GIT_REPOSITORY https://github.com/bylaws/libadrenotools.git
    GIT_TAG 8fae8ce254dfc1344527e05301e43f37dea2df80
)
FetchContent_MakeAvailable(adrenotools)

# AMD FSR 1 (MIT): headers are fetched, our shader is compiled to SPIR-V with the NDK's glslc.
FetchContent_Declare(
    fsr1
    GIT_REPOSITORY https://github.com/GPUOpen-Effects/FidelityFX-FSR.git
    GIT_TAG a21ffb8f6c13233ba336352bdff293894c706575
)
FetchContent_MakeAvailable(fsr1)
file(GLOB _glslc_dirs "${CMAKE_ANDROID_NDK}/shader-tools/*" "${ANDROID_NDK}/shader-tools/*")
find_program(GLSLC glslc HINTS ${_glslc_dirs} NO_CMAKE_FIND_ROOT_PATH REQUIRED)
set(_spv_headers)
foreach(_pass easu rcas)
    set(_header "${CMAKE_CURRENT_BINARY_DIR}/${_pass}.spv.h")
    set(_name kEasu)
    set(_define)
    if(_pass STREQUAL "rcas")
        set(_name kRcas)
        set(_define -DRCAS=1)
    endif()
    add_custom_command(OUTPUT "${_header}"
        COMMAND ${GLSLC} -O ${_define} -I "${fsr1_SOURCE_DIR}/ffx-fsr" -mfmt=c
                "${CMAKE_CURRENT_SOURCE_DIR}/fsr.comp" -o "${CMAKE_CURRENT_BINARY_DIR}/${_pass}.inc"
        COMMAND ${CMAKE_COMMAND} -DIN=${CMAKE_CURRENT_BINARY_DIR}/${_pass}.inc -DOUT=${_header} -DNAME=${_name}
                -P "${CMAKE_CURRENT_SOURCE_DIR}/spv_header.cmake"
        DEPENDS fsr.comp spv_header.cmake VERBATIM)
    list(APPEND _spv_headers "${_header}")
endforeach()

add_library(zfghost SHARED ${_spv_headers} host.cpp vkload.cpp zerofg_jni.cpp)
target_include_directories(zfghost PRIVATE ${CMAKE_CURRENT_BINARY_DIR})
target_compile_features(zfghost PRIVATE cxx_std_20)
target_compile_definitions(zfghost PRIVATE VK_NO_PROTOTYPES)
target_compile_options(zfghost PRIVATE -fvisibility=hidden -Wall -Wextra -Wno-unused-parameter -Wno-missing-field-initializers)
target_link_libraries(zfghost PRIVATE zerofg::zerofg adrenotools android nativewindow log dl)
