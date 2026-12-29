#include "content/common/ContentAssets.h"
#include "embed/unloaded-icon.h"
#include "core/Log.h"
#include "il2cpp/Api.h"
#include "il2cpp/Resolver.h"
#include "il2cpp/Signature.h"

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <map>

namespace bl::runtime::content {

namespace {

struct Refs {
    bool tried = false, ok = false;
    Il2CppClass* byteCls = nullptr;
    Il2CppClass* unityTex = nullptr;
    Il2CppClass* gameTex = nullptr;
    Il2CppClass* assetCls = nullptr;
    Il2CppClass* localizedTextCls = nullptr;
    const MethodInfo* unityCtor = nullptr;
    const MethodInfo* unityCtorNoMips = nullptr;
    const MethodInfo* loadImage = nullptr;
    const MethodInfo* setFilterMode = nullptr;
    const MethodInfo* setWrapMode = nullptr;
    const MethodInfo* getWidth = nullptr;
    const MethodInfo* getHeight = nullptr;
    const MethodInfo* gameCtor = nullptr;
    const MethodInfo* assetCtor = nullptr;
    const MethodInfo* assetSubmit = nullptr;
    const MethodInfo* localizedTextCtor = nullptr;
    const MethodInfo* activeCulture = nullptr;
    const MethodInfo* cultureName = nullptr;
    const MethodInfo* arraySet = nullptr;
    const MethodInfo* destroy = nullptr;
    const MethodInfo* writableData = nullptr;
    const MethodInfo* rawDataSize = nullptr;
    const MethodInfo* apply = nullptr;
    const MethodInfo* getFormat = nullptr;
    int32_t valueOffset = -1, widthOffset = -1, heightOffset = -1, unityOffset = -1;
    int32_t nameOffset = -1, sourceOffset = -1, stateOffset = -1, disposedOffset = -1;
    const MethodInfo* assetLoad = nullptr;
};

Refs& refs() {
    static Refs r;
    if (r.tried) return r;
    r.tried = true;
    using namespace il2cpp;
    auto& a = api();
    auto sig = [](Il2CppClass* c, const char* s) -> const MethodInfo* {
        return c ? findMethodBySignature(c, parseSignature(s)) : nullptr;
    };
    Il2CppClass* conv = findClass({"UnityEngine", "ImageConversion", {}});
    Il2CppClass* unityTexBase = findClass({"UnityEngine", "Texture", {}});
    Il2CppClass* textures = findClass({"Terraria.GameContent", "TextureAssets", {}});
    Il2CppClass* language = findClass({"Terraria.Localization", "Language", {}});
    Il2CppClass* culture = findClass({"Terraria.Localization", "GameCulture", {}});
    Il2CppClass* array = findClass({"System", "Array", {}});
    r.byteCls = findClass({"System", "Byte", {}});
    r.unityTex = findClass({"UnityEngine", "Texture2D", {}});
    r.gameTex = findClass({"Microsoft.Xna.Framework.Graphics", "Texture2D", {}});
    r.localizedTextCls = findClass({"Terraria.Localization", "LocalizedText", {}});

    Il2CppObject* items = nullptr;
    if (FieldInfo* f = textures ? findField(textures, "Item") : nullptr) a.field_static_get_value(f, &items);
    if (items) r.assetCls = a.class_get_element_class(a.object_get_class(items));
    r.valueOffset = r.assetCls ? fieldOffset(r.assetCls, "Value") : -1;
    r.nameOffset = r.assetCls ? fieldOffset(r.assetCls, "<Name>k__BackingField") : -1;
    r.sourceOffset = r.assetCls ? fieldOffset(r.assetCls, "<Source>k__BackingField") : -1;
    r.stateOffset = r.assetCls ? fieldOffset(r.assetCls, "<State>k__BackingField") : -1;
    r.disposedOffset = r.assetCls ? fieldOffset(r.assetCls, "<IsDisposed>k__BackingField") : -1;
    r.assetLoad = r.assetCls ? a.class_get_method_from_name(r.assetCls, "ActionUnityLoad", 0) : nullptr;
    r.widthOffset = r.gameTex ? fieldOffset(r.gameTex, "Width") : -1;
    r.heightOffset = r.gameTex ? fieldOffset(r.gameTex, "Height") : -1;
    r.unityOffset = r.gameTex ? fieldOffset(r.gameTex, "_unityTexture") : -1;
    r.destroy = sig(findClass({"UnityEngine", "Object", {}}), "void Destroy(Object obj)");
    r.unityCtor = sig(r.unityTex, "void .ctor(int width, int height)");
    r.unityCtorNoMips = sig(r.unityTex, "void .ctor(int width, int height, TextureFormat textureFormat, bool mipChain)");
    r.loadImage = sig(conv, "bool LoadImage(Texture2D tex, byte[] data, bool markNonReadable)");
    r.writableData = r.unityTex ? a.class_get_method_from_name(r.unityTex, "GetWritableImageData", 1) : nullptr;
    r.rawDataSize = r.unityTex ? a.class_get_method_from_name(r.unityTex, "GetRawImageDataSize", 0) : nullptr;
    r.apply = sig(r.unityTex, "void Apply(bool updateMipmaps, bool makeNoLongerReadable)");
    r.getFormat = r.unityTex ? a.class_get_method_from_name(r.unityTex, "get_format", 0) : nullptr;
    r.setFilterMode = unityTexBase ? a.class_get_method_from_name(unityTexBase, "set_filterMode", 1) : nullptr;
    r.setWrapMode = unityTexBase ? a.class_get_method_from_name(unityTexBase, "set_wrapMode", 1) : nullptr;
    r.getWidth = unityTexBase ? a.class_get_method_from_name(unityTexBase, "get_width", 0) : nullptr;
    r.getHeight = unityTexBase ? a.class_get_method_from_name(unityTexBase, "get_height", 0) : nullptr;
    r.gameCtor = sig(r.gameTex, "void .ctor(Texture2D texture)");
    r.assetCtor = r.assetCls ? a.class_get_method_from_name(r.assetCls, ".ctor", 1) : nullptr;
    r.assetSubmit = r.assetCls ? a.class_get_method_from_name(r.assetCls, "SubmitLoadedContent", 2) : nullptr;
    r.localizedTextCtor = sig(r.localizedTextCls, "void .ctor(string key, string text)");
    r.activeCulture = language ? a.class_get_method_from_name(language, "get_ActiveCulture", 0) : nullptr;
    r.cultureName = culture ? a.class_get_method_from_name(culture, "get_Name", 0) : nullptr;
    r.arraySet = sig(array, "void SetValue(object value, int index)");

    r.ok = r.byteCls && r.unityTex && r.gameTex && r.assetCls && r.localizedTextCls && r.unityCtor &&
           r.loadImage && r.gameCtor && r.assetCtor && r.assetSubmit && r.localizedTextCtor &&
           r.arraySet && a.array_new;
    if (!r.ok) {
        BL_ERROR("mod content: references missing (Asset<Texture2D>=%p LoadImage=%p "
                 "LocalizedText.ctor=%p SetValue=%p)", (void*)r.assetCls, (void*)r.loadImage,
                 (void*)r.localizedTextCtor, (void*)r.arraySet);
    }
    return r;
}

bool invoke(const MethodInfo* m, void* self, void** args, const char* what,
            Il2CppObject** ret = nullptr) {
    Il2CppObject* exc = nullptr;
    Il2CppObject* r = il2cpp::api().runtime_invoke(m, self, args, &exc);
    if (exc) {
        BL_ERROR("mod content: %s threw an exception", what);
        return false;
    }
    if (ret) *ret = r;
    return true;
}

Il2CppObject* invokeValue(const MethodInfo* m, void* self, void** args, const char* what) {
    Il2CppObject* r = nullptr;
    return invoke(m, self, args, what, &r) ? r : nullptr;
}

int unboxInt(Il2CppObject* o) {
    return o ? *reinterpret_cast<int*>(reinterpret_cast<char*>(o) + sizeof(Il2CppObject)) : 0;
}

Il2CppArray* readBytes(const std::string& path, const unsigned char* data, size_t size) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (data) {
        Il2CppArray* bytes = a.array_new(r.byteCls, size);
        if (bytes) std::memcpy(arrayData(bytes), data, size);
        return bytes;
    }
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) { BL_ERROR("mod content: texture does not open: %s", path.c_str()); return nullptr; }
    std::fseek(f, 0, SEEK_END);
    const long n = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    Il2CppArray* bytes = n > 0 ? a.array_new(r.byteCls, static_cast<uintptr_t>(n)) : nullptr;
    const size_t got = bytes ? std::fread(arrayData(bytes), 1, static_cast<size_t>(n), f) : 0;
    std::fclose(f);
    if (!bytes || got != static_cast<size_t>(n)) {
        BL_ERROR("mod content: unreadable texture: %s", path.c_str());
        return nullptr;
    }
    return bytes;
}

}

