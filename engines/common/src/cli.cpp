#include "voxnote/cli.hpp"

#include <iostream>
#include <string_view>

#include "voxnote/version.hpp"

#if defined(_WIN32)
#include <fcntl.h>
#include <io.h>
#endif

namespace voxnote {

int engine_main(int argc, char** argv, const std::string& name, const std::string& description,
                const std::map<std::string, Handler>& handlers) {
  for (int i = 1; i < argc; ++i) {
    std::string_view arg = argv[i];
    if (arg == "--version" || arg == "-v") {
      std::cout << name << ' ' << kVersion << " (protocol v" << kProtocolVersion << ")\n";
      return 0;
    }
    if (arg == "--help" || arg == "-h") {
      std::cout << name << ' ' << kVersion << " - " << description << "\n\n"
                << "Usage: " << name << " [--version | --help]\n\n"
                << "Reads one JSON command per line on stdin and writes one JSON event per line\n"
                << "on stdout (see contracts/ipc). Logs go to stderr.\n";
      return 0;
    }
    std::cerr << name << ": unknown option " << arg << " (try --help)\n";
    return 2;
  }
#if defined(_WIN32)
  // Binary mode: no CRLF translation, the protocol is UTF-8 with \n line ends.
  _setmode(_fileno(stdin), _O_BINARY);
  _setmode(_fileno(stdout), _O_BINARY);
#endif
  std::ios::sync_with_stdio(false);
  std::cerr << name << ' ' << kVersion << " ready on stdin/stdout\n";
  return run_loop(std::cin, std::cout, handlers);
}

}  // namespace voxnote
