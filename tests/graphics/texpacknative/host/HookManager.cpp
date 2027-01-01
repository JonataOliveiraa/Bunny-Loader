#include "Game.h"
#include "hook/HookManager.h"

#include <string_view>

namespace bl::hook {

bool install(const MethodInfo* method, void* replacement, void** original) {
    const std::string_view name = reinterpret_cast<const char*>(method);
    Game& g = game();
    if (name == "ActionUnityLoad") {
        g.assetLoad = reinterpret_cast<decltype(g.assetLoad)>(replacement);
        *original = reinterpret_cast<void*>(&Game::loadAssetOriginal);
        return true;
    }
    if (name == "LoadTexture2D") {
        g.textureLoad = reinterpret_cast<decltype(g.textureLoad)>(replacement);
        *original = reinterpret_cast<void*>(&Game::loadTextureOriginal);
        return true;
    }
    if (name == "get_Texture") {
        g.layoutGetTexture = reinterpret_cast<decltype(g.layoutGetTexture)>(replacement);
        *original = reinterpret_cast<void*>(&Game::layoutGetTextureOriginal);
        return true;
    }
    return false;
}

}