static Il2CppObject* decodeGameTexture(const std::string& path, const unsigned char* data, size_t size,
                                       const std::string& what, int filterMode, bool lean, int* width, int* height) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (!r.ok || (lean && !r.unityCtorNoMips)) return nullptr;
    Il2CppArray* bytes = readBytes(path, data, size);
    if (!bytes) return nullptr;

    Il2CppObject* ut = a.object_new(r.unityTex);
    int two = 2;
    if (lean) {
        int rgba32 = 4;
        uint8_t mipChain = 0;
        void* c0[4] = {&two, &two, &rgba32, &mipChain};
        if (!invoke(r.unityCtorNoMips, ut, c0, "Texture2D(2,2,RGBA32,false)")) return nullptr;
    } else {
        void* c1[2] = {&two, &two};
        if (!invoke(r.unityCtor, ut, c1, "Texture2D(2,2)")) return nullptr;
    }
    uint8_t nonReadable = lean ? 1 : 0;
    void* c2[3] = {ut, bytes, &nonReadable};
    Il2CppObject* ok = invokeValue(r.loadImage, nullptr, c2, "ImageConversion.LoadImage");
    if (!ok || !*(reinterpret_cast<uint8_t*>(ok) + sizeof(Il2CppObject))) {
        BL_ERROR("mod content: Unity did not decode the texture of %s", what.c_str());
        if (r.destroy) { void* args[1] = {ut}; invoke(r.destroy, nullptr, args, "Object.Destroy"); }
        return nullptr;
    }
    if (r.setFilterMode) {
        void* c3[1] = {&filterMode};
        invoke(r.setFilterMode, ut, c3, "Texture.filterMode");
    }
    if (r.setWrapMode) {
        int clamp = 1;
        void* c3[1] = {&clamp};
        invoke(r.setWrapMode, ut, c3, "Texture.wrapMode");
    }
    if (r.getWidth && width) *width = unboxInt(invokeValue(r.getWidth, ut, nullptr, "Texture.width"));
    if (r.getHeight && height) *height = unboxInt(invokeValue(r.getHeight, ut, nullptr, "Texture.height"));

    Il2CppObject* gt = a.object_new(r.gameTex);
    void* c4[1] = {ut};
    if (!invoke(r.gameCtor, gt, c4, "game Texture2D")) return nullptr;
    return gt;
}

