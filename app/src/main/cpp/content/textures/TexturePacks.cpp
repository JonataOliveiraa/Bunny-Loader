#include "content/textures/TexturePacks.h"
#include "content/textures/BatchOrder.h"
#include "content/textures/MinimapFrame.h"
#include "content/textures/TexturePackNames.h"
#include "content/common/ContentAssets.h"
#include "content/common/PngDecode.h"
#include "core/Log.h"
#include "il2cpp/Api.h"
#include "il2cpp/Resolver.h"
#include "il2cpp/Signature.h"
#include "hook/HookManager.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstring>
#include <dirent.h>
#include <map>
#include <mutex>
#include <unordered_set>
#include <sys/prctl.h>
#include <sys/stat.h>

namespace bl::runtime {
namespace {
struct Pack {
    std::string uid, images;
    bool operator==(const Pack& o) const { return uid == o.uid && images == o.images; }
};
struct Candidate { std::string uid, path, name; bool failed = false; bool alias = false; };
struct NamedSaved { uint32_t asset, value, source, replacement; int state; };
struct UiTexture { std::string key; uint32_t texture = 0, replacement = 0; };
std::mutex g_mutex;
std::vector<Pack> g_pending;
std::vector<Pack> g_active;
std::atomic<bool> g_dirty{false};
bool g_finished = false;
std::vector<Il2CppObject*> g_tableAssets;
std::unordered_set<Il2CppObject*> g_tableSet;
int g_sweep = 0;
std::vector<Il2CppObject*> g_queue;
size_t g_queueAt = 0;
size_t g_hookApplied = 0;
std::chrono::steady_clock::time_point g_queueStart;
constexpr auto kFrameBudget = std::chrono::milliseconds(5);
constexpr auto kSplashBudget = std::chrono::milliseconds(40);
FieldInfo* g_asyncLoaded = nullptr;
FieldInfo* g_showSplash = nullptr;
std::map<std::string, std::vector<Candidate>> g_named;
std::map<Il2CppObject*, NamedSaved> g_namedSaved;
// Seen, no pack match; name never changes, don't re-canonicalize in sweep.
std::unordered_set<Il2CppObject*> g_namedChecked;
int g_sweepRounds = 0;
thread_local bool g_bypass = false;
void (*g_load)(Il2CppObject*, const MethodInfo*) = nullptr;
bool g_hooked = false;
std::mutex g_uiMutex;
std::map<Il2CppObject*, UiTexture> g_uiTextures;
std::vector<Il2CppObject*> g_uiPending;
thread_local bool g_assetLoad = false;
Il2CppObject* (*g_loadTexture)(Il2CppObject*, Il2CppString*, const MethodInfo*) = nullptr;
// Watched HUD fill textures: the vanilla Texture2D each asset held before
// replacement and the pack texture that replaced it. The mobile GUI may
// cache the vanilla Texture2D directly instead of reading the asset every
// draw; then swapping the asset Value alone never reaches the screen, so
// the draw hooks below also swap a cached vanilla pointer for the pack
// Mobile GUI panels are served by Texture_Layout.get_Texture from its own
// dictionary cache, never from Main.Assets, so replacing an asset Value
// alone never reaches them: the minimap frame proved it, and the equipment,
// coin and ammo slot backs staying vanilla while the main inventory slots
// swap points at the same path for them. So get_Texture is hooked generally:
// any TextureId whose canonical name the pack brings returns the pack
// texture for that id (see getTextureHook below). Textures load lazily, one
// per id actually asked for, in the tick instead of inside the draw.
constexpr const char* kMinimapFrameKey = "images/ui/minimap/default/minimapframe";
struct LayoutTexture {
    Il2CppObject* texture = nullptr;
    uint32_t handle = 0;
    std::string path;
    bool failed = false;
    bool warned = false;
};
std::map<std::string, LayoutTexture> g_layoutTextures;
std::unordered_set<std::string> g_layoutUnknownLogged;
int g_packdiagLayoutLogs = 0;
// Slot backs: plain Inventory_Back..25, the highlighted Inventory_BackH..
// 22H family (string literals in the game dump, including the layout
// TextureIds Inventory_Back2H/4H/5H), LastSelected/Pulse/HighlightSlot/
// Research and Inventory_BackHighlight..22 (TextureAssets fields). The
// equipment/coin/ammo GUI caches the vanilla Texture2D directly, like the
// minimap frame did, so neither the asset swap nor the layout hook reaches
// it -- only the main inventory (layout ids inventory_back/back3 in the
// phone log) changed. Every vanilla pointer seen for a slot-back key
// (asset Value before replacement, layout original) is mapped to the pack
// texture and swapped at draw time.
std::map<void*, void*> g_slotBackSwaps;
// Pack textures already serving as a slot back (asset replacement or layout
// decode). A pack pointer must never be registered as the "vanilla" side
// of a swap: the late pairing below once mapped the pack asset texture to
// the layout texture, which at draw time could downgrade an exact variant
// to the layout alias. Cleared with the swaps on restore, before the
// textures are destroyed and their pointers can be reused.
std::unordered_set<void*> g_packSlotTextures;
int g_packdiagSlotLogs = 0;

bool isSlotBackKey(const std::string& key) {
    const std::string prefix = "images/inventory_back";
    if (key.rfind(prefix, 0) != 0) return false;
    const std::string rest = key.substr(prefix.size());
    if (rest.empty() || rest == "h" || rest == "lastselected" || rest == "pulse" ||
        rest == "highlightslot" || rest == "research" || rest == "highlight")
        return true;
    const auto digits = [](std::string_view text) {
        return !text.empty() &&
               std::all_of(text.begin(), text.end(), [](char c) { return c >= '0' && c <= '9'; });
    };
    if (digits(rest)) return true;
    if (rest.back() == 'h' && digits(std::string_view(rest).substr(0, rest.size() - 1))) return true;
    return rest.rfind("highlight", 0) == 0 && digits(std::string_view(rest).substr(9));
}

std::vector<std::string> slotBackKeys() {
    std::vector<std::string> keys = {"images/inventory_back"};
    for (int i = 2; i <= 25; ++i) keys.push_back("images/inventory_back" + std::to_string(i));
    keys.push_back("images/inventory_backh");
    for (int i = 2; i <= 22; ++i) keys.push_back("images/inventory_back" + std::to_string(i) + "h");
    for (const char* named : {"lastselected", "pulse", "highlightslot", "research"})
        keys.push_back(std::string("images/inventory_back") + named);
    keys.push_back("images/inventory_backhighlight");
    for (int i = 2; i <= 22; ++i) keys.push_back("images/inventory_backhighlight" + std::to_string(i));
    return keys;
}

// The plain counterpart a missing variant aliases from the same pack:
// Back2H/BackHighlight2 -> Back2 (same slot kind), BackH/BackHighlight and
// the named variants -> Inventory_Back. The generic plain back is the
// second choice for a numbered variant.
std::vector<std::string> slotBackFallbackKeys(const std::string& key) {
    const std::string plain = "images/inventory_back";
    if (key == plain) return {};
    const std::string rest = key.substr(plain.size());
    std::string counterpart = plain;
    if (rest.size() > 1 && rest.back() == 'h' && rest[0] >= '0' && rest[0] <= '9')
        counterpart = plain + rest.substr(0, rest.size() - 1);
    else if (rest.rfind("highlight", 0) == 0 && rest.size() > 9 && rest[9] >= '0' && rest[9] <= '9')
        counterpart = plain + rest.substr(9);
    if (counterpart == plain) return {plain};
    return {counterpart, plain};
}

void noteSlotBackSwap(const std::string& key, void* vanilla, void* replacement) {
    if (!replacement || !isSlotBackKey(key)) return;
    g_packSlotTextures.insert(replacement);
    if (!vanilla || vanilla == replacement || g_packSlotTextures.count(vanilla)) return;
    if (g_slotBackSwaps.emplace(vanilla, replacement).second && g_packdiagSlotLogs < 80) {
        ++g_packdiagSlotLogs;
        BL_INFO("packdiag slot: %s vanilla %p -> pack %p (draw swap)", key.c_str(), vanilla, replacement);
    }
}
// Item textures (vanilla and pack replacements from TextureAssets.Item) for
// the inventory draw-order fix below; rebuilt by the sweep, never per frame.
std::unordered_set<Il2CppObject*> g_itemAssets;
std::unordered_set<void*> g_itemTextures;
bool g_packHasInventoryPanels = false;
bool g_playerInventory = false;
const MethodInfo* g_playerInventoryGetter = nullptr;
bool g_playerInventoryGetterMissing = false;
int g_packdiagItemLogs = 0;
bool g_packdiagItemOverflowLogged = false;
// Watched HUD textures (packdiag): the vanilla Texture2D each asset
// held before replacement and the pack texture that replaced it. The mobile
// GUI may cache the vanilla Texture2D directly instead of reading the asset
// every draw; then swapping the asset Value alone never reaches the screen,
// so the draw hooks below also swap a cached vanilla pointer for the pack
// one. Pointers stay alive through the g_namedSaved GC handles.
struct Watched { const char* key; void* vanilla = nullptr; void* replacement = nullptr; bool loggedApply = false; };
Watched g_watched[] = {
    {"images/ui/playerresourcesets/fancyclassic/heart_fill"},
    {"images/ui/playerresourcesets/fancyclassic/star_fill"},
};
struct Vec2 { float x, y; };
struct Rect { int32_t x, y, w, h; };
struct NullableRect { uint8_t has; int32_t x, y, w, h; };
struct NullableVec2 { uint8_t has; float x, y; };
struct NullableColor { uint8_t has; uint32_t color; };
// Terraria.Graphics.VertexColors: four Colors (dump-proven layout).
struct VertexColors { uint32_t topLeft, topRight, bottomLeft, bottomRight; };
// One SpriteBatch.Draw call held back until just before End (see the draw
// hooks below); kind selects the overload to replay it through.
enum class DrawKind { Float, Ref, Vector, Dest, DestSimple, PosColor, PosSrcColor, DestColor, RefSrc, RefSrcVector,
                      RefSrcSimple, RefSrcColor, Fast, PosRefSrc, PosRefSrcVector, VertexFloat, VertexVector,
                      VertexRefSrcFloat, VertexRefSrcVector, VertexDest, VertexSimple, VertexRef, VertexFast,
                      Mega, MegaVertex };
struct DeferredDraw {
    void* batch;
    void* texture;
    Vec2 pos;
    Rect dest;
    NullableRect src;
    uint32_t color;
    float rot;
    Vec2 origin;
    float scale;
    Vec2 scaleVec;
    int32_t effects;
    float depth;
    const MethodInfo* method;
    DrawKind kind;
    VertexColors vertex{};
    NullableVec2 posN{}, originN{}, scaleN{};
    NullableRect destN{};
    NullableColor colorN{};
};
// Activation diagnostics (bounded): prove which path ran on the phone
// instead of guessing from the picture. Seen textures reset per inventory
// open; the first slot-back draw swap logs once per pack activation.
int g_drawHooksInstalled = 0;
bool g_packdiagFirstSlotSwapLogged = false;
std::unordered_set<void*> g_packdiagSeenTextures;
int g_packdiagSeenSlot = 0, g_packdiagSeenItem = 0, g_packdiagSeenNeither = 0;
std::vector<DeferredDraw> g_deferredDraws;
bool g_packdiagSweepLogged = false;
int g_packdiagDrawLogs = 0;
int g_packdiagFillLogs = 0;

std::string canonical(std::string name) {
    for (auto& c : name) {
        if (c == '\\') c = '/';
        else if (c >= 'A' && c <= 'Z') c += 'a' - 'A';
    }
    return name;
}

bool directory(const std::string& path) {
    struct stat st{};
    return lstat(path.c_str(), &st) == 0 && S_ISDIR(st.st_mode);
}

void collectPngs(const std::string& images, const std::string& folder, std::vector<std::string>& files) {
    DIR* dir = opendir((images + "/" + folder).c_str());
    if (!dir) return;
    while (dirent* e = readdir(dir)) {
        if (std::string_view(e->d_name) == "." || std::string_view(e->d_name) == "..") continue;
        const std::string name = folder + e->d_name;
        struct stat st{};
        if (lstat((images + "/" + name).c_str(), &st) != 0) continue;
        if (S_ISDIR(st.st_mode)) collectPngs(images, name + "/", files);
        else if (S_ISREG(st.st_mode) && name.size() > 4 && canonical(name.substr(name.size() - 4)) == ".png") files.push_back(name);
    }
    closedir(dir);
}

std::vector<std::string> pngs(const std::string& images) {
    std::vector<std::string> files;
    if (directory(images)) collectPngs(images, {}, files);
    std::sort(files.begin(), files.end());
    return files;
}

std::string pathName(const std::string& file) { return "Images/" + file.substr(0, file.size() - 4); }

bool onUnityMain() {
    char name[16] = {};
    prctl(PR_GET_NAME, name, 0, 0, 0);
    return std::strcmp(name, "UnityMain") == 0;
}

Il2CppArray* itemTable() {
    static FieldInfo* field = nullptr;
    if (!field) {
        Il2CppClass* cls = il2cpp::findClass({"Terraria.GameContent", "TextureAssets", {}});
        field = cls ? il2cpp::findField(cls, "Item") : nullptr;
        if (!field) return nullptr;
    }
    Il2CppArray* items = nullptr;
    il2cpp::api().field_static_get_value(field, &items);
    return items;
}

bool itemTableReady() {
    Il2CppArray* items = itemTable();
    return items && items->length > 1 && static_cast<Il2CppObject**>(arrayData(items))[1];
}

// Rebuild the item texture set from the table: each asset's current Value
// plus, for replaced assets, the vanilla texture the GUI may have cached
// and the pack replacement. Rebuilding (instead of only adding) drops
// pointers the game may have freed and reused for another texture.
void collectItemTextures() {
    Il2CppArray* items = itemTable();
    if (!items) return;
    auto& a = il2cpp::api();
    g_itemTextures.clear();
    auto** assets = static_cast<Il2CppObject**>(arrayData(items));
    for (uintptr_t i = 0; i < items->length; ++i) {
        Il2CppObject* asset = assets[i];
        if (!asset) continue;
        g_itemAssets.insert(asset);
        if (Il2CppObject* value = content::textureAssetValue(asset)) g_itemTextures.insert(value);
        auto saved = g_namedSaved.find(asset);
        if (saved == g_namedSaved.end()) continue;
        if (Il2CppObject* replacement = a.gchandle_get_target(saved->second.replacement)) g_itemTextures.insert(replacement);
        if (saved->second.value) {
            if (Il2CppObject* vanilla = a.gchandle_get_target(saved->second.value)) g_itemTextures.insert(vanilla);
        }
    }
}

bool applyNamed(Il2CppObject* original, bool loadOriginal = true) {
    const std::string name = content::textureAssetName(original);
    auto candidates = g_named.find(canonical(name));
    if (candidates == g_named.end()) return false;
    auto& a = il2cpp::api();
    auto saved = g_namedSaved.find(original);
    if (saved != g_namedSaved.end()) {
        Il2CppObject* replacement = a.gchandle_get_target(saved->second.replacement);
        // Re-note on every reapply: an asset first applied before its
        // vanilla Value loaded (value nullptr) never registered the vanilla
        // pointer, and a Value the game overwrote since is exactly the
        // vanilla texture the GUI may have cached. The pack-pointer guard
        // in noteSlotBackSwap keeps a current pack Value from being
        // registered as vanilla.
        const std::string key = canonical(name);
        noteSlotBackSwap(key, content::textureAssetValue(original), replacement);
        if (saved->second.value)
            noteSlotBackSwap(key, a.gchandle_get_target(saved->second.value), replacement);
        // Keep the original Source: the asset stays a faithful vanilla asset
        // with only its Value swapped, so managed reload/Wait paths that
        // consult Source do not see a sourceless asset.
        return content::replaceTextureAssetValue(original, replacement,
                                                 saved->second.source ? a.gchandle_get_target(saved->second.source) : nullptr);
    }
    const bool bypass = g_bypass;
    g_bypass = true;
    int ow = 0, oh = 0;
    const bool dimensions = (loadOriginal || content::textureAssetValue(original)) && content::textureAssetSize(original, &ow, &oh);
    auto* value = content::textureAssetValue(original);
    auto* source = content::textureAssetSource(original);
    const int state = content::textureAssetState(original);
    if (state < 0) { g_bypass = bypass; return false; }
    for (auto& candidate : candidates->second) {
        if (candidate.failed) continue;
        uint32_t assetHandle = a.gchandle_new(original, false);
        uint32_t valueHandle = value ? a.gchandle_new(value, false) : 0;
        uint32_t sourceHandle = source ? a.gchandle_new(source, false) : 0;
        int w = 0, h = 0;
        auto* replacement = content::loadPackTexture(candidate.path, &w, &h);
        uint32_t replacementHandle = replacement ? a.gchandle_new(replacement, false) : 0;
        textures::inheritBatchOrder(replacement, value);
        if (!assetHandle || (value && !valueHandle) || (source && !sourceHandle) || !replacementHandle ||
            !content::replaceTextureAssetValue(original, replacement, source)) {
            if (replacement) content::destroyGameTexture(replacement);
            for (auto handle : {assetHandle, valueHandle, sourceHandle, replacementHandle}) if (handle) a.gchandle_free(handle);
            candidate.failed = true;
            BL_WARN("Texture pack %s: could not apply %s; keeping original/lower priority asset", candidate.uid.c_str(), candidate.name.c_str());
            continue;
        }
        if (dimensions && (ow != w || oh != h) && candidate.alias)
            BL_INFO("Texture pack %s: %s feeds %s as a HUD alias; PNG %dx%d, original %dx%d, drawn scaled to the HUD slot",
                    candidate.uid.c_str(), candidate.name.c_str(), name.c_str(), w, h, ow, oh);
        else if (dimensions && (ow != w || oh != h))
            BL_WARN("Texture pack %s: %s size mismatch: PNG %dx%d, original %dx%d; sprite frames may break", candidate.uid.c_str(), candidate.name.c_str(), w, h, ow, oh);
        else if (!dimensions)
            BL_DEBUG("Texture pack %s: original dimensions unavailable for %s; PNG size was not verified", candidate.uid.c_str(), candidate.name.c_str());
        g_namedSaved.emplace(original, NamedSaved{assetHandle, valueHandle, sourceHandle, replacementHandle, state});
        if (g_itemAssets.count(original)) {
            if (value) g_itemTextures.insert(value);
            g_itemTextures.insert(replacement);
        }
        BL_DEBUG("Texture pack %s: applied %s -> %s", candidate.uid.c_str(), candidate.name.c_str(), name.c_str());
        noteSlotBackSwap(canonical(name), value, replacement);
        for (auto& watched : g_watched) {
            if (canonical(name) != watched.key) continue;
            watched.vanilla = value;
            watched.replacement = replacement;
            if (!watched.loggedApply) {
                watched.loggedApply = true;
                BL_INFO("packdiag: %s asset replaced (vanilla %p -> pack %p)", watched.key, value, replacement);
            }
        }
        g_bypass = bypass;
        return true;
    }
    g_bypass = bypass;
    return false;
}

Il2CppObject* loadUiReplacement(const std::string& key, const Candidate& candidate, int width, int height, int* w, int* h) {
    std::vector<uint8_t> pixels;
    std::string error;
    if (key.find("/minimapframe") != std::string::npos && content::decodePngFile(candidate.path, false, w, h, pixels, &error) &&
        textures::fitMinimapFrame(key, pixels, *w, *h, width, height)) {
        std::vector<uint8_t> flipped;
        flipped.reserve(pixels.size());
        const auto line = static_cast<std::ptrdiff_t>(*w) * 4;
        for (int y = *h - 1; y >= 0; --y) flipped.insert(flipped.end(), pixels.begin() + y * line, pixels.begin() + (y + 1) * line);
        return content::gameTextureFromPixels(flipped.data(), *w, *h, candidate.name);
    }
    return content::loadPackTexture(candidate.path, w, h);
}

void applyUi(Il2CppObject* texture) {
    auto& a = il2cpp::api();
    std::string key;
    {
        std::lock_guard<std::mutex> lock(g_uiMutex);
        auto known = g_uiTextures.find(texture);
        if (known == g_uiTextures.end() || known->second.replacement) return;
        key = known->second.key;
    }
    auto candidates = g_named.find(key);
    if (candidates == g_named.end()) candidates = g_named.find(textures::minimapFrameFallback(key));
    if (candidates == g_named.end()) return;
    int ow = 0, oh = 0;
    if (!content::gameTextureSize(texture, &ow, &oh) || (ow <= 1 && oh <= 1)) return;
    for (auto& candidate : candidates->second) {
        if (candidate.failed) continue;
        int w = 0, h = 0;
        auto* replacement = loadUiReplacement(key, candidate, ow, oh, &w, &h);
        const uint32_t handle = replacement ? a.gchandle_new(replacement, false) : 0;
        if (!handle || !content::swapGameTextures(texture, replacement)) {
            if (replacement) content::destroyGameTexture(replacement);
            if (handle) a.gchandle_free(handle);
            candidate.failed = true;
            BL_WARN("Texture pack %s: could not apply %s to the interface", candidate.uid.c_str(), candidate.name.c_str());
            continue;
        }
        textures::inheritBatchOrder(texture, replacement);
        if (ow != w || oh != h)
            BL_WARN("Texture pack %s: %s size mismatch in the interface: PNG %dx%d, original %dx%d", candidate.uid.c_str(), candidate.name.c_str(), w, h, ow, oh);
        BL_DEBUG("Texture pack %s: applied %s -> interface %s", candidate.uid.c_str(), candidate.name.c_str(), key.c_str());
        std::lock_guard<std::mutex> lock(g_uiMutex);
        g_uiTextures[texture].replacement = handle;
        return;
    }
}

void drainUi() {
    std::vector<Il2CppObject*> pending;
    {
        std::lock_guard<std::mutex> lock(g_uiMutex);
        pending.swap(g_uiPending);
    }
    for (auto* texture : pending) applyUi(texture);
}

std::string uiKey(Il2CppString* name) {
    std::string key;
    for (int i = 0; name && i < name->length; ++i) {
        if (name->chars[i] > 127) return {};
        key += static_cast<char>(name->chars[i]);
    }
    key = canonical(key);
    if (key.starts_with("content/")) key.erase(0, 8);
    return key.starts_with("images/") ? key : std::string();
}

Il2CppObject* loadTextureHook(Il2CppObject* self, Il2CppString* name, const MethodInfo* method) {
    Il2CppObject* texture = g_loadTexture(self, name, method);
    if (!texture || g_bypass || g_assetLoad) return texture;
    const std::string key = uiKey(name);
    if (key.empty()) return texture;
    {
        std::lock_guard<std::mutex> lock(g_uiMutex);
        if (g_uiTextures.count(texture)) return texture;
        g_uiTextures.emplace(texture, UiTexture{key, il2cpp::api().gchandle_new(texture, false), 0});
        g_uiPending.push_back(texture);
    }
    if (onUnityMain() && itemTableReady()) drainUi();
    return texture;
}

bool restoreUi() {
    auto& a = il2cpp::api();
    std::lock_guard<std::mutex> lock(g_uiMutex);
    g_uiPending.clear();
    bool restored = true;
    for (auto& [texture, entry] : g_uiTextures) {
        g_uiPending.push_back(texture);
        if (!entry.replacement) continue;
        auto* replacement = a.gchandle_get_target(entry.replacement);
        if (!content::swapGameTextures(texture, replacement)) {
            BL_ERROR("Texture packs: could not restore interface texture %s", entry.key.c_str());
            restored = false;
            continue;
        }
        content::destroyGameTexture(replacement);
        a.gchandle_free(entry.replacement);
        entry.replacement = 0;
    }
    return restored;
}

void loadHook(Il2CppObject* asset, const MethodInfo* method) {
    if (!g_bypass && !g_named.empty() && onUnityMain() && itemTableReady() && applyNamed(asset)) {
        ++g_hookApplied;
        return;
    }
    const bool outer = g_assetLoad;
    g_assetLoad = true;
    g_load(asset, method);
    g_assetLoad = outer;
}

void sweepNamedAssets();

// Named assets loaded outside the load hook kept vanilla Value forever
// (HUD fills aren't table assets); revisit them, never force-load unused ones.
void sweep() {
    if ((g_tableAssets.empty() && g_named.empty()) || ++g_sweep < 30) return;
    g_sweep = 0;
    auto& a = il2cpp::api();
    for (Il2CppObject* asset : g_tableAssets) {
        Il2CppObject* value = content::textureAssetValue(asset);
        if (!value) continue;
        auto saved = g_namedSaved.find(asset);
        if (saved == g_namedSaved.end() || a.gchandle_get_target(saved->second.replacement) != value) applyNamed(asset);
    }
    if (!g_named.empty()) sweepNamedAssets();
    if (g_packHasInventoryPanels) collectItemTextures();
}

// Failed once != failed forever; retry occasionally (bounded).
void retryFailedCandidates() {
    if (++g_sweepRounds < 20) return;
    g_sweepRounds = 0;
    for (auto& [key, candidates] : g_named)
        for (auto& candidate : candidates) candidate.failed = false;
    for (auto& [id, layout] : g_layoutTextures) layout.failed = false;
}

void sweepNamedAssets() {
    retryFailedCandidates();
    if (!g_packdiagSweepLogged && g_sweepRounds == 5) {
        g_packdiagSweepLogged = true;
        for (auto& watched : g_watched) {
            const char* state = "asset not in TextureAssets/Main.Assets";
            for (Il2CppObject* asset : content::textureAssets()) {
                if (canonical(content::textureAssetName(asset)) != watched.key) continue;
                Il2CppObject* value = content::textureAssetValue(asset);
                state = !value ? "asset present, Value null"
                        : value == watched.replacement ? "asset present, Value is the pack texture"
                        : value == watched.vanilla ? "asset present, Value still vanilla"
                                                       : "asset present, Value is another texture";
                break;
            }
            BL_INFO("packdiag sweep: %s: %s (candidates %zu)", watched.key, state,
                    g_named.count(watched.key) ? g_named[watched.key].size() : 0);
        }
    }
    auto& a = il2cpp::api();
    for (Il2CppObject* asset : content::textureAssets()) {
        auto saved = g_namedSaved.find(asset);
        if (saved != g_namedSaved.end()) {
            if (a.gchandle_get_target(saved->second.replacement) != content::textureAssetValue(asset)) applyNamed(asset);
            continue;
        }
        if (g_namedChecked.count(asset) || !content::textureAssetValue(asset)) continue;
        if (g_named.count(canonical(content::textureAssetName(asset)))) applyNamed(asset);
        else g_namedChecked.insert(asset);
    }
}

bool staticFlag(FieldInfo*& field, const char* name) {
    if (!field) {
        Il2CppClass* main = il2cpp::findClass({"Terraria", "Main", {}});
        field = main ? il2cpp::findField(main, name) : nullptr;
        if (!field) return false;
    }
    bool value = false;
    il2cpp::api().field_static_get_value(field, &value);
    return value;
}

void drainQueue() {
    const auto start = std::chrono::steady_clock::now();
    const auto budget = staticFlag(g_showSplash, "showSplash") ? kSplashBudget : kFrameBudget;
    while (g_queueAt < g_queue.size()) {
        Il2CppObject* asset = g_queue[g_queueAt++];
        if (content::textureAssetValue(asset)) applyNamed(asset);
        if (std::chrono::steady_clock::now() - start >= budget) return;
    }
    const auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - g_queueStart).count();
    BL_INFO("Texture packs: %zu replaced (%zu while the game loaded them, %zu after, in %lld ms)", g_namedSaved.size(), g_hookApplied,
            g_queue.size(), static_cast<long long>(ms));
    g_queue.clear();
    g_queue.shrink_to_fit();
    g_queueAt = 0;
}

bool restore() {
    auto& a = il2cpp::api();
    for (auto& watched : g_watched) { watched.vanilla = nullptr; watched.replacement = nullptr; watched.loggedApply = false; }
    g_packdiagSweepLogged = false;
    g_packdiagDrawLogs = 0;
    g_packdiagLayoutLogs = 0;
    g_packdiagItemLogs = 0;
    g_packdiagItemOverflowLogged = false;
    g_deferredDraws.clear();
    g_layoutUnknownLogged.clear();
    for (auto& [id, layout] : g_layoutTextures) {
        if (layout.texture && layout.handle) content::destroyGameTexture(layout.texture);
        if (layout.handle) a.gchandle_free(layout.handle);
    }
    g_layoutTextures.clear();
    g_slotBackSwaps.clear();
    g_packSlotTextures.clear();
    g_packdiagSlotLogs = 0;
    g_packdiagFirstSlotSwapLogged = false;
    g_packdiagSeenTextures.clear();
    g_packdiagSeenSlot = g_packdiagSeenItem = g_packdiagSeenNeither = 0;
    g_itemAssets.clear();
    g_itemTextures.clear();
    g_packHasInventoryPanels = false;
    g_playerInventory = false;
    g_packdiagFillLogs = 0;
    for (auto it = g_namedSaved.begin(); it != g_namedSaved.end();) {
        auto& saved = it->second;
        if (!content::replaceTextureAssetValue(a.gchandle_get_target(saved.asset), saved.value ? a.gchandle_get_target(saved.value) : nullptr,
            saved.source ? a.gchandle_get_target(saved.source) : nullptr, saved.state)) {
            BL_ERROR("Texture packs: could not restore named asset");
            ++it;
            continue;
        }
        content::destroyGameTexture(a.gchandle_get_target(saved.replacement));
        for (auto handle : {saved.asset, saved.value, saved.source, saved.replacement}) if (handle) a.gchandle_free(handle);
        it = g_namedSaved.erase(it);
    }
    return g_namedSaved.empty();
}

std::vector<Pack> packsOf(const std::string& root, const std::vector<ModSpec>& enabled) {
    std::vector<Pack> packs;
    for (const auto& spec : enabled) {
        if (entryHasKind(spec.entry, "texture")) packs.push_back({spec.id, root + "/" + spec.id + "/Images"});
    }
    return packs;
}

// HUD styles have separate files; alias another style's only when the pack
// lacks that style's own, keeping pack priority. Panels/_B/_Honey: no alias.
const Candidate* candidateOfPack(const std::vector<Candidate> original[3], const char* const group[3],
                                 const char* styleKey, const std::string& uid) {
    for (int i = 0; i < 3; ++i) {
        if (std::string(group[i]) != styleKey) continue;
        for (const auto& candidate : original[i])
            if (candidate.uid == uid) return &candidate;
    }
    return nullptr;
}

const Candidate* aliasOfPack(const std::vector<Candidate> original[3], const char* const group[3],
                             const char* styleKey, const std::string& uid) {
    for (int i = 0; i < 3; ++i) {
        if (std::string(group[i]) == styleKey) continue;
        for (const auto& candidate : original[i])
            if (candidate.uid == uid) return &candidate;
    }
    return nullptr;
}

void addHudAliases(const std::vector<Pack>& packs) {
    static constexpr const char* groups[][3] = {
        {"images/heart", "images/ui/playerresourcesets/fancyclassic/heart_fill",
         "images/ui/playerresourcesets/horizontalbars/hp_fill"},
        {"images/mana", "images/ui/playerresourcesets/fancyclassic/star_fill",
         "images/ui/playerresourcesets/horizontalbars/mp_fill"},
    };
    for (const auto& group : groups) {
        // Snapshot first: rebuilding one key must not feed the next key's merge.
        std::vector<Candidate> original[3];
        for (int i = 0; i < 3; ++i) {
            auto it = g_named.find(group[i]);
            if (it != g_named.end()) original[i] = it->second;
        }
        for (const char* styleKey : group) {
            std::vector<Candidate> merged;
            for (const auto& pack : packs) {
                const Candidate* exact = candidateOfPack(original, group, styleKey, pack.uid);
                const Candidate* pick = exact ? exact : aliasOfPack(original, group, styleKey, pack.uid);
                if (!pick) continue;
                merged.push_back(*pick);
                merged.back().alias = exact == nullptr;
                merged.back().failed = false;
            }
            if (!merged.empty()) g_named[styleKey] = std::move(merged);
        }
    }
}

// A pack that brings only some slot-back variants (often just
// Inventory_Back) left every other slot kind vanilla -- including the
// highlighted BackH/Highlight variants and LastSelected/Pulse/
// HighlightSlot/Research, which no key list covered. Each missing variant
// falls back to the same pack's plain counterpart (Back2H -> Back2, then
// the generic Inventory_Back, then its first variant), pack by pack in
// priority order, exact file always winning its own key.
void addSlotBackAliases(const std::vector<Pack>& packs) {
    const auto keys = slotBackKeys();
    std::map<std::string, std::vector<Candidate>> original;
    for (const auto& key : keys) {
        auto it = g_named.find(key);
        if (it != g_named.end()) original[key] = it->second;
    }
    if (original.empty()) return;
    for (const auto& key : keys) {
        std::vector<Candidate> merged;
        for (const auto& pack : packs) {
            const auto candidateFrom = [&](const std::string& from) -> const Candidate* {
                const auto it = original.find(from);
                if (it == original.end()) return nullptr;
                for (const auto& candidate : it->second)
                    if (candidate.uid == pack.uid) return &candidate;
                return nullptr;
            };
            const Candidate* pick = candidateFrom(key);
            const bool exact = pick != nullptr;
            if (!pick)
                for (const auto& fallback : slotBackFallbackKeys(key))
                    if ((pick = candidateFrom(fallback))) break;
            if (!pick)
                for (const auto& [other, candidates] : original) {
                    (void)other;
                    for (const auto& candidate : candidates)
                        if (candidate.uid == pack.uid) { pick = &candidate; break; }
                    if (pick) break;
                }
            if (!pick) continue;
            merged.push_back(*pick);
            merged.back().alias = !exact;
            merged.back().failed = false;
        }
        if (!merged.empty()) g_named[key] = std::move(merged);
    }
}

void index(const std::vector<Pack>& packs) {
    g_named.clear();
    for (const auto& pack : packs) {
        size_t count = 0;
        for (const auto& file : pngs(pack.images)) {
            g_named[canonical(pathName(file))].push_back({pack.uid, pack.images + "/" + file, file});
            ++count;
        }
        BL_INFO("Texture pack %s: %zu texture(s)", pack.uid.c_str(), count);
    }
    addHudAliases(packs);
    addSlotBackAliases(packs);
    // The item draw-order fix only matters when slot backs are pack
    // textures: with vanilla backs sharing the GUI atlas page, panel and
    // item order already survives the batch grouping.
    g_packHasInventoryPanels = false;
    for (const auto& [key, candidates] : g_named) {
        if (key.find("inventory") != std::string::npos) g_packHasInventoryPanels = true;
    }
    if (g_packHasInventoryPanels)
        BL_INFO("packdiag inventory: pack brings inventory panels; item draws will defer while the inventory is open");
}

// The mobile GUI writes a path into each panel layout's TextureId (GUIMap
// writes "Images/UI/Minimap/<Style>/MinimapFrame" for the frame) and
// Texture_Layout.get_Texture serves it from its own dictionary cache, never
// reading Main.Assets. Hook get_Texture generally: the original runs first
// (its caches stay consistent for when the pack goes away), then any
// TextureId whose canonical name the pack brings returns the pack texture
// for that id. That covers the minimap frame, the equipment/coin/ammo slot
// backs, boss-bar panels and any other layout panel the pack names the
// same way; ids the pack does not bring keep the original texture.
using GetTextureFn = void* (*)(void*, const MethodInfo*);
GetTextureFn g_getTexture = nullptr;
bool g_getTextureHooked = false;
int32_t g_textureIdAt = -1;

std::string layoutTextureId(void* layout) {
    if (!layout || g_textureIdAt < 0) return {};
    auto* id = *reinterpret_cast<Il2CppString**>(static_cast<char*>(layout) + g_textureIdAt);
    std::string result;
    if (id) for (int i = 0; i < id->length; ++i) {
        if (id->chars[i] > 127) return {};
        result += static_cast<char>(id->chars[i]);
    }
    return result;
}

// Bounded packdiag for ids the pack does not bring, filtered to the panels
// under investigation: if the mobile id form differs from the pack path,
// this log shows the real form instead of guessing aliases.
void logUnknownLayoutId(const std::string& id) {
    // All ids, bounded: the accessory screen's real ids are exactly what
    // the next phone log must show if a panel still stays vanilla.
    if (g_layoutUnknownLogged.size() >= 64 || !g_layoutUnknownLogged.insert(id).second) return;
    BL_INFO("packdiag layout: TextureId %s not in pack; keeping original", id.c_str());
}

void* getTextureHook(void* self, const MethodInfo* method) {
    void* texture = g_getTexture(self, method);
    if (g_named.empty()) return texture;
    const std::string id = canonical(layoutTextureId(self));
    if (id.empty()) return texture;
    auto cached = g_layoutTextures.find(id);
    if (cached != g_layoutTextures.end()) {
        if (cached->second.texture) {
            noteSlotBackSwap(id, texture, cached->second.texture);
            return cached->second.texture;
        }
        return texture;
    }
    if (!g_named.count(id)) {
        logUnknownLayoutId(id);
        return texture;
    }
    // First ask for a pack id: queue the decode for the tick (update, not
    // inside the draw) and keep the original for this frame.
    g_layoutTextures.emplace(id, LayoutTexture{});
    return texture;
}

// Decode one queued layout texture from its pack candidates, in pack
// priority order. A candidate that fails here is not marked failed for the
// asset path: the same file may still apply as an asset, or vice versa.
void loadLayoutTexture(const std::string& id, LayoutTexture& layout) {
    auto candidates = g_named.find(id);
    if (candidates == g_named.end()) {
        layout.failed = true;
        return;
    }
    for (auto& candidate : candidates->second) {
        if (candidate.failed || candidate.path == layout.path) continue;
        // Aliased slot-back variants share one file: reuse its decode
        // instead of loading the same PNG once per variant. The shared
        // entry owns no handle, so restore destroys it only once.
        for (const auto& [otherId, other] : g_layoutTextures) {
            if (otherId != id && other.texture && other.path == candidate.path) {
                layout.texture = other.texture;
                layout.path = candidate.path;
                if (isSlotBackKey(id)) g_packSlotTextures.insert(layout.texture);
                if (g_packdiagLayoutLogs < 80) {
                    ++g_packdiagLayoutLogs;
                    BL_INFO("packdiag layout: %s -> pack texture %p (shared decode of %s)", id.c_str(),
                            layout.texture, candidate.name.c_str());
                }
                return;
            }
        }
        int w = 0, h = 0;
        Il2CppObject* texture = content::loadPackTexture(candidate.path, &w, &h);
        uint32_t handle = texture ? il2cpp::api().gchandle_new(texture, false) : 0;
        if (!handle) {
            if (texture) content::destroyGameTexture(texture);
            if (!layout.warned) {
                layout.warned = true;
                BL_WARN("Texture pack %s: could not load layout texture %s; keeping the original panel",
                        candidate.uid.c_str(), candidate.name.c_str());
            }
            continue;
        }
        layout.texture = texture;
        layout.handle = handle;
        layout.path = candidate.path;
        if (isSlotBackKey(id)) g_packSlotTextures.insert(texture);
        if (g_packdiagLayoutLogs < 80) {
            ++g_packdiagLayoutLogs;
            BL_INFO("packdiag layout: %s -> pack texture %p (%dx%d, %s)", id.c_str(), texture, w, h,
                    candidate.name.c_str());
        }
        return;
    }
    layout.failed = true;
}

void loadPendingLayoutTextures() {
    for (auto& [id, layout] : g_layoutTextures) {
        if (!layout.texture && !layout.failed) loadLayoutTexture(id, layout);
    }
    // Slot-back vanilla pointers from assets the sweep has not applied yet
    // (or whose GUI cached the vanilla before the swap): pair each loaded
    // vanilla Value with the preloaded layout replacement for its key.
    static int throttle = 0;
    if (++throttle < 30) return;
    throttle = 0;
    auto& a = il2cpp::api();
    for (auto* asset : content::textureAssets()) {
        const std::string key = canonical(content::textureAssetName(asset));
        if (!isSlotBackKey(key)) continue;
        auto layout = g_layoutTextures.find(key);
        if (layout == g_layoutTextures.end() || !layout->second.texture) continue;
        auto saved = g_namedSaved.find(asset);
        if (saved != g_namedSaved.end()) {
            if (saved->second.value)
                noteSlotBackSwap(key, a.gchandle_get_target(saved->second.value), layout->second.texture);
            // Applied before the vanilla Value loaded: the current Value is
            // the pack replacement, so registering it would map pack ->
            // layout. The vanilla pointer is learned from the layout hook's
            // original, or when the game overwrites the asset and the saved
            // path in applyNamed re-notes it.
        } else if (Il2CppObject* value = content::textureAssetValue(asset)) {
            noteSlotBackSwap(key, value, layout->second.texture);
        }
    }
}

bool installLayoutHook() {
    if (g_getTextureHooked) return true;
    Il2CppClass* layout = il2cpp::findClass({"", "Texture_Layout", {}});
    const MethodInfo* get = layout ? il2cpp::api().class_get_method_from_name(layout, "get_Texture", 0) : nullptr;
    g_textureIdAt = layout ? il2cpp::fieldOffset(layout, "TextureId") : -1;
    g_getTextureHooked = get && g_textureIdAt >= 0 && hook::install(get, getTextureHook, &g_getTexture);
    return g_getTextureHooked;
}

using DrawFloatFn = void (*)(void*, void*, Vec2, NullableRect, uint32_t, float, Vec2, float, int32_t, float, const MethodInfo*);
using DrawRefFn = void (*)(void*, void*, Vec2*, uint32_t*, float, Vec2, float, const MethodInfo*);
using DrawVectorFn = void (*)(void*, void*, Vec2, NullableRect, uint32_t, float, Vec2, Vec2, int32_t, float, const MethodInfo*);
using DrawDestFn = void (*)(void*, void*, Rect, NullableRect, uint32_t, float, Vec2, int32_t, float, const MethodInfo*);
using DrawDestSimpleFn = void (*)(void*, void*, Rect, NullableRect, uint32_t, const MethodInfo*);
using DrawPosColorFn = void (*)(void*, void*, Vec2, uint32_t, const MethodInfo*);
using DrawPosSrcColorFn = void (*)(void*, void*, Vec2, NullableRect, uint32_t, const MethodInfo*);
using DrawDestColorFn = void (*)(void*, void*, Rect, uint32_t, const MethodInfo*);
// The ref-srcRect family: ItemSlot.Draw may draw slot backs and items
// through these, where neither the slot swap nor the defer was consulted.
using DrawRefSrcFn = void (*)(void*, void*, Vec2*, Rect*, uint32_t*, float, Vec2, float, int32_t, const MethodInfo*);
using DrawRefSrcVectorFn = void (*)(void*, void*, Vec2*, Rect*, uint32_t*, float, Vec2, Vec2, int32_t, const MethodInfo*);
using DrawRefSrcSimpleFn = void (*)(void*, void*, Vec2*, Rect*, uint32_t*, float, Vec2, float, const MethodInfo*);
using DrawRefSrcColorFn = void (*)(void*, void*, Vec2*, Rect*, uint32_t*, const MethodInfo*);
using DrawFastFn = void (*)(void*, void*, Vec2*, Rect*, uint32_t*, int32_t, const MethodInfo*);
// The remaining dump-proven overloads: position by value + ref srcRect, the
// VertexColors family and the mega Nullable pair. Hooking every Draw /
// Draw_Fast overload means a slot back or item can no longer slip past the
// swap/defer through an unhooked signature, and the invdraw log names the
// overload the accessory screen actually uses.
using DrawPosRefSrcFn = void (*)(void*, void*, Vec2, Rect*, uint32_t, float, Vec2, float, int32_t, float, const MethodInfo*);
using DrawPosRefSrcVectorFn = void (*)(void*, void*, Vec2, Rect*, uint32_t, float, Vec2, Vec2, int32_t, float, const MethodInfo*);
using DrawVertexFloatFn = void (*)(void*, void*, Vec2, NullableRect, VertexColors*, float, Vec2, float, int32_t, float, const MethodInfo*);
using DrawVertexVectorFn = void (*)(void*, void*, Vec2, NullableRect, VertexColors*, float, Vec2, Vec2, int32_t, float, const MethodInfo*);
using DrawVertexRefSrcFloatFn = void (*)(void*, void*, Vec2, Rect*, VertexColors*, float, Vec2, float, int32_t, float, const MethodInfo*);
using DrawVertexRefSrcVectorFn = void (*)(void*, void*, Vec2, Rect*, VertexColors*, float, Vec2, Vec2, int32_t, float, const MethodInfo*);
using DrawVertexDestFn = void (*)(void*, void*, Rect, NullableRect, VertexColors*, float, Vec2, int32_t, float, const MethodInfo*);
using DrawVertexSimpleFn = void (*)(void*, void*, Vec2, NullableRect, VertexColors*, const MethodInfo*);
using DrawVertexRefFn = void (*)(void*, void*, Vec2*, Rect*, VertexColors*, const MethodInfo*);
using DrawVertexFastFn = void (*)(void*, void*, Vec2*, Rect*, VertexColors*, int32_t, const MethodInfo*);
using DrawMegaFn = void (*)(void*, void*, NullableVec2, NullableRect, NullableRect, NullableVec2, float, NullableVec2,
                            NullableColor, int32_t, float, const MethodInfo*);
using DrawMegaVertexFn = void (*)(void*, void*, NullableVec2, NullableRect, NullableRect, NullableVec2, float,
                                  NullableVec2, VertexColors*, int32_t, float, const MethodInfo*);
DrawFloatFn g_drawFloat = nullptr;
DrawRefFn g_drawRef = nullptr;
DrawVectorFn g_drawVector = nullptr;
DrawDestFn g_drawDest = nullptr;
DrawDestSimpleFn g_drawDestSimple = nullptr;
DrawPosColorFn g_drawPosColor = nullptr;
DrawPosSrcColorFn g_drawPosSrcColor = nullptr;
DrawDestColorFn g_drawDestColor = nullptr;
DrawRefSrcFn g_drawRefSrc = nullptr;
DrawRefSrcVectorFn g_drawRefSrcVector = nullptr;
DrawRefSrcSimpleFn g_drawRefSrcSimple = nullptr;
DrawRefSrcColorFn g_drawRefSrcColor = nullptr;
DrawFastFn g_drawFast = nullptr;
DrawPosRefSrcFn g_drawPosRefSrc = nullptr;
DrawPosRefSrcVectorFn g_drawPosRefSrcVector = nullptr;
DrawVertexFloatFn g_drawVertexFloat = nullptr;
DrawVertexVectorFn g_drawVertexVector = nullptr;
DrawVertexRefSrcFloatFn g_drawVertexRefSrcFloat = nullptr;
DrawVertexRefSrcVectorFn g_drawVertexRefSrcVector = nullptr;
DrawVertexDestFn g_drawVertexDest = nullptr;
DrawVertexSimpleFn g_drawVertexSimple = nullptr;
DrawVertexRefFn g_drawVertexRef = nullptr;
DrawVertexFastFn g_drawVertexFast = nullptr;
DrawMegaFn g_drawMega = nullptr;
DrawMegaVertexFn g_drawMegaVertex = nullptr;
bool g_drawHooked = false;
// The mobile SpriteBatch groups draws by texture and flushes group by group
// in first-use order, not call order. Vanilla panel and content share one
// atlas page, so their panel -> content order survives; pack textures are
// separate textures, so a panel first used after the content (Heart_Middle
// on the second heart, an equipment slot back after the first item) flushes
// over every content draw queued before it: middle hearts look empty and
// inventory items sit under a purple veil. Deferring the content draws
// (HUD fills, and item icons while the inventory is open) to just before
// SpriteBatch.End makes their groups the last ones created in the batch,
// so they land over all panels.
thread_local bool t_replaying = false;
using EndFn = void (*)(void*, const MethodInfo*);
EndFn g_batchEnd = nullptr;
bool g_batchEndHooked = false;

// Bounded proof of what the open inventory actually draws at slot size:
// each distinct texture once per open, classified BEFORE any cap. The old
// single cap of 32 filled with item icons (a full inventory has dozens),
// so a slot back drawn later never reached the log and "32 distinct"
// proved nothing; kinds without a source rect (ref, pos-color) were also
// invisible, and a scaled dest rect over 96px was dropped. Items now cap
// at 8, known slot backs and unknown textures at 80 each, and the source
// rect is logged: its offset names the atlas variant. An accessory back
// that stays vanilla must appear here as "neither" (a pointer never
// mapped) or not appear at all (another draw path).
void noteInventoryDraw(void* texture, const char* kind, Rect src) {
    if (!texture || !g_playerInventory || !g_packHasInventoryPanels) return;
    const bool slot = g_slotBackSwaps.count(texture) != 0;
    const bool item = !slot && g_itemTextures.count(texture) != 0;
    const bool sized = src.w >= 16 && src.w <= 128 && src.h >= 16 && src.h <= 128;
    if (!slot && !sized && src.w != 0) return;
    int& seen = slot ? g_packdiagSeenSlot : item ? g_packdiagSeenItem : g_packdiagSeenNeither;
    if (seen >= (item ? 8 : 80) || !g_packdiagSeenTextures.insert(texture).second) return;
    ++seen;
    BL_INFO("packdiag invdraw: kind %s texture %p src %d,%d %dx%d class %s", kind, texture, src.x, src.y,
            src.w, src.h, slot ? "slotBack" : item ? "item" : "neither");
}

Rect srcRect(NullableRect src) { return src.has ? Rect{src.x, src.y, src.w, src.h} : Rect{0, 0, 0, 0}; }
Rect srcRect(Rect* src) { return src ? *src : Rect{0, 0, 0, 0}; }

void* swapCachedFill(void* texture, const char* kind = "?", Rect src = {0, 0, 0, 0}) {
    noteInventoryDraw(texture, kind, src);
    if (texture) {
        auto slot = g_slotBackSwaps.find(texture);
        if (slot != g_slotBackSwaps.end()) {
            if (!g_packdiagFirstSlotSwapLogged) {
                g_packdiagFirstSlotSwapLogged = true;
                BL_INFO("packdiag slot: first draw swap kind %s vanilla %p -> pack %p", kind, texture, slot->second);
            }
            return slot->second;
        }
    }
    for (auto& watched : g_watched) {
        if (texture && texture == watched.vanilla && watched.replacement) {
            if (g_packdiagDrawLogs < 12) {
                ++g_packdiagDrawLogs;
                BL_INFO("packdiag hud: cached vanilla %s swapped at draw", watched.key);
            }
            return watched.replacement;
        }
    }
    return texture;
}

bool isHudFill(void* texture) {
    if (!texture) return false;
    for (const auto& watched : g_watched) {
        if (watched.replacement && (texture == watched.replacement || texture == watched.vanilla)) return true;
    }
    return false;
}

// Strict scope: pack inventory panels, inventory open, nothing else. The
// flag is refreshed in the tick (update), so the draw path only reads it.
bool isDeferredItem(void* texture) {
    return texture && g_playerInventory && g_packHasInventoryPanels && g_itemTextures.count(texture);
}

bool shouldDefer(void* texture) {
    return !t_replaying && g_batchEndHooked && (isHudFill(texture) || isDeferredItem(texture));
}

const char* drawKindName(DrawKind kind) {
    switch (kind) {
        case DrawKind::Float: return "float";
        case DrawKind::Ref: return "ref";
        case DrawKind::Vector: return "vector";
        case DrawKind::Dest: return "dest";
        case DrawKind::DestSimple: return "dest-simple";
        case DrawKind::PosColor: return "pos-color";
        case DrawKind::PosSrcColor: return "pos-src-color";
        case DrawKind::DestColor: return "dest-color";
        case DrawKind::RefSrc: return "ref-src";
        case DrawKind::RefSrcVector: return "ref-src-vector";
        case DrawKind::RefSrcSimple: return "ref-src-simple";
        case DrawKind::RefSrcColor: return "ref-src-color";
        case DrawKind::Fast: return "fast";
        case DrawKind::PosRefSrc: return "pos-ref-src";
        case DrawKind::PosRefSrcVector: return "pos-ref-src-vector";
        case DrawKind::VertexFloat: return "vertex-float";
        case DrawKind::VertexVector: return "vertex-vector";
        case DrawKind::VertexRefSrcFloat: return "vertex-ref-src-float";
        case DrawKind::VertexRefSrcVector: return "vertex-ref-src-vector";
        case DrawKind::VertexDest: return "vertex-dest";
        case DrawKind::VertexSimple: return "vertex-simple";
        case DrawKind::VertexRef: return "vertex-ref";
        case DrawKind::VertexFast: return "vertex-fast";
        case DrawKind::Mega: return "mega";
        case DrawKind::MegaVertex: return "mega-vertex";
    }
    return "?";
}

// Returns false when the queue is full; the caller then draws immediately
// (the old veiled order for that one draw) instead of dropping it.
bool deferDraw(const DeferredDraw& draw) {
    if (g_deferredDraws.size() >= 1024) {
        if (!g_packdiagItemOverflowLogged) {
            g_packdiagItemOverflowLogged = true;
            BL_WARN("packdiag inventory: deferred draw queue full; drawing the rest immediately");
        }
        return false;
    }
    g_deferredDraws.push_back(draw);
    if (isHudFill(draw.texture)) {
        if (g_packdiagFillLogs < 12) {
            ++g_packdiagFillLogs;
            BL_INFO("packdiag hud: fill deferred texture %p pos %.0f,%.0f src %d %d,%d %dx%d color %08x scale %.2f",
                    draw.texture, draw.pos.x, draw.pos.y, draw.src.has, draw.src.x, draw.src.y, draw.src.w,
                    draw.src.h, draw.color, draw.scale);
        }
    } else if (g_packdiagItemLogs < 12) {
        ++g_packdiagItemLogs;
        BL_INFO("packdiag inventory: item deferred kind %s texture %p pos %.0f,%.0f dest %d,%d %dx%d color %08x",
                drawKindName(draw.kind), draw.texture, draw.pos.x, draw.pos.y, draw.dest.x, draw.dest.y,
                draw.dest.w, draw.dest.h, draw.color);
    }
    return true;
}

void drawFloatHook(void* self, void* texture, Vec2 pos, NullableRect src, uint32_t color, float rot, Vec2 origin,
                   float scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "float", srcRect(src));
    if (shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, src, color, rot, origin, scale, {}, effects, depth, method, DrawKind::Float}))
        return;
    g_drawFloat(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawRefHook(void* self, void* texture, Vec2* pos, uint32_t* color, float rot, Vec2 origin, float scale,
                 const MethodInfo* method) {
    texture = swapCachedFill(texture, "ref");
    if (pos && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {0, 0, 0, 0, 0}, *color, rot, origin, scale, {}, 0, 0, method, DrawKind::Ref}))
        return;
    g_drawRef(self, texture, pos, color, rot, origin, scale, method);
}

