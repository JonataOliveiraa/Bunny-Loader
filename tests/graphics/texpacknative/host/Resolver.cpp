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

}