Il2CppObject* loadGameTexture(const std::string& path, const unsigned char* data, size_t size,
                              const std::string& what, int filterMode, int* width, int* height) {
    return decodeGameTexture(path, data, size, what, filterMode, false, width, height);
}

Il2CppObject* loadPackTexture(const std::string& path, int* width, int* height) {
    return decodeGameTexture(path, nullptr, 0, path, 0, true, width, height);
}

bool isVanillaTexturePath(const std::string& path) {
    return path.rfind("Terraria/", 0) == 0 || path.rfind("Terraria\\", 0) == 0;
}

Il2CppObject* loadTextureAsset(const std::string& path, const unsigned char* data, size_t size,
                               const std::string& assetName, int* width, int* height) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (!data && isVanillaTexturePath(path)) {
        bool missing = false;
        Il2CppObject* asset = vanillaTextureAsset(path, &missing);
        if (!asset) {
            BL_ERROR(missing ? "mod content %s: the game image '%s' does not exist on mobile"
                             : "mod content %s: no game texture named '%s'", assetName.c_str(), path.c_str());
            return nullptr;
        }
        int w = 0, h = 0;
        textureAssetSize(asset, &w, &h);
        if (width) *width = w;
        if (height) *height = h;
        return asset;
    }
    Il2CppObject* gt = loadGameTexture(path, data, size, assetName, 0, width, height);
    if (!gt) return nullptr;
    return wrapTextureAsset(gt, assetName);
}

Il2CppObject* wrapTextureAsset(Il2CppObject* gameTexture, const std::string& assetName) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (!r.ok || !gameTexture) return nullptr;
    Il2CppObject* asset = a.object_new(r.assetCls);
    void* c5[1] = {a.string_new(assetName.c_str())};
    if (!invoke(r.assetCtor, asset, c5, "Asset.ctor")) return nullptr;
    void* c6[2] = {gameTexture, nullptr};
    if (!invoke(r.assetSubmit, asset, c6, "Asset.SubmitLoadedContent")) return nullptr;
    return asset;
}

namespace {

void* unboxPointer(Il2CppObject* o) {
    return o ? *reinterpret_cast<void**>(reinterpret_cast<char*>(o) + sizeof(Il2CppObject)) : nullptr;
}

uint64_t unboxU64(Il2CppObject* o) {
    return o ? *reinterpret_cast<uint64_t*>(reinterpret_cast<char*>(o) + sizeof(Il2CppObject)) : 0;
}

void destroyUnityTexture(Il2CppObject* ut) {
    const Refs& r = refs();
    if (!r.destroy || !ut) return;
    void* args[1] = {ut};
    invoke(r.destroy, nullptr, args, "Object.Destroy");
}

Il2CppObject* newRawTexture(int width, int height) {
    const Refs& r = refs();
    Il2CppObject* ut = il2cpp::api().object_new(r.unityTex);
    int w = width, h = height, rgba32 = 4;
    uint8_t mipChain = 0;
    void* args[4] = {&w, &h, &rgba32, &mipChain};
    return invoke(r.unityCtorNoMips, ut, args, "Texture2D(w,h,RGBA32,false)") ? ut : nullptr;
}

uint8_t* pixelsOf(Il2CppObject* ut, uint64_t* size) {
    const Refs& r = refs();
    int frame = 0;
    void* args[1] = {&frame};
    auto* data = static_cast<uint8_t*>(unboxPointer(invokeValue(r.writableData, ut, args, "Texture2D.GetWritableImageData")));
    *size = unboxU64(invokeValue(r.rawDataSize, ut, nullptr, "Texture2D.GetRawImageDataSize"));
    return data;
}

}

bool rawTextureUploadAvailable() {
    const Refs& r = refs();
    return r.ok && r.unityCtorNoMips && r.writableData && r.rawDataSize && r.apply;
}

Il2CppObject* textureAssetFromPixels(const uint8_t* rgba, int width, int height, const std::string& assetName) {
    return wrapTextureAsset(gameTextureFromPixels(rgba, width, height, assetName), assetName);
}

