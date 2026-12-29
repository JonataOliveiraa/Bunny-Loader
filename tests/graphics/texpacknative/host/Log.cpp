#include "Game.h"
#include "core/Log.h"

#include <cstdarg>
#include <cstdio>

namespace bl::log {

void write(int, const char* fmt, ...) {
    char line[1024];
    va_list args;
    va_start(args, fmt);
    std::vsnprintf(line, sizeof line, fmt, args);
    va_end(args);
    game().log.emplace_back(line);
}

}