void drawVectorHook(void* self, void* texture, Vec2 pos, NullableRect src, uint32_t color, float rot, Vec2 origin,
                    Vec2 scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vector", srcRect(src));
    if (shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, src, color, rot, origin, 0, scale, effects, depth, method, DrawKind::Vector}))
        return;
    g_drawVector(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawDestHook(void* self, void* texture, Rect dest, NullableRect src, uint32_t color, float rot, Vec2 origin,
                  int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "dest", src.has ? srcRect(src) : dest);
    if (shouldDefer(texture) &&
        deferDraw({self, texture, {}, dest, src, color, rot, origin, 0, {}, effects, depth, method, DrawKind::Dest}))
        return;
    g_drawDest(self, texture, dest, src, color, rot, origin, effects, depth, method);
}

void drawDestSimpleHook(void* self, void* texture, Rect dest, NullableRect src, uint32_t color,
                        const MethodInfo* method) {
    texture = swapCachedFill(texture, "dest-simple", src.has ? srcRect(src) : dest);
    if (shouldDefer(texture) &&
        deferDraw({self, texture, {}, dest, src, color, 0, {}, 0, {}, 0, 0, method, DrawKind::DestSimple}))
        return;
    g_drawDestSimple(self, texture, dest, src, color, method);
}