Il2CppObject* gameTextureFromPixels(const uint8_t* rgba, int width, int height, const std::string& assetName) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (!rawTextureUploadAvailable() || !rgba || width <= 0 || height <= 0) return nullptr;
    Il2CppObject* ut = newRawTexture(width, height);
    if (!ut) return nullptr;
    uint64_t size = 0;
    uint8_t* data = pixelsOf(ut, &size);
    const uint64_t expected = static_cast<uint64_t>(width) * static_cast<uint64_t>(height) * 4u;
    if (!data || size != expected) {
        BL_ERROR("mod content: %s: the texture holds %llu bytes of pixels, %llu expected", assetName.c_str(),
                 static_cast<unsigned long long>(size), static_cast<unsigned long long>(expected));
        destroyUnityTexture(ut);
        return nullptr;
    }
    std::memcpy(data, rgba, expected);
    uint8_t mips = 0, noLongerReadable = 0;
    void* c0[2] = {&mips, &noLongerReadable};
    if (!invoke(r.apply, ut, c0, "Texture2D.Apply")) return nullptr;
    if (r.setFilterMode) {
        int point = 0;
        void* c1[1] = {&point};
        invoke(r.setFilterMode, ut, c1, "Texture.filterMode");
    }
    if (r.setWrapMode) {
        int clamp = 1;
        void* c1[1] = {&clamp};
        invoke(r.setWrapMode, ut, c1, "Texture.wrapMode");
    }
    Il2CppObject* gt = a.object_new(r.gameTex);
    void* c2[1] = {ut};
    if (!invoke(r.gameCtor, gt, c2, "game Texture2D")) return nullptr;
    return gt;
}

void checkTextureAgainstUnity(const std::string& path, const uint8_t* rgba, int width, int height,
                              const std::string& assetName) {
    const Refs& r = refs();
    if (!rawTextureUploadAvailable() || !r.getFormat || !r.getWidth || !r.getHeight) return;
    Il2CppArray* bytes = readBytes(path, nullptr, 0);
    Il2CppObject* ut = bytes ? newRawTexture(2, 2) : nullptr;
    if (!ut) return;
    uint8_t readable = 0;
    void* c0[3] = {ut, bytes, &readable};
    Il2CppObject* ok = invokeValue(r.loadImage, nullptr, c0, "ImageConversion.LoadImage");
    if (!ok || !*(reinterpret_cast<uint8_t*>(ok) + sizeof(Il2CppObject))) {
        BL_INFO("texture check %s: Unity does not decode it", assetName.c_str());
        destroyUnityTexture(ut);
        return;
    }
    const int format = unboxInt(invokeValue(r.getFormat, ut, nullptr, "Texture2D.format"));
    const int uw = unboxInt(invokeValue(r.getWidth, ut, nullptr, "Texture.width"));
    const int uh = unboxInt(invokeValue(r.getHeight, ut, nullptr, "Texture.height"));
    uint64_t size = 0;
    const uint8_t* data = pixelsOf(ut, &size);
    const uint64_t pixels = static_cast<uint64_t>(width) * static_cast<uint64_t>(height);
    if (uw != width || uh != height || !data || size != pixels * 4 || (format != 4 && format != 5)) {
        BL_INFO("texture check %s: Unity gives %dx%d format %d with %llu bytes, ours is %dx%d RGBA32",
                assetName.c_str(), uw, uh, format, static_cast<unsigned long long>(size), width, height);
        destroyUnityTexture(ut);
        return;
    }
    uint64_t differ = 0, first = 0;
    uint8_t theirs[4]{};
    for (uint64_t i = 0; i < pixels; ++i) {
        const uint8_t* p = data + i * 4;
        const uint8_t u[4] = {format == 4 ? p[0] : p[1], format == 4 ? p[1] : p[2], format == 4 ? p[2] : p[3], format == 4 ? p[3] : p[0]};
        if (std::memcmp(u, rgba + i * 4, 4) != 0) {
            if (!differ++) {
                first = i;
                std::memcpy(theirs, u, 4);
            }
        }
    }
    if (!differ) {
        BL_INFO("texture check %s: identical to Unity (%dx%d, Unity format %d)", assetName.c_str(), width, height, format);
    } else {
        const uint8_t* o = rgba + first * 4;
        BL_INFO("texture check %s: %llu of %llu pixels differ (Unity format %d); first at x=%d y=%d: ours %u,%u,%u,%u Unity %u,%u,%u,%u",
                assetName.c_str(), static_cast<unsigned long long>(differ), static_cast<unsigned long long>(pixels), format,
                static_cast<int>(first % width), static_cast<int>(first / width), o[0], o[1], o[2], o[3],
                theirs[0], theirs[1], theirs[2], theirs[3]);
    }
    destroyUnityTexture(ut);
}

Il2CppObject* missingTextureAsset(int* width, int* height) {
    static uint32_t handle = 0;
    auto& a = il2cpp::api();
    Il2CppObject* asset = handle ? a.gchandle_get_target(handle) : nullptr;
    if (!asset) {
        int w = 0, h = 0;
        asset = loadTextureAsset("", bl_unloaded_icon_png, bl_unloaded_icon_png_len, "bl/MissingTexture", &w, &h);
        if (!asset) return nullptr;
        handle = a.gchandle_new(asset, false);
    }
    int w = 0, h = 0;
    textureAssetSize(asset, &w, &h);
    if (width) *width = w;
    if (height) *height = h;
    return asset;
}

