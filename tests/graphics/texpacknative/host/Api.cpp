#include "Game.h"
#include "il2cpp/Api.h"

namespace bl::il2cpp {

Api& api() {
    static Api instance = [] {
        Api a;
        a.field_static_get_value = [](FieldInfo* field, void* out) {
            if (field->array) *static_cast<Il2CppArray**>(out) = field->array;
            else *static_cast<bool*>(out) = field->flag;
        };
        a.field_get_name = [](FieldInfo* field) { return field->name.c_str(); };
        a.field_get_type = [](FieldInfo*) { return reinterpret_cast<const Il2CppType*>(1); };
        a.class_from_il2cpp_type = [](const Il2CppType*) { return reinterpret_cast<Il2CppClass*>(1); };
        a.class_get_element_class = [](Il2CppClass*) { return reinterpret_cast<Il2CppClass*>(1); };
        a.class_get_method_from_name = [](Il2CppClass*, const char* name, int) { return reinterpret_cast<const MethodInfo*>(name); };
        a.gchandle_new = [](Il2CppObject* object, bool) {
            Game& g = game();
            g.handles[g.nextHandle] = object;
            return g.nextHandle++;
        };
        a.gchandle_free = [](uint32_t handle) {
            if (game().handles.erase(handle) != 1) game().misuse.push_back("freed handle " + std::to_string(handle) + " twice");
        };
        a.gchandle_get_target = [](uint32_t handle) -> Il2CppObject* {
            const auto found = game().handles.find(handle);
            if (found != game().handles.end()) return found->second;
            game().misuse.push_back("read freed handle " + std::to_string(handle));
            return nullptr;
        };
        return a;
    }();
    return instance;
}

}
