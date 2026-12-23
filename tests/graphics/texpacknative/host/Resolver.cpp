#include "Game.h"
#include "il2cpp/Resolver.h"

#include <string>

namespace bl::il2cpp {

Il2CppClass* findClass(const TypeRef&) {
    return reinterpret_cast<Il2CppClass*>(1);
}

FieldInfo* findField(Il2CppClass*, std::string_view name) {
    auto& fields = game().fields;
    const auto found = fields.find(std::string(name));
    return found == fields.end() ? nullptr : &found->second;
}

int32_t fieldOffset(Il2CppClass*, std::string_view name) {
    if (name != "TextureId") return -1;
    Asset probe;
    return static_cast<int32_t>(reinterpret_cast<const char*>(&probe.value) -
                                reinterpret_cast<const char*>(&probe));
}

}
