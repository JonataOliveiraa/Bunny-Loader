#pragma once
#include "il2cpp/Types.h"

#include <cstdint>
#include <string>
#include <vector>

struct Texture : Il2CppObject {
    int width = 0;
    int height = 0;
    int order = 0;
    bool destroyed = false;
    std::string origin;
    std::vector<uint8_t> pixels;
};
