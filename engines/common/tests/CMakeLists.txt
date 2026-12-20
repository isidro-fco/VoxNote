add_executable(voxnote_common_tests protocol_tests.cpp)
target_link_libraries(voxnote_common_tests PRIVATE voxnote_common Catch2::Catch2WithMain)
include(Catch)
catch_discover_tests(voxnote_common_tests)

# The binaries must answer --version (Phase 0 "done when").
if(VOXNOTE_BUILD_ASR)
  add_test(NAME asr_version COMMAND voxnote-asr --version)
  set_tests_properties(asr_version PROPERTIES PASS_REGULAR_EXPRESSION "^voxnote-asr [0-9]+\\.[0-9]+\\.[0-9]+")
endif()
add_test(NAME llm_version COMMAND voxnote-llm --version)
set_tests_properties(llm_version PROPERTIES PASS_REGULAR_EXPRESSION "^voxnote-llm [0-9]+\\.[0-9]+\\.[0-9]+")