// The simple overloads: a selected-slot item drawn through one of these
// was never deferred, so the pack highlight flushed over it (the veiled
// sword in the phone print) while float-drawn items were fine.
void drawPosColorHook(void* self, void* texture, Vec2 pos, uint32_t color, const MethodInfo* method) {
    texture = swapCachedFill(texture, "pos-color");
    if (shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, {0, 0, 0, 0, 0}, color, 0, {}, 1, {}, 0, 0, method, DrawKind::PosColor}))
        return;
    g_drawPosColor(self, texture, pos, color, method);
}

void drawPosSrcColorHook(void* self, void* texture, Vec2 pos, NullableRect src, uint32_t color,
                         const MethodInfo* method) {
    texture = swapCachedFill(texture, "pos-src-color", srcRect(src));
    if (shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, src, color, 0, {}, 1, {}, 0, 0, method, DrawKind::PosSrcColor}))
        return;
    g_drawPosSrcColor(self, texture, pos, src, color, method);
}

void drawDestColorHook(void* self, void* texture, Rect dest, uint32_t color, const MethodInfo* method) {
    texture = swapCachedFill(texture, "dest-color", dest);
    if (shouldDefer(texture) &&
        deferDraw({self, texture, {}, dest, {0, 0, 0, 0, 0}, color, 0, {}, 1, {}, 0, 0, method, DrawKind::DestColor}))
        return;
    g_drawDestColor(self, texture, dest, color, method);
}