std::string textureAssetName(Il2CppObject* asset) {
    const auto& r = refs();
    if (!asset || il2cpp::api().object_get_class(asset) != r.assetCls || r.nameOffset < 0) return {};
    auto* name = *reinterpret_cast<Il2CppString**>(reinterpret_cast<char*>(asset) + r.nameOffset);
    std::string result;
    if (name) for (int i = 0; i < name->length; ++i) {
        if (name->chars[i] > 127) return {};
        result += static_cast<char>(name->chars[i]);
    }
    return result;
}

Il2CppObject* textureAssetValue(Il2CppObject* asset) {
    const auto& r = refs();
    return asset && r.valueOffset >= 0 && il2cpp::api().object_get_class(asset) == r.assetCls
        ? *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(asset) + r.valueOffset) : nullptr;
}

Il2CppObject* textureAssetSource(Il2CppObject* asset) {
    const auto& r = refs();
    return asset && r.sourceOffset >= 0 && il2cpp::api().object_get_class(asset) == r.assetCls
        ? *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(asset) + r.sourceOffset) : nullptr;
}

int textureAssetState(Il2CppObject* asset) {
    const auto& r = refs();
    return asset && r.stateOffset >= 0 && il2cpp::api().object_get_class(asset) == r.assetCls
        ? *reinterpret_cast<int*>(reinterpret_cast<char*>(asset) + r.stateOffset) : -1;
}

bool replaceTextureAssetValue(Il2CppObject* asset, Il2CppObject* value, Il2CppObject* source, int state) {
    const auto& r = refs();
    auto& a = il2cpp::api();
    if (!asset || state < 0 || state > 2 || (state == 2 && !value) || r.valueOffset < 0 || r.sourceOffset < 0 || r.stateOffset < 0 || r.disposedOffset < 0 ||
        !a.gc_wbarrier_set_field || a.object_get_class(asset) != r.assetCls) return false;
    auto* bytes = reinterpret_cast<char*>(asset);
    if (*reinterpret_cast<bool*>(bytes + r.disposedOffset)) return false;
    a.gc_wbarrier_set_field(asset, reinterpret_cast<void**>(bytes + r.valueOffset), value);
    a.gc_wbarrier_set_field(asset, reinterpret_cast<void**>(bytes + r.sourceOffset), source);
    *reinterpret_cast<int*>(bytes + r.stateOffset) = state;
    return true;
}

std::vector<Il2CppObject*> textureAssets() {
    auto& a = il2cpp::api();
    const auto& r = refs();
    std::vector<Il2CppObject*> result;
    if (!r.assetCls) return result;
    auto add = [&](Il2CppObject* object) {
        if (object && a.object_get_class(object) == r.assetCls) result.push_back(object);
    };
    auto addArray = [&](Il2CppObject* object) {
        if (!object) return;
        auto* cls = a.object_get_class(object);
        if (a.class_get_rank(cls) < 1 || a.class_get_element_class(cls) != r.assetCls) return;
        auto* array = reinterpret_cast<Il2CppArray*>(object);
        auto** values = static_cast<Il2CppObject**>(arrayData(array));
        for (uintptr_t i = 0; i < array->length; ++i) add(values[i]);
    };
    auto* cls = il2cpp::findClass({"Terraria.GameContent", "TextureAssets", {}});
    void* iter = nullptr;
    while (auto* field = cls ? a.class_get_fields(cls, &iter) : nullptr) {
        if (!(a.field_get_flags(field) & 0x10)) continue;
        auto* type = a.class_from_il2cpp_type(a.field_get_type(field));
        if (!type || (type != r.assetCls && (a.class_get_rank(type) < 1 || a.class_get_element_class(type) != r.assetCls))) continue;
        Il2CppObject* object = nullptr;
        a.field_static_get_value(field, &object);
        add(object);
        addArray(object);
    }
    auto* main = il2cpp::findClass({"Terraria", "Main", {}});
    auto* assets = main ? il2cpp::findField(main, "Assets") : nullptr;
    Il2CppObject* repository = nullptr;
    if (assets) a.field_static_get_value(assets, &repository);
    const int32_t lockOffset = repository ? il2cpp::fieldOffset(a.object_get_class(repository), "_requestLock") : -1;
    auto* requestLock = lockOffset >= 0 ? *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(repository) + lockOffset) : nullptr;
    if (!requestLock || !a.monitor_enter || !a.monitor_exit) return result;
    a.monitor_enter(requestLock);
    struct Unlock {
        Il2CppObject* object;
        ~Unlock() { il2cpp::api().monitor_exit(object); }
    } unlock{requestLock};
    const int32_t offset = repository ? il2cpp::fieldOffset(a.object_get_class(repository), "_assets") : -1;
    auto* dictionary = offset >= 0 ? *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(repository) + offset) : nullptr;
    if (!dictionary) return result;
    auto* dictClass = a.object_get_class(dictionary);
    auto* countMethod = a.class_get_method_from_name(dictClass, "get_Count", 0);
    auto* valuesMethod = a.class_get_method_from_name(dictClass, "get_Values", 0);
    if (!countMethod || !valuesMethod) return result;
    const int count = unboxInt(invokeValue(countMethod, dictionary, nullptr, "Assets.Count"));
    auto* values = invokeValue(valuesMethod, dictionary, nullptr, "Assets.Values");
    auto* copy = values ? a.class_get_method_from_name(a.object_get_class(values), "CopyTo", 2) : nullptr;
    if (count <= 0 || !copy) return result;
    auto* arrayType = a.class_from_il2cpp_type(a.method_get_param(copy, 0));
    if (!arrayType || a.class_get_rank(arrayType) != 1) return result;
    auto* array = a.array_new(a.class_get_element_class(arrayType), static_cast<uintptr_t>(count));
    if (!array) return result;
    int zero = 0;
    void* args[] = {array, &zero};
    if (invoke(copy, values, args, "Assets.Values.CopyTo")) {
        auto** entries = static_cast<Il2CppObject**>(arrayData(array));
        for (int i = 0; i < count; ++i) add(entries[i]);
    }
    return result;
}

