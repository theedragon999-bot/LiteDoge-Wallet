cmake_minimum_required(VERSION 3.20)
project(deepseek_jni CXX C)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED LLAMA_DIR)
    message(FATAL_ERROR "Pass -DLLAMA_DIR=/path/to/llama.cpp")
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

if(ANDROID)
    # Bionic exposes madvise(), not POSIX's posix_madvise(), at API 21.
    add_compile_definitions(
            posix_madvise=madvise
            POSIX_MADV_WILLNEED=MADV_WILLNEED
            POSIX_MADV_RANDOM=MADV_RANDOM)
endif()

add_subdirectory(${LLAMA_DIR} llama-build)

add_library(deepseek SHARED deepseek_jni.cpp)
target_link_libraries(deepseek PRIVATE llama ggml)

if(ANDROID)
    target_link_libraries(deepseek PRIVATE log)
else()
    if(NOT DEFINED ENV{JAVA_HOME})
        message(FATAL_ERROR "Set JAVA_HOME to a JDK with jni.h")
    endif()
    target_include_directories(deepseek PRIVATE
            "$ENV{JAVA_HOME}/include"
            "$ENV{JAVA_HOME}/include/linux")
endif()
