configure_file(version.hpp.in ${CMAKE_CURRENT_BINARY_DIR}/generated/voxnote/version.hpp @ONLY)

add_library(voxnote_common STATIC
  src/protocol.cpp
  src/cli.cpp
  src/wav.cpp)
target_include_directories(voxnote_common PUBLIC
  ${CMAKE_CURRENT_SOURCE_DIR}/include
  ${CMAKE_CURRENT_BINARY_DIR}/generated)
target_link_libraries(voxnote_common PUBLIC nlohmann_json::nlohmann_json)

# Device and core detection. Needs ggml, which comes from whisper.cpp (ASR tree) or
# llama.cpp (LLM tree); each engine tree has exactly one ggml (ADR-003).
if(TARGET ggml)
  add_library(voxnote_hardware STATIC hardware/hardware.cpp)
  target_include_directories(voxnote_hardware PUBLIC ${CMAKE_CURRENT_SOURCE_DIR}/hardware)
  target_link_libraries(voxnote_hardware PUBLIC voxnote_common ggml)
endif()
