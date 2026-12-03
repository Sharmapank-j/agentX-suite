cmake_minimum_required(VERSION 3.22.1)
project("agentx_llama" C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Mandatory for neural network inference: always optimize with -O3 and SIMD,
# even when building debug APKs, so tensor operations vectorize with ARM NEON & DotProd.
add_compile_options(-O3 -DNDEBUG)
include(FetchContent)

if (ANDROID_ABI STREQUAL "arm64-v8a")
    add_compile_options(-march=armv8.2-a+dotprod+fp16)
    set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)

    # Enable OpenCL GPU backend (Adreno-optimized) via lazy runtime loader on ARM64
    FetchContent_Declare(
        opencl_headers
        GIT_REPOSITORY https://github.com/KhronosGroup/OpenCL-Headers.git
        GIT_TAG v2024.10.24
    )
    FetchContent_MakeAvailable(opencl_headers)

    add_library(agentx_opencl_shim STATIC cl_loader_android.c)
    target_compile_definitions(agentx_opencl_shim PRIVATE CL_TARGET_OPENCL_VERSION=200)
    target_include_directories(agentx_opencl_shim PUBLIC "${opencl_headers_SOURCE_DIR}")
    target_link_libraries(agentx_opencl_shim PUBLIC dl)

    set(AGENTX_OPENCL_INCLUDE_DIR "${opencl_headers_SOURCE_DIR}" CACHE PATH "" FORCE)
    list(PREPEND CMAKE_MODULE_PATH "${CMAKE_CURRENT_SOURCE_DIR}/cmake")
    set(GGML_OPENCL ON CACHE BOOL "" FORCE)
    set(GGML_OPENCL_TARGET_VERSION "200" CACHE STRING "" FORCE)
    set(GGML_OPENCL_EMBED_KERNELS ON CACHE BOOL "" FORCE)
    set(GGML_OPENCL_USE_ADRENO_KERNELS ON CACHE BOOL "" FORCE)
    set(GGML_OPENCL_USE_ADRENO_BIN_KERNELS OFF CACHE BOOL "" FORCE)
    set(GGML_OPENCL_ADRENO_BIN_KERNELS_FETCH OFF CACHE BOOL "" FORCE)
else()
    set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
    set(GGML_OPENCL OFF CACHE BOOL "" FORCE)
endif()

# Build the upstream llama.cpp runtime as part of the Android native build.
# Pin an immutable upstream commit so model execution is reproducible.
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_CCACHE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 616c931e4b6ea7dc8d3f59e2e056d056ffcbd8af
    GIT_SHALLOW FALSE
)
include("${CMAKE_CURRENT_SOURCE_DIR}/cmake/PatchLlamaOpenCL.cmake")
if(EXISTS "${CMAKE_BINARY_DIR}/_deps/llama_cpp-src/ggml/src/ggml-opencl/ggml-opencl.cpp")
    patch_llama_opencl("${CMAKE_BINARY_DIR}/_deps/llama_cpp-src")
endif()
if(DEFINED FETCHCONTENT_SOURCE_DIR_LLAMA_CPP AND EXISTS "${FETCHCONTENT_SOURCE_DIR_LLAMA_CPP}/ggml/src/ggml-opencl/ggml-opencl.cpp")
    patch_llama_opencl("${FETCHCONTENT_SOURCE_DIR_LLAMA_CPP}")
endif()
FetchContent_MakeAvailable(llama_cpp)
patch_llama_opencl("${llama_cpp_SOURCE_DIR}")

find_library(log-lib log)
add_library(agentx_llama SHARED llama_jni.cpp)
target_include_directories(agentx_llama PRIVATE ${llama_cpp_SOURCE_DIR}/include ${llama_cpp_SOURCE_DIR}/tools/mtmd)
target_link_libraries(agentx_llama PRIVATE llama mtmd ${log-lib})