bool textureAssetSize(Il2CppObject* asset, int* width, int* height) {
    const Refs& r = refs();
    if (!asset || r.valueOffset < 0 || r.widthOffset < 0 || r.heightOffset < 0) return false;
    auto value = [&] { return *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(asset) + r.valueOffset); };
    Il2CppObject* texture = value();
    if (!texture) {
        if (!r.assetLoad || !invoke(r.assetLoad, asset, nullptr, "Asset.ActionUnityLoad")) return false;
        texture = value();
    }
    if (!texture) return false;
    *width = *reinterpret_cast<int*>(reinterpret_cast<char*>(texture) + r.widthOffset);
    *height = *reinterpret_cast<int*>(reinterpret_cast<char*>(texture) + r.heightOffset);
    return *width > 0 && *height > 0;
}

void destroyGameTexture(Il2CppObject* texture) {
    const Refs& r = refs();
    if (!texture || r.unityOffset < 0 || !r.destroy) return;
    auto* unity = *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(texture) + r.unityOffset);
    if (unity) { void* args[1] = {unity}; invoke(r.destroy, nullptr, args, "Object.Destroy"); }
}

bool gameTextureSize(Il2CppObject* texture, int* width, int* height) {
    const Refs& r = refs();
    if (!texture || r.widthOffset < 0 || r.heightOffset < 0 || il2cpp::api().object_get_class(texture) != r.gameTex) return false;
    *width = *reinterpret_cast<int*>(reinterpret_cast<char*>(texture) + r.widthOffset);
    *height = *reinterpret_cast<int*>(reinterpret_cast<char*>(texture) + r.heightOffset);
    return true;
}

bool swapGameTextures(Il2CppObject* first, Il2CppObject* second) {
    const Refs& r = refs();
    auto& a = il2cpp::api();
    if (!first || !second || !r.gameTex || !a.gc_wbarrier_set_field || !a.class_is_valuetype || !a.class_value_size ||
        a.object_get_class(first) != r.gameTex || a.object_get_class(second) != r.gameTex) return false;
    struct Slot { size_t offset, size; bool reference; };
    static const std::vector<Slot> slots = [&] {
        std::vector<Slot> found;
        void* iter = nullptr;
        while (auto* field = a.class_get_fields(r.gameTex, &iter)) {
            if (a.field_get_flags(field) & 0x10) continue;
            auto* type = a.class_from_il2cpp_type(a.field_get_type(field));
            const bool reference = !type || !a.class_is_valuetype(type);
            uint32_t align = 0;
            found.push_back({a.field_get_offset(field), reference ? sizeof(void*) : static_cast<size_t>(a.class_value_size(type, &align)), reference});
        }
        return found;
    }();
    auto* x = reinterpret_cast<char*>(first);
    auto* y = reinterpret_cast<char*>(second);
    for (const auto& slot : slots) {
        if (slot.reference) {
            void* left = *reinterpret_cast<void**>(x + slot.offset);
            void* right = *reinterpret_cast<void**>(y + slot.offset);
            a.gc_wbarrier_set_field(first, reinterpret_cast<void**>(x + slot.offset), right);
            a.gc_wbarrier_set_field(second, reinterpret_cast<void**>(y + slot.offset), left);
        } else {
            std::swap_ranges(x + slot.offset, x + slot.offset + slot.size, y + slot.offset);
        }
    }
    return !slots.empty();
}

std::string activeCultureName() {
    const Refs& r = refs();
    std::string culture;
    if (r.activeCulture && r.cultureName) {
        Il2CppObject* c = invokeValue(r.activeCulture, nullptr, nullptr, "Language.ActiveCulture");
        auto* s = c ? reinterpret_cast<Il2CppString*>(invokeValue(r.cultureName, c, nullptr, "GameCulture.Name"))
                    : nullptr;
        if (s) for (int i = 0; i < s->length; ++i) culture += static_cast<char>(s->chars[i]);
    }
    return culture;
}

