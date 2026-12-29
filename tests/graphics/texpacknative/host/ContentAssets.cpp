#include "Game.h"
#include "content/common/ContentAssets.h"

#include <fstream>
#include <utility>

namespace bl::runtime::content {
namespace {

Asset* asset(Il2CppObject* object) { return static_cast<Asset*>(object); }

Texture* texture(Il2CppObject* object) { return static_cast<Texture*>(object); }

}

Il2CppObject* loadPackTexture(const std::string& path, int* width, int* height) {
    ++game().loads;
    std::ifstream in(path);
    if (!(in >> *width >> *height)) return nullptr;
    return game().texture(*width, *height, path);
}

Il2CppObject* gameTextureFromPixels(const uint8_t* rgba, int width, int height, const std::string& assetName) {
    Texture* created = game().texture(width, height, assetName);
    created->pixels.assign(rgba, rgba + static_cast<size_t>(width) * height * 4);
    return created;
}

void destroyGameTexture(Il2CppObject* object) {
    if (!object) return;
    if (texture(object)->destroyed) game().misuse.push_back("destroyed " + texture(object)->origin + " twice");
    texture(object)->destroyed = true;
    ++game().destroyed;
}

bool gameTextureSize(Il2CppObject* object, int* width, int* height) {
    if (!object || texture(object)->destroyed) return false;
    *width = texture(object)->width;
    *height = texture(object)->height;
    return true;
}

bool swapGameTextures(Il2CppObject* first, Il2CppObject* second) {
    if (!first || !second) return false;
    Texture* a = texture(first);
    Texture* b = texture(second);
    if (a->destroyed || b->destroyed) game().misuse.push_back("swapped a destroyed texture");
    std::swap(a->width, b->width);
    std::swap(a->height, b->height);
    std::swap(a->order, b->order);
    std::swap(a->destroyed, b->destroyed);
    std::swap(a->origin, b->origin);
    std::swap(a->pixels, b->pixels);
    return true;
}

bool textureAssetSize(Il2CppObject* object, int* width, int* height) {
    if (!object) return false;
    if (!asset(object)->value) game().loadAsset(asset(object));
    Il2CppObject* value = asset(object)->value;
    if (!value) return false;
    *width = texture(value)->width;
    *height = texture(value)->height;
    return *width > 0 && *height > 0;
}

std::string textureAssetName(Il2CppObject* object) {
    return object ? asset(object)->name : std::string();
}

Il2CppObject* textureAssetValue(Il2CppObject* object) {
    return object ? asset(object)->value : nullptr;
}

Il2CppObject* textureAssetSource(Il2CppObject* object) {
    return object ? asset(object)->source : nullptr;
}

int textureAssetState(Il2CppObject* object) {
    return object ? asset(object)->state : -1;
}

bool replaceTextureAssetValue(Il2CppObject* object, Il2CppObject* value, Il2CppObject* source, int state) {
    if (!object || state < 0 || state > 2 || (state == 2 && !value)) return false;
    if (value && texture(value)->destroyed) game().misuse.push_back("gave " + asset(object)->name + " a destroyed texture");
    asset(object)->value = value;
    asset(object)->source = source;
    asset(object)->state = state;
    return true;
}

std::vector<Il2CppObject*> textureAssets() {
    return game().repository;
}

}
