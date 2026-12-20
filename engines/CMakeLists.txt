cmake_minimum_required(VERSION 3.25)

# Static MSVC runtime: the installed engines must run on a clean Windows 11 without the VC++
# redistributable (ROADMAP Fase 7).
set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")

project(voxnote_engines
  VERSION 0.1.0
  DESCRIPTION "VoxNote AI engines: voxnote-asr and voxnote-llm"
  LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)

option(VOXNOTE_BUILD_TESTS "Build the Catch2 tests" ON)
option(VOXNOTE_BUILD_ASR "Build voxnote-asr (links whisper.cpp)" ON)
option(VOXNOTE_WITH_LLAMA "Link llama.cpp into voxnote-llm (Phase 4; needs VOXNOTE_BUILD_ASR=OFF)" OFF)
option(VOXNOTE_VULKAN "Enable the ggml Vulkan backend" OFF)

if(MSVC)
  add_compile_options(/W4 /permissive- /utf-8)
else()
  add_compile_options(-Wall -Wextra -Wpedantic)
endif()

include(cmake/Dependencies.cmake)

add_subdirectory(common)
if(VOXNOTE_BUILD_ASR)
  add_subdirectory(asr)
endif()
add_subdirectory(llm)

if(VOXNOTE_BUILD_TESTS)
  enable_testing()
  add_subdirectory(common/tests)
  if(VOXNOTE_BUILD_ASR)
    add_subdirectory(asr/tests)
  endif()
endif()
