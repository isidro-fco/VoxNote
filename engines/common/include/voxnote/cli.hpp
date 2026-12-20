// Command-line entry point shared by the engines.
#pragma once

#include <map>
#include <string>

#include "voxnote/protocol.hpp"

namespace voxnote {

/// Handles --version and --help; otherwise runs the JSON Lines loop on stdin/stdout.
int engine_main(int argc, char** argv, const std::string& name, const std::string& description,
                const std::map<std::string, Handler>& handlers);

}  // namespace voxnote
