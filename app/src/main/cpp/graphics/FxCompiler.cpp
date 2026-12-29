#include "graphics/FxCompiler.h"

#include "bl_fx.h"

#include <cstdio>

namespace bl::graphics {

int32_t fxCompile(const uint8_t* source, int32_t length, const char* name, FxOpenInclude open, FxCloseInclude close,
                  void* context, uint8_t** out, char* log, int32_t capacity) {
    *out = nullptr;
    if (log && capacity > 0) log[0] = '\0';
    if (!source || length <= 0) {
        if (log && capacity > 0) std::snprintf(log, static_cast<size_t>(capacity), "empty source");
        return 0;
    }
    int size = 0;
    char* messages = nullptr;
    const int result = bl_fx_compile(reinterpret_cast<const char*>(source), length, name, open, close, context, out,
                                     &size, &messages);
    if (messages) {
        if (log && capacity > 0) std::snprintf(log, static_cast<size_t>(capacity), "%s", messages);
        bl_fx_free(messages);
    }
    if (result >= 0 && *out && size > 0) return size;
    bl_fx_free(*out);
    *out = nullptr;
    return 0;
}

void fxCompileFree(uint8_t* data) { bl_fx_free(data); }

}
