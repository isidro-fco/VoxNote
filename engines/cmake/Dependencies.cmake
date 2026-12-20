# Third-party dependencies. vcpkg (vcpkg.json) is preferred; when a package is not found,
# FetchContent downloads the same pinned version so a plain CMake build also works.
include(FetchContent)

find_package(nlohmann_json 3.12 CONFIG QUIET)
if(NOT nlohmann_json_FOUND)
  message(STATUS "nlohmann_json not found: fetching v3.12.0")
  FetchContent_Declare(nlohmann_json
    URL https://github.com/nlohmann/json/releases/download/v3.12.0/json.tar.xz
    URL_HASH SHA256=42f6e95cad6ec532fd372391373363b62a14af6d771056dbfc86160e6dfff7aa
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE)
  FetchContent_MakeAvailable(nlohmann_json)
endif()

if(VOXNOTE_BUILD_TESTS)
  find_package(Catch2 3 CONFIG QUIET)
  if(NOT Catch2_FOUND)
    message(STATUS "Catch2 not found: fetching v3.16.1")
    FetchContent_Declare(Catch2
      GIT_REPOSITORY https://github.com/catchorg/Catch2.git
      GIT_TAG v3.16.1
      GIT_SHALLOW TRUE)
    FetchContent_MakeAvailable(Catch2)
  endif()
endif()

set(VOXNOTE_THIRD_PARTY ${CMAKE_CURRENT_LIST_DIR}/../third_party)

if(VOXNOTE_VULKAN)
  set(GGML_VULKAN ON CACHE BOOL "" FORCE)
endif()

# whisper.cpp and llama.cpp each bundle their own ggml, so they are only ever linked into
# separate executables (ADR-003).
if(VOXNOTE_BUILD_ASR)
  set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
  set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
  set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
  set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
  add_subdirectory(${VOXNOTE_THIRD_PARTY}/whisper.cpp ${CMAKE_BINARY_DIR}/whisper.cpp EXCLUDE_FROM_ALL)
endif()

if(VOXNOTE_WITH_LLAMA)
  if(VOXNOTE_BUILD_ASR)
    message(FATAL_ERROR "llama.cpp and whisper.cpp each bring ggml: configure voxnote-llm in its own build tree with -DVOXNOTE_BUILD_ASR=OFF (ADR-003)")
  endif()
  set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)  # json_schema_to_grammar
  set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
  set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
  set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
  set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
  set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
  set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)  # no network in the engine
  set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
  add_subdirectory(${VOXNOTE_THIRD_PARTY}/llama.cpp ${CMAKE_BINARY_DIR}/llama.cpp EXCLUDE_FROM_ALL)
endif()