void drawRefSrcHook(void* self, void* texture, Vec2* pos, Rect* src, uint32_t* color, float rot, Vec2 origin,
                    float scale, int32_t effects, const MethodInfo* method) {
    texture = swapCachedFill(texture, "ref-src", srcRect(src));
    if (pos && src && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, *color, rot, origin, scale, {},
                   effects, 0, method, DrawKind::RefSrc}))
        return;
    g_drawRefSrc(self, texture, pos, src, color, rot, origin, scale, effects, method);
}

void drawRefSrcVectorHook(void* self, void* texture, Vec2* pos, Rect* src, uint32_t* color, float rot, Vec2 origin,
                          Vec2 scale, int32_t effects, const MethodInfo* method) {
    texture = swapCachedFill(texture, "ref-src-vector", srcRect(src));
    if (pos && src && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, *color, rot, origin, 0, scale,
                   effects, 0, method, DrawKind::RefSrcVector}))
        return;
    g_drawRefSrcVector(self, texture, pos, src, color, rot, origin, scale, effects, method);
}

void drawRefSrcSimpleHook(void* self, void* texture, Vec2* pos, Rect* src, uint32_t* color, float rot, Vec2 origin,
                          float scale, const MethodInfo* method) {
    texture = swapCachedFill(texture, "ref-src-simple", srcRect(src));
    if (pos && src && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, *color, rot, origin, scale, {},
                   0, 0, method, DrawKind::RefSrcSimple}))
        return;
    g_drawRefSrcSimple(self, texture, pos, src, color, rot, origin, scale, method);
}

