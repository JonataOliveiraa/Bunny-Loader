#pragma once
#include "Asset.h"
#include "FieldInfo.h"
#include "Texture.h"

#include <cstdint>
#include <deque>
#include <map>
#include <memory>
#include <string>
#include <vector>

struct Game {
    std::map<std::string, FieldInfo> fields;
    std::map<uint32_t, Il2CppObject*> handles;
    uint32_t nextHandle = 1;
    std::deque<Texture> textures;
    std::map<std::string, Texture*> content;
    std::vector<Il2CppObject*> repository;
    std::vector<std::unique_ptr<char[]>> strings;
    std::vector<std::string> log;
    std::vector<std::string> misuse;
    int loads = 0;
    int decodes = 0;
    int destroyed = 0;
    int nextOrder = 1;
    void (*assetLoad)(Il2CppObject*, const MethodInfo*) = nullptr;
    Il2CppObject* (*textureLoad)(Il2CppObject*, Il2CppString*, const MethodInfo*) = nullptr;
    void* (*layoutGetTexture)(void*, const MethodInfo*) = nullptr;
    Il2CppObject* layoutVanilla = nullptr;

    Texture* texture(int width, int height, std::string origin);
    void loadAsset(Asset* asset);
    Texture* loadTexture(const std::string& name);
    int logged(const std::string& text) const;

    static void loadAssetOriginal(Il2CppObject* asset, const MethodInfo* method);
    static Il2CppObject* loadTextureOriginal(Il2CppObject* manager, Il2CppString* name, const MethodInfo* method);
    static void* layoutGetTextureOriginal(void*, const MethodInfo*);
    void* layoutTexture(void* layout);
};

Game& game();