std::string textForCulture(const CultureNames& names, const std::string& fallback) {
    const std::string culture = activeCultureName();
    const std::string language = culture.substr(0, culture.find('-'));
    const std::string* match = nullptr;
    for (const auto& n : names) if (n.first == culture) match = &n.second;
    if (!match) for (const auto& n : names) if (n.first.substr(0, n.first.find('-')) == language) match = &n.second;
    if (!match) for (const auto& n : names) if (n.first.empty() || n.first == "en-US") match = &n.second;
    if (!match && !names.empty()) match = &names.front().second;
    return match ? *match : fallback;
}

namespace {

Il2CppObject* languageDictionary() {
    auto& a = il2cpp::api();
    static FieldInfo* instance = nullptr;
    static int32_t offTexts = -2;
    if (offTexts == -2) {
        Il2CppClass* lm = il2cpp::findClass({"Terraria.Localization", "LanguageManager", {}});
        instance = lm ? il2cpp::findField(lm, "Instance") : nullptr;
        offTexts = lm ? il2cpp::fieldOffset(lm, "_localizedTexts") : -1;
    }
    Il2CppObject* manager = nullptr;
    if (instance) a.field_static_get_value(instance, &manager);
    if (!manager || offTexts < 0) return nullptr;
    return *reinterpret_cast<Il2CppObject**>(reinterpret_cast<char*>(manager) + offTexts);
}

void registerLanguageKey(Il2CppString* key, Il2CppObject* text) {
    auto& a = il2cpp::api();
    static const MethodInfo* setItem = nullptr;
    Il2CppObject* dict = languageDictionary();
    if (!dict) return;
    if (!setItem) setItem = a.class_get_method_from_name(a.object_get_class(dict), "set_Item", 2);
    if (!setItem) return;
    void* args[2] = {key, text};
    invoke(setItem, dict, args, "LanguageManager._localizedTexts[chave]");
}

}

Il2CppObject* newLocalizedText(const std::string& key, const std::string& text) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    if (!r.ok) return nullptr;
    Il2CppObject* t = a.object_new(r.localizedTextCls);
    void* c[2] = {a.string_new(key.c_str()), a.string_new(text.c_str())};
    if (!invoke(r.localizedTextCtor, t, c, "LocalizedText.ctor")) return nullptr;
    return t;
}

void addLanguageKey(const std::string& key, Il2CppObject* text) {
    if (text) registerLanguageKey(il2cpp::api().string_new(key.c_str()), text);
}

Il2CppObject* findLanguageText(const std::string& key) {
    auto& a = il2cpp::api();
    static const MethodInfo* tryGet = nullptr;
    Il2CppObject* dict = languageDictionary();
    if (!dict) return nullptr;
    if (!tryGet) tryGet = a.class_get_method_from_name(a.object_get_class(dict), "TryGetValue", 2);
    if (!tryGet) return nullptr;
    Il2CppObject* found = nullptr;
    void* args[2] = {a.string_new(key.c_str()), &found};
    Il2CppObject* exc = nullptr;
    Il2CppObject* boxed = a.runtime_invoke(tryGet, dict, args, &exc);
    if (exc || !boxed || !*reinterpret_cast<bool*>(reinterpret_cast<char*>(boxed) + sizeof(Il2CppObject))) return nullptr;
    return found;
}

bool setLocalizedTextValue(Il2CppObject* text, const std::string& value) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    static const MethodInfo* setValue = nullptr;
    if (!text || !r.localizedTextCls) return false;
    if (!setValue) setValue = a.class_get_method_from_name(r.localizedTextCls, "SetValue", 1);
    if (!setValue) return false;
    void* args[1] = {a.string_new(value.c_str())};
    return invoke(setValue, text, args, "LocalizedText.SetValue");
}

void invalidateItemTooltips() {
    auto& a = il2cpp::api();
    static const MethodInfo* invalidate = nullptr;
    if (!invalidate) {
        Il2CppClass* tooltip = il2cpp::findClass({"Terraria.UI", "ItemTooltip", {}});
        invalidate = tooltip ? a.class_get_method_from_name(tooltip, "InvalidateTooltips", 0) : nullptr;
    }
    if (invalidate) invoke(invalidate, nullptr, nullptr, "ItemTooltip.InvalidateTooltips");
}

std::string localizedTextValue(Il2CppObject* text) {
    auto& a = il2cpp::api();
    const Refs& r = refs();
    static const MethodInfo* getValue = nullptr;
    if (!text || !r.localizedTextCls) return {};
    if (!getValue) getValue = a.class_get_method_from_name(r.localizedTextCls, "get_Value", 0);
    auto* s = getValue ? reinterpret_cast<Il2CppString*>(invokeValue(getValue, text, nullptr, "LocalizedText.Value")) : nullptr;
    std::string out;
    if (s) {
        for (int i = 0; i < s->length; ++i) {
            const uint32_t c = s->chars[i];
            if (c < 0x80) out += static_cast<char>(c);
            else if (c < 0x800) { out += static_cast<char>(0xC0 | (c >> 6)); out += static_cast<char>(0x80 | (c & 0x3F)); }
            else { out += static_cast<char>(0xE0 | (c >> 12)); out += static_cast<char>(0x80 | ((c >> 6) & 0x3F)); out += static_cast<char>(0x80 | (c & 0x3F)); }
        }
    }
    return out;
}

