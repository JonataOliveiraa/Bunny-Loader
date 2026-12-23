#include "il2cpp/Signature.h"

namespace bl::il2cpp {

// No SpriteBatch on the host: signature lookup finds nothing, so the HUD
// draw hooks stay uninstalled and fills draw immediately, as before.
Signature parseSignature(std::string_view) { return {}; }

const MethodInfo* findMethodBySignature(Il2CppClass*, const Signature&, bool*, const MethodInfo**) {
    return nullptr;
}

}
