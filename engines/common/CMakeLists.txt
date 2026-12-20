configure_file(version.hpp.in ${CMAKE_CURRENT_BINARY_DIR}/generated/voxnote/version.hpp @ONLY)

add_library(voxnote_common STATIC
  src/protocol.cpp
  src/cli.cpp
  src/wav.cpp)
target_include_directories(voxnote_common PUBLIC
  ${CMAKE_CURRENT_SOURCE_DIR}/include
  ${CMAKE_CURRENT_BINARY_DIR}/generated)
target_link_libraries(voxnote_common PUBLIC nlohmann_json::nlohmann_json)
