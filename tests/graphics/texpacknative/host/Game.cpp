#include "Game.h"

#include <utility>

Game& game() {
    static Game instance;
    return instance;
}

Texture* Game::texture(int width, int height, std::string origin) {
    Texture& created = textures.emplace_back();
    created.width = width;
    created.height = height;
    created.order = nextOrder++;
    created.origin = std::move(origin);
    return &created;
}

void Game::loadAsset(Asset* asset) {
    (assetLoad ? assetLoad : &Game::loadAssetOriginal)(asset, nullptr);
}

Texture* Game::loadTexture(const std::string& name) {
    auto& buffer = strings.emplace_back(std::make_unique<char[]>(sizeof(Il2CppString) + name.size() * sizeof(char16_t)));
    auto* text = reinterpret_cast<Il2CppString*>(buffer.get());
    text->length = static_cast<int32_t>(name.size());
    char16_t* chars = text->chars;
    for (size_t i = 0; i < name.size(); ++i) chars[i] = static_cast<char16_t>(name[i]);
    return static_cast<Texture*>((textureLoad ? textureLoad : &Game::loadTextureOriginal)(nullptr, text, nullptr));
}

int Game::logged(const std::string& text) const {
    int count = 0;
    for (const auto& line : log) if (line.find(text) != std::string::npos) ++count;
    return count;
}

void Game::loadAssetOriginal(Il2CppObject* object, const MethodInfo*) {
    auto* asset = static_cast<Asset*>(object);
    if (asset->value) return;
    asset->value = game().loadTexture(asset->name);
    asset->state = asset->value ? 2 : 0;
}

void* Game::layoutGetTextureOriginal(void*, const MethodInfo*) {
    return game().layoutVanilla;
}

void* Game::layoutTexture(void* layout) {
    return (layoutGetTexture ? layoutGetTexture : &Game::layoutGetTextureOriginal)(layout, nullptr);
}

Il2CppObject* Game::loadTextureOriginal(Il2CppObject*, Il2CppString* name, const MethodInfo*) {
    std::string key;
    const char16_t* chars = name->chars;
    for (int32_t i = 0; i < name->length; ++i) key += static_cast<char>(chars[i]);
    const auto& content = game().content;
    const auto found = content.find(key);
    return found == content.end() ? nullptr : found->second;
}