bool setTableElement(FieldInfo* table, int index, Il2CppObject* value) {
    const Refs& r = refs();
    if (!r.ok || !table) return false;
    Il2CppArray* arr = nullptr;
    il2cpp::api().field_static_get_value(table, &arr);
    if (!arr || index < 0 || static_cast<uintptr_t>(index) >= arr->length) return false;
    void* sv[2] = {value, &index};
    return invoke(r.arraySet, arr, sv, "Array.SetValue");
}

namespace {

const MethodInfo* requestTextureMethod(Il2CppClass* repository) {
    static const MethodInfo* inflated = nullptr;
    static bool tried = false;
    if (tried) return inflated;
    tried = true;
    auto& a = il2cpp::api();
    Il2CppClass* texture = il2cpp::findClass({"Microsoft.Xna.Framework.Graphics", "Texture2D", {}});
    Il2CppClass* type = il2cpp::findClass({"System", "Type", {}});
    Il2CppClass* methodInfo = il2cpp::findClass({"System.Reflection", "MethodInfo", {}});
    const MethodInfo* generic = repository ? a.class_get_method_from_name(repository, "Request", 2) : nullptr;
    const MethodInfo* make = methodInfo ? a.class_get_method_from_name(methodInfo, "MakeGenericMethod", 1) : nullptr;
    if (!texture || !type || !generic || !make || !a.method_get_object || !a.method_get_from_reflection || !a.type_get_object) {
        BL_ERROR("vanilla texture: Request<Texture2D> indisponivel (Request=%p MakeGenericMethod=%p)",
                 (void*)generic, (void*)make);
        return nullptr;
    }
    Il2CppObject* reflected = a.method_get_object(generic, repository);
    Il2CppArray* args = a.array_new(type, 1);
    if (!reflected || !args) return nullptr;
    Il2CppObject* textureType = a.type_get_object(a.class_get_type(texture));
    a.gc_wbarrier_set_field(reinterpret_cast<Il2CppObject*>(args), static_cast<void**>(arrayData(args)), textureType);
    void* params[1] = {args};
    Il2CppObject* exc = nullptr;
    const MethodInfo* virt = a.class_get_method_from_name(a.object_get_class(reflected), "MakeGenericMethod", 1);
    if (!virt) virt = make;
    Il2CppObject* made = a.runtime_invoke(virt, reflected, params, &exc);
    if (exc || !made) {
        BL_ERROR("vanilla texture: MakeGenericMethod(Texture2D) threw");
        return nullptr;
    }
    inflated = a.method_get_from_reflection(made);
    return inflated;
}

}

std::string normalizeTextureAssetName(std::string name) {
    for (char& c : name) {
        if (c == '\\') c = '/';
    }
    if (name.rfind("Terraria/", 0) == 0) name.erase(0, 9);
    const size_t dot = name.rfind('.');
    if (dot != std::string::npos && name.find('/', dot) == std::string::npos) name.erase(dot);
    return name;
}

Il2CppObject* vanillaTextureAsset(const std::string& name, bool* missingOnMobile) {
    if (missingOnMobile) *missingOnMobile = false;
    const std::string wanted = normalizeTextureAssetName(name);
    static std::map<std::string, uint32_t> cache;
    auto& a = il2cpp::api();
    auto it = cache.find(wanted);
    if (it != cache.end()) {
        if (Il2CppObject* asset = a.gchandle_get_target(it->second)) return asset;
    }
    Il2CppObject* found = nullptr;
    for (Il2CppObject* asset : textureAssets()) {
        if (normalizeTextureAssetName(textureAssetName(asset)) == wanted) {
            found = asset;
            break;
        }
    }
    if (!found) {
        Il2CppClass* main = il2cpp::findClass({"Terraria", "Main", {}});
        FieldInfo* assets = main ? il2cpp::findField(main, "Assets") : nullptr;
        Il2CppObject* repository = nullptr;
        if (assets) a.field_static_get_value(assets, &repository);
        const MethodInfo* request = repository ? requestTextureMethod(a.object_get_class(repository)) : nullptr;
        if (request) {
            std::string backslashed = wanted;
            for (char& c : backslashed) {
                if (c == '/') c = '\\';
            }
            Il2CppString* str = a.string_new(backslashed.c_str());
            int32_t mode = 2;
            void* params[2] = {str, &mode};
            Il2CppObject* exc = nullptr;
            found = a.runtime_invoke(request, repository, params, &exc);
            if (exc) found = nullptr;
            int w = 0, h = 0;
            if (found && textureAssetSize(found, &w, &h) && w <= 1 && h <= 1) {
                if (missingOnMobile) *missingOnMobile = true;
                return nullptr;
            }
        }
    }
    if (!found) return nullptr;
    cache[wanted] = a.gchandle_new(found, false);
    return found;
}

}