void drawRefSrcColorHook(void* self, void* texture, Vec2* pos, Rect* src, uint32_t* color,
                         const MethodInfo* method) {
    texture = swapCachedFill(texture, "ref-src-color", srcRect(src));
    if (pos && src && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, *color, 0, {}, 1, {}, 0, 0,
                   method, DrawKind::RefSrcColor}))
        return;
    g_drawRefSrcColor(self, texture, pos, src, color, method);
}

void drawFastHook(void* self, void* texture, Vec2* pos, Rect* src, uint32_t* color, int32_t effects,
                  const MethodInfo* method) {
    texture = swapCachedFill(texture, "fast", srcRect(src));
    if (pos && src && color && shouldDefer(texture) &&
        deferDraw({self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, *color, 0, {}, 1, {}, effects, 0,
                   method, DrawKind::Fast}))
        return;
    g_drawFast(self, texture, pos, src, color, effects, method);
}

void drawPosRefSrcHook(void* self, void* texture, Vec2 pos, Rect* src, uint32_t color, float rot, Vec2 origin,
                       float scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "pos-ref-src", srcRect(src));
    if (src && shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, {1, src->x, src->y, src->w, src->h}, color, rot, origin, scale, {},
                   effects, depth, method, DrawKind::PosRefSrc}))
        return;
    g_drawPosRefSrc(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawPosRefSrcVectorHook(void* self, void* texture, Vec2 pos, Rect* src, uint32_t color, float rot, Vec2 origin,
                             Vec2 scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "pos-ref-src-vector", srcRect(src));
    if (src && shouldDefer(texture) &&
        deferDraw({self, texture, pos, {}, {1, src->x, src->y, src->w, src->h}, color, rot, origin, 0, scale,
                   effects, depth, method, DrawKind::PosRefSrcVector}))
        return;
    g_drawPosRefSrcVector(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawVertexFloatHook(void* self, void* texture, Vec2 pos, NullableRect src, VertexColors* color, float rot,
                         Vec2 origin, float scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-float", srcRect(src));
    if (color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, pos, {}, src, color->topLeft, rot, origin, scale, {}, effects, depth,
                          method, DrawKind::VertexFloat};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexFloat(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawVertexVectorHook(void* self, void* texture, Vec2 pos, NullableRect src, VertexColors* color, float rot,
                          Vec2 origin, Vec2 scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-vector", srcRect(src));
    if (color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, pos, {}, src, color->topLeft, rot, origin, 0, scale, effects, depth,
                          method, DrawKind::VertexVector};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexVector(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawVertexRefSrcFloatHook(void* self, void* texture, Vec2 pos, Rect* src, VertexColors* color, float rot,
                               Vec2 origin, float scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-ref-src-float", srcRect(src));
    if (src && color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, pos, {}, {1, src->x, src->y, src->w, src->h}, color->topLeft, rot,
                          origin, scale, {}, effects, depth, method, DrawKind::VertexRefSrcFloat};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexRefSrcFloat(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawVertexRefSrcVectorHook(void* self, void* texture, Vec2 pos, Rect* src, VertexColors* color, float rot,
                                Vec2 origin, Vec2 scale, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-ref-src-vector", srcRect(src));
    if (src && color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, pos, {}, {1, src->x, src->y, src->w, src->h}, color->topLeft, rot,
                          origin, 0, scale, effects, depth, method, DrawKind::VertexRefSrcVector};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexRefSrcVector(self, texture, pos, src, color, rot, origin, scale, effects, depth, method);
}

void drawVertexDestHook(void* self, void* texture, Rect dest, NullableRect src, VertexColors* color, float rot,
                        Vec2 origin, int32_t effects, float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-dest", src.has ? srcRect(src) : dest);
    if (color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, {}, dest, src, color->topLeft, rot, origin, 0, {}, effects, depth,
                          method, DrawKind::VertexDest};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexDest(self, texture, dest, src, color, rot, origin, effects, depth, method);
}

void drawVertexSimpleHook(void* self, void* texture, Vec2 pos, NullableRect src, VertexColors* color,
                          const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-simple", srcRect(src));
    if (color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, pos, {}, src, color->topLeft, 0, {}, 1, {}, 0, 0, method,
                          DrawKind::VertexSimple};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexSimple(self, texture, pos, src, color, method);
}

void drawVertexRefHook(void* self, void* texture, Vec2* pos, Rect* src, VertexColors* color,
                       const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-ref", srcRect(src));
    if (pos && src && color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, color->topLeft, 0, {},
                          1, {}, 0, 0, method, DrawKind::VertexRef};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexRef(self, texture, pos, src, color, method);
}

void drawVertexFastHook(void* self, void* texture, Vec2* pos, Rect* src, VertexColors* color, int32_t effects,
                        const MethodInfo* method) {
    texture = swapCachedFill(texture, "vertex-fast", srcRect(src));
    if (pos && src && color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, *pos, {}, {1, src->x, src->y, src->w, src->h}, color->topLeft, 0, {},
                          1, {}, effects, 0, method, DrawKind::VertexFast};
        draw.vertex = *color;
        if (deferDraw(draw)) return;
    }
    g_drawVertexFast(self, texture, pos, src, color, effects, method);
}

void drawMegaHook(void* self, void* texture, NullableVec2 pos, NullableRect dest, NullableRect src,
                  NullableVec2 origin, float rot, NullableVec2 scale, NullableColor color, int32_t effects,
                  float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "mega", src.has ? srcRect(src) : dest.has ? Rect{dest.x, dest.y, dest.w, dest.h} : Rect{0, 0, 0, 0});
    if (shouldDefer(texture)) {
        DeferredDraw draw{self, texture, {pos.x, pos.y}, {dest.x, dest.y, dest.w, dest.h}, src, color.color, rot,
                          {origin.x, origin.y}, 0, {scale.x, scale.y}, effects, depth, method, DrawKind::Mega};
        draw.posN = pos;
        draw.destN = dest;
        draw.originN = origin;
        draw.scaleN = scale;
        draw.colorN = color;
        if (deferDraw(draw)) return;
    }
    g_drawMega(self, texture, pos, dest, src, origin, rot, scale, color, effects, depth, method);
}

void drawMegaVertexHook(void* self, void* texture, NullableVec2 pos, NullableRect dest, NullableRect src,
                        NullableVec2 origin, float rot, NullableVec2 scale, VertexColors* color, int32_t effects,
                        float depth, const MethodInfo* method) {
    texture = swapCachedFill(texture, "mega-vertex", src.has ? srcRect(src) : dest.has ? Rect{dest.x, dest.y, dest.w, dest.h} : Rect{0, 0, 0, 0});
    if (color && shouldDefer(texture)) {
        DeferredDraw draw{self, texture, {pos.x, pos.y}, {dest.x, dest.y, dest.w, dest.h}, src, color->topLeft,
                          rot, {origin.x, origin.y}, 0, {scale.x, scale.y}, effects, depth, method,
                          DrawKind::MegaVertex};
        draw.vertex = *color;
        draw.posN = pos;
        draw.destN = dest;
        draw.originN = origin;
        draw.scaleN = scale;
        if (deferDraw(draw)) return;
    }
    g_drawMegaVertex(self, texture, pos, dest, src, origin, rot, scale, color, effects, depth, method);
}

// Replay this batch's deferred draws right before End flushes, then let
// End run. Draws queued for another batch stay queued for its own End.
void batchEndHook(void* self, const MethodInfo* method) {
    if (!g_deferredDraws.empty()) {
        std::vector<DeferredDraw> draws;
        std::vector<DeferredDraw> queued;
        for (auto& draw : g_deferredDraws) (draw.batch == self ? draws : queued).push_back(draw);
        g_deferredDraws = std::move(queued);
        t_replaying = true;
        for (auto& draw : draws) {
            Rect srcRect{draw.src.x, draw.src.y, draw.src.w, draw.src.h};
            switch (draw.kind) {
                case DrawKind::Float:
                    g_drawFloat(self, draw.texture, draw.pos, draw.src, draw.color, draw.rot, draw.origin,
                                draw.scale, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::Ref:
                    g_drawRef(self, draw.texture, &draw.pos, &draw.color, draw.rot, draw.origin, draw.scale,
                              draw.method);
                    break;
                case DrawKind::Vector:
                    g_drawVector(self, draw.texture, draw.pos, draw.src, draw.color, draw.rot, draw.origin,
                                 draw.scaleVec, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::Dest:
                    g_drawDest(self, draw.texture, draw.dest, draw.src, draw.color, draw.rot, draw.origin,
                               draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::DestSimple:
                    g_drawDestSimple(self, draw.texture, draw.dest, draw.src, draw.color, draw.method);
                    break;
                case DrawKind::PosColor:
                    g_drawPosColor(self, draw.texture, draw.pos, draw.color, draw.method);
                    break;
                case DrawKind::PosSrcColor:
                    g_drawPosSrcColor(self, draw.texture, draw.pos, draw.src, draw.color, draw.method);
                    break;
                case DrawKind::DestColor:
                    g_drawDestColor(self, draw.texture, draw.dest, draw.color, draw.method);
                    break;
                case DrawKind::RefSrc:
                    g_drawRefSrc(self, draw.texture, &draw.pos, &srcRect, &draw.color, draw.rot, draw.origin,
                                 draw.scale, draw.effects, draw.method);
                    break;
                case DrawKind::RefSrcVector:
                    g_drawRefSrcVector(self, draw.texture, &draw.pos, &srcRect, &draw.color, draw.rot, draw.origin,
                                       draw.scaleVec, draw.effects, draw.method);
                    break;
                case DrawKind::RefSrcSimple:
                    g_drawRefSrcSimple(self, draw.texture, &draw.pos, &srcRect, &draw.color, draw.rot, draw.origin,
                                       draw.scale, draw.method);
                    break;
                case DrawKind::RefSrcColor:
                    g_drawRefSrcColor(self, draw.texture, &draw.pos, &srcRect, &draw.color, draw.method);
                    break;
                case DrawKind::Fast:
                    g_drawFast(self, draw.texture, &draw.pos, &srcRect, &draw.color, draw.effects, draw.method);
                    break;
                case DrawKind::PosRefSrc:
                    g_drawPosRefSrc(self, draw.texture, draw.pos, &srcRect, draw.color, draw.rot, draw.origin,
                                    draw.scale, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::PosRefSrcVector:
                    g_drawPosRefSrcVector(self, draw.texture, draw.pos, &srcRect, draw.color, draw.rot, draw.origin,
                                          draw.scaleVec, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexFloat:
                    g_drawVertexFloat(self, draw.texture, draw.pos, draw.src, &draw.vertex, draw.rot, draw.origin,
                                      draw.scale, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexVector:
                    g_drawVertexVector(self, draw.texture, draw.pos, draw.src, &draw.vertex, draw.rot, draw.origin,
                                       draw.scaleVec, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexRefSrcFloat:
                    g_drawVertexRefSrcFloat(self, draw.texture, draw.pos, &srcRect, &draw.vertex, draw.rot,
                                            draw.origin, draw.scale, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexRefSrcVector:
                    g_drawVertexRefSrcVector(self, draw.texture, draw.pos, &srcRect, &draw.vertex, draw.rot,
                                             draw.origin, draw.scaleVec, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexDest:
                    g_drawVertexDest(self, draw.texture, draw.dest, draw.src, &draw.vertex, draw.rot, draw.origin,
                                     draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::VertexSimple:
                    g_drawVertexSimple(self, draw.texture, draw.pos, draw.src, &draw.vertex, draw.method);
                    break;
                case DrawKind::VertexRef:
                    g_drawVertexRef(self, draw.texture, &draw.pos, &srcRect, &draw.vertex, draw.method);
                    break;
                case DrawKind::VertexFast:
                    g_drawVertexFast(self, draw.texture, &draw.pos, &srcRect, &draw.vertex, draw.effects, draw.method);
                    break;
                case DrawKind::Mega:
                    g_drawMega(self, draw.texture, draw.posN, draw.destN, draw.src, draw.originN, draw.rot,
                               draw.scaleN, draw.colorN, draw.effects, draw.depth, draw.method);
                    break;
                case DrawKind::MegaVertex:
                    g_drawMegaVertex(self, draw.texture, draw.posN, draw.destN, draw.src, draw.originN, draw.rot,
                                     draw.scaleN, &draw.vertex, draw.effects, draw.depth, draw.method);
                    break;
            }
        }
        t_replaying = false;
    }
    g_batchEnd(self, method);
}

// The float/ref pair is what the phone's GUIHearts/GUIMana use (same pair
// ResourceDraws hooks for overlays; hooks chain through the trampoline) and
// stays the gate: without it, swap/deferral stays off. Every other overload
// is best-effort on top of it.
void installDrawHooks() {
    if (g_drawHooked || g_named.empty()) return;
    Il2CppClass* batch = il2cpp::findClass({"Microsoft.Xna.Framework.Graphics", "SpriteBatch", {}});
    // Every Draw/Draw_Fast overload in the game dump (25), each counted and
    // named when unavailable, so the phone log proves coverage instead of
    // the picture suggesting a missing hook. A missing overload only loses
    // swap/deferral for that path, never the draw itself.
    auto hookOne = [&](const char* kind, const char* signature, auto hookFn, auto* original) {
        const MethodInfo* method =
            batch ? il2cpp::findMethodBySignature(batch, il2cpp::parseSignature(signature)) : nullptr;
        if (!method) {
            BL_WARN("packdiag draw: %s unavailable (signature not found)", kind);
            return false;
        }
        if (!hook::install(method, hookFn, original)) {
            BL_WARN("packdiag draw: %s unavailable (hook refused)", kind);
            return false;
        }
        ++g_drawHooksInstalled;
        return true;
    };
    const bool floatHooked = hookOne("float",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth)",
        drawFloatHook, &g_drawFloat);
    const bool refHooked = hookOne("ref",
        "void Draw(Texture2D texture, ref Vector2 position, ref Color color, float rotation, Vector2 origin, float scale)",
        drawRefHook, &g_drawRef);
    g_drawHooked = floatHooked && refHooked;
    if (!g_drawHooked) {
        BL_WARN("packdiag draw: float/ref unavailable; draw swap/deferral off (%d/25 installed)", g_drawHooksInstalled);
        return;
    }
    hookOne("vector",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
        drawVectorHook, &g_drawVector);
    hookOne("dest",
        "void Draw(Texture2D texture, Rectangle destinationRectangle, Nullable`1 sourceRectangle, Color color, float rotation, Vector2 origin, SpriteEffects effects, float layerDepth)",
        drawDestHook, &g_drawDest);
    hookOne("dest-simple",
        "void Draw(Texture2D texture, Rectangle destinationRectangle, Nullable`1 sourceRectangle, Color color)",
        drawDestSimpleHook, &g_drawDestSimple);
    hookOne("pos-color", "void Draw(Texture2D texture, Vector2 position, Color color)", drawPosColorHook, &g_drawPosColor);
    hookOne("pos-src-color",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, Color color)",
        drawPosSrcColorHook, &g_drawPosSrcColor);
    hookOne("dest-color", "void Draw(Texture2D texture, Rectangle destinationRectangle, Color color)",
            drawDestColorHook, &g_drawDestColor);
    hookOne("ref-src",
        "void Draw(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects)",
        drawRefSrcHook, &g_drawRefSrc);
    hookOne("ref-src-vector",
        "void Draw(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects)",
        drawRefSrcVectorHook, &g_drawRefSrcVector);
    hookOne("ref-src-simple",
        "void Draw(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref Color color, float rotation, Vector2 origin, float scale)",
        drawRefSrcSimpleHook, &g_drawRefSrcSimple);
    hookOne("ref-src-color",
        "void Draw(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref Color color)",
        drawRefSrcColorHook, &g_drawRefSrcColor);
    hookOne("fast",
        "void Draw_Fast(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref Color color, SpriteEffects effects)",
        drawFastHook, &g_drawFast);
    hookOne("pos-ref-src",
        "void Draw(Texture2D texture, Vector2 position, ref Rectangle srcRect, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth)",
        drawPosRefSrcHook, &g_drawPosRefSrc);
    hookOne("pos-ref-src-vector",
        "void Draw(Texture2D texture, Vector2 position, ref Rectangle srcRect, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
        drawPosRefSrcVectorHook, &g_drawPosRefSrcVector);
    hookOne("vertex-float",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, ref VertexColors color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth)",
        drawVertexFloatHook, &g_drawVertexFloat);
    hookOne("vertex-vector",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, ref VertexColors color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
        drawVertexVectorHook, &g_drawVertexVector);
    hookOne("vertex-ref-src-float",
        "void Draw(Texture2D texture, Vector2 position, ref Rectangle srcRect, ref VertexColors color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth)",
        drawVertexRefSrcFloatHook, &g_drawVertexRefSrcFloat);
    hookOne("vertex-ref-src-vector",
        "void Draw(Texture2D texture, Vector2 position, ref Rectangle srcRect, ref VertexColors color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
        drawVertexRefSrcVectorHook, &g_drawVertexRefSrcVector);
    hookOne("vertex-dest",
        "void Draw(Texture2D texture, Rectangle destinationRectangle, Nullable`1 sourceRectangle, ref VertexColors color, float rotation, Vector2 origin, SpriteEffects effects, float layerDepth)",
        drawVertexDestHook, &g_drawVertexDest);
    hookOne("vertex-simple",
        "void Draw(Texture2D texture, Vector2 position, Nullable`1 sourceRectangle, ref VertexColors color)",
        drawVertexSimpleHook, &g_drawVertexSimple);
    hookOne("vertex-ref",
        "void Draw(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref VertexColors color)",
        drawVertexRefHook, &g_drawVertexRef);
    hookOne("vertex-fast",
        "void Draw_Fast(Texture2D texture, ref Vector2 position, ref Rectangle srcRect, ref VertexColors color, SpriteEffects effects)",
        drawVertexFastHook, &g_drawVertexFast);
    hookOne("mega",
        "void Draw(Texture2D texture, Nullable`1 position, Nullable`1 destinationRectangle, Nullable`1 sourceRectangle, Nullable`1 origin, float rotation, Nullable`1 scale, Nullable`1 color, SpriteEffects effects, float layerDepth)",
        drawMegaHook, &g_drawMega);
    hookOne("mega-vertex",
        "void Draw(Texture2D texture, Nullable`1 position, Nullable`1 destinationRectangle, Nullable`1 sourceRectangle, Nullable`1 origin, float rotation, Nullable`1 scale, ref VertexColors color, SpriteEffects effects, float layerDepth)",
        drawMegaVertexHook, &g_drawMegaVertex);
    const MethodInfo* end = batch ? il2cpp::api().class_get_method_from_name(batch, "End", 0) : nullptr;
    g_batchEndHooked = end && hook::install(end, batchEndHook, &g_batchEnd);
    BL_INFO("packdiag draw: %d/25 overloads installed, end %s", g_drawHooksInstalled,
            g_batchEndHooked ? "installed" : "unavailable");
}

// Called from finish(), after the async load. No pack, no hooks.
void prepareLayoutAndDrawHooks() {
    installDrawHooks();
    if (!installLayoutHook())
        BL_WARN("Texture packs: Texture_Layout.get_Texture hook is unavailable; GUI panels stay original");
    // The minimap frame is the one layout id already proven on the phone;
    // preload it here so it never flashes vanilla for a frame, exactly as
    // before. Every other id loads lazily on first ask.
    if (g_named.count(kMinimapFrameKey)) {
        auto& layout = g_layoutTextures[kMinimapFrameKey];
        if (!layout.texture && !layout.failed) loadLayoutTexture(kMinimapFrameKey, layout);
    }
    // Preload every slot-back variant the pack (or its alias) brings, so the
    // draw-time swap has a replacement before the equipment screen opens.
    for (const auto& key : slotBackKeys()) {
        if (!g_named.count(key)) continue;
        auto& layout = g_layoutTextures[key];
        if (!layout.texture && !layout.failed) loadLayoutTexture(key, layout);
    }
    loadPendingLayoutTextures();
    if (g_packHasInventoryPanels) collectItemTextures();
    size_t layoutLoaded = 0;
    for (const auto& [id, layout] : g_layoutTextures) if (layout.texture) ++layoutLoaded;
    int exact = 0, aliased = 0, missing = 0;
    for (const auto& key : slotBackKeys()) {
        auto it = g_named.find(key);
        if (it == g_named.end() || it->second.empty()) ++missing;
        else if (it->second.front().alias) ++aliased;
        else ++exact;
    }
    BL_INFO("packdiag pack: slot-back keys exact %d, alias %d, missing %d; extra_58 %s, minimap frame %s, "
            "boss bar %s",
            exact, aliased, missing, g_named.count("images/extra_58") ? "yes" : "no",
            g_named.count(kMinimapFrameKey) ? "yes" : "no", g_named.count("images/ui/ui_bossbar") ? "yes" : "no");
    BL_INFO("packdiag finish: draw hooks %d/25, slot swaps mapped %zu, layout panels %zu (%zu loaded), "
            "inventory panels %s, item textures %zu",
            g_drawHooksInstalled, g_slotBackSwaps.size(), g_layoutTextures.size(), layoutLoaded,
            g_packHasInventoryPanels ? "yes" : "no", g_itemTextures.size());
}

void installLoadHook() {
    if (g_hooked) return;
    textures::installBatchOrder();
    auto& a = il2cpp::api();
    Il2CppClass* textures = il2cpp::findClass({"Terraria.GameContent", "TextureAssets", {}});
    FieldInfo* field = textures ? il2cpp::findField(textures, "Item") : nullptr;
    Il2CppClass* arrayClass = field ? a.class_from_il2cpp_type(a.field_get_type(field)) : nullptr;
    Il2CppClass* assetClass = arrayClass ? a.class_get_element_class(arrayClass) : nullptr;
    const MethodInfo* method = assetClass ? a.class_get_method_from_name(assetClass, "ActionUnityLoad", 0) : nullptr;
    g_hooked = method && hook::install(method, loadHook, &g_load);
    if (!g_hooked) BL_WARN("Texture packs: asset load hook is unavailable; only textures already loaded can be replaced");
    Il2CppClass* manager = il2cpp::findClass({"Microsoft.Xna.Framework.Content", "ContentManager", {}});
    const MethodInfo* loadTexture = manager ? a.class_get_method_from_name(manager, "LoadTexture2D", 1) : nullptr;
    if (!loadTexture || !hook::install(loadTexture, loadTextureHook, &g_loadTexture))
        BL_WARN("Texture packs: the interface load hook is unavailable; menus and the minimap keep the game textures");
}

void finish() {
    auto& a = il2cpp::api();
    Il2CppClass* cls = il2cpp::findClass({"Terraria.GameContent", "TextureAssets", {}});
    std::map<std::string, FieldInfo*> tables;
    std::map<std::string, std::vector<Candidate>> aliases;
    for (const auto& [key, candidates] : g_named) {
        const std::string& file = candidates.front().name;
        const auto target = textures::targetFor(file);
        if (target.index < 0 || !cls) continue;
        auto [table, inserted] = tables.try_emplace(target.table, nullptr);
        if (inserted) table->second = il2cpp::findField(cls, target.table.c_str());
        Il2CppArray* array = nullptr;
        if (table->second) a.field_static_get_value(table->second, &array);
        if (!array || static_cast<uintptr_t>(target.index) >= array->length) {
            BL_WARN("Texture pack %s: unsupported index for %s", candidates.front().uid.c_str(), file.c_str());
            continue;
        }
        Il2CppObject* original = static_cast<Il2CppObject**>(arrayData(array))[target.index];
        const std::string assetName = original ? canonical(content::textureAssetName(original)) : std::string();
        if (assetName.empty()) continue;
        if (assetName != key && !g_named.count(assetName)) aliases[assetName] = candidates;
        if (g_tableSet.insert(original).second) g_tableAssets.push_back(original);
    }
    for (auto& [key, candidates] : aliases) g_named.emplace(key, std::move(candidates));
    std::unordered_set<Il2CppObject*> queued;
    for (auto* asset : content::textureAssets()) {
        if (!content::textureAssetValue(asset) || g_namedSaved.count(asset) || !queued.insert(asset).second) continue;
        if (g_named.count(canonical(content::textureAssetName(asset)))) g_queue.push_back(asset);
    }
    // Capture vanilla slot-back pointers straight from the assets, including
    // variants the GUI cached before any swap: replacement comes from the
    // preloaded layout texture for the same key (loaded in prepare below,
    // so this runs again there through noteSlotBackSwap in the hook; here we
    // record asset-side pairs already applied).
    for (auto* asset : content::textureAssets()) {
        const std::string key = canonical(content::textureAssetName(asset));
        if (!isSlotBackKey(key)) continue;
        auto saved = g_namedSaved.find(asset);
        if (saved != g_namedSaved.end() && saved->second.value)
            noteSlotBackSwap(key, a.gchandle_get_target(saved->second.value),
                             a.gchandle_get_target(saved->second.replacement));
    }
    g_queueAt = 0;
    g_queueStart = std::chrono::steady_clock::now();
    g_finished = true;
    drainQueue();
    prepareLayoutAndDrawHooks();
}
}

void prepareTexturePacks(const std::string& root, const std::vector<ModSpec>& enabled) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_active = packsOf(root, enabled);
    g_pending = g_active;
    if (g_active.empty()) return;
    index(g_active);
    installLoadHook();
    // GUI panels can be asked for before finish(); queueing their ids from
    // the start means they swap as soon as the tick decodes them.
    installLayoutHook();
}

void configureTexturePacks(const std::string& root, const std::vector<ModSpec>& enabled) {
    std::lock_guard<std::mutex> lock(g_mutex);
    std::vector<Pack> packs = packsOf(root, enabled);
    if (packs == g_active && (g_hooked || packs.empty())) return;
    g_pending = std::move(packs);
    g_dirty.store(true, std::memory_order_release);
}

bool texturePacksBusy() {
    return g_dirty.load(std::memory_order_acquire) || !g_queue.empty() || (!g_finished && !g_active.empty());
}

void tickTexturePacks() {
    if (g_dirty.load(std::memory_order_acquire)) {
        if (!staticFlag(g_asyncLoaded, "_isAsyncLoadComplete") || !itemTableReady()) return;
        std::vector<Pack> packs;
        {
            std::lock_guard<std::mutex> lock(g_mutex);
            packs = g_pending;
            g_dirty.store(false, std::memory_order_release);
        }
        g_tableAssets.clear();
        g_tableSet.clear();
        g_namedChecked.clear();
        g_sweepRounds = 0;
        g_queue.clear();
        g_queueAt = 0;
        g_finished = false;
        g_named.clear();
        if (!restoreUi() || !restore()) return;
        g_active = packs;
        if (packs.empty()) return;
        index(packs);
        installLoadHook();
        installLayoutHook();
    }
    if (g_active.empty()) return;
    if (itemTableReady()) drainUi();
    if (!g_finished) {
        if (staticFlag(g_asyncLoaded, "_isAsyncLoadComplete") && itemTableReady()) finish();
        return;
    }
    if (!g_queue.empty()) drainQueue();
    else sweep();
    loadPendingLayoutTextures();
    if (g_packHasInventoryPanels) {
        // Main.playerInventory is a static property on mobile, not a field:
        // reading it as a field returned false forever and item deferral
        // never turned on (the veiled selected sword). Call the getter.
        if (!g_playerInventoryGetter && !g_playerInventoryGetterMissing) {
            Il2CppClass* main = il2cpp::findClass({"Terraria", "Main", {}});
            g_playerInventoryGetter =
                main ? il2cpp::api().class_get_method_from_name(main, "get_playerInventory", 0) : nullptr;
            if (!g_playerInventoryGetter) {
                g_playerInventoryGetterMissing = true;
                BL_WARN("packdiag inventory: Main.get_playerInventory not found; item deferral unavailable");
            } else {
                BL_INFO("packdiag inventory: Main.get_playerInventory resolved");
            }
        }
        bool open = false;
        if (g_playerInventoryGetter) {
            Il2CppObject* exc = nullptr;
            Il2CppObject* result = il2cpp::api().runtime_invoke(g_playerInventoryGetter, nullptr, nullptr, &exc);
            if (result && !exc) open = *(reinterpret_cast<uint8_t*>(result) + sizeof(Il2CppObject)) != 0;
        }
        if (open != g_playerInventory) {
            g_playerInventory = open;
            if (open) {
                g_packdiagSeenTextures.clear();
                g_packdiagSeenSlot = g_packdiagSeenItem = g_packdiagSeenNeither = 0;
                BL_INFO("packdiag inventory: opened; %zu item texture(s) known, %zu slot swap(s) mapped, "
                        "deferring item draws",
                        g_itemTextures.size(), g_slotBackSwaps.size());
            } else {
                BL_INFO("packdiag inventory: closed; slot-size textures slotBack %d, item %d (cap 8), "
                        "neither %d (cap 80)",
                        g_packdiagSeenSlot, g_packdiagSeenItem, g_packdiagSeenNeither);
            }
        }
    } else {
        g_playerInventory = false;
    }
}
}
