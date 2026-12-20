add_library(voxnote_asr_core STATIC src/segment_normalizer.cpp)
target_include_directories(voxnote_asr_core PUBLIC src)

add_executable(voxnote-asr src/main.cpp)
target_link_libraries(voxnote-asr PRIVATE voxnote_common voxnote_asr_core whisper)
if(VOXNOTE_VULKAN)
  target_compile_definitions(voxnote-asr PRIVATE VOXNOTE_VULKAN=1)
endif()
install(TARGETS voxnote-asr RUNTIME DESTINATION bin)
