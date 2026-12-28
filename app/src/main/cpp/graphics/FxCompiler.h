#pragma once
#include <cstdint>

namespace bl::graphics {

using FxOpenInclude = int32_t (*)(const char* name, const void* parent, void* context, const void** data, int32_t* size);
using FxCloseInclude = void (*)(const void* data, void* context);

int32_t fxCompile(const uint8_t* source, int32_t length, const char* name, FxOpenInclude open, FxCloseInclude close,
                  void* context, uint8_t** out, char* log, int32_t capacity);

void fxCompileFree(uint8_t* data);

}
