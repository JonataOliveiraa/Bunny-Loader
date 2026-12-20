#pragma once
#include "il2cpp/Types.h"

#include <string>

struct Asset : Il2CppObject {
    std::string name;
    Il2CppObject* value = nullptr;
    Il2CppObject* source = nullptr;
    int state = 0;
};
