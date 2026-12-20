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
// DrawMap draws the frame from a Texture2D directly, so hook that Draw.
constexpr const char* kMinimapFrameKey = "images/ui/minimap/default/minimapframe";
struct FrameRect { int32_t x, y, w, h; };
using DrawMapFn = void (*)(void*, const MethodInfo*);
using DrawFrameFn = void (*)(void*, void*, FrameRect, uint32_t, const MethodInfo*);
DrawMapFn g_drawMap = nullptr;
DrawFrameFn g_drawFrame = nullptr;
bool g_drawMapHooked = false;
bool g_drawFrameHooked = false;
Il2CppObject* g_frameTexture = nullptr;
uint32_t g_frameHandle = 0;
std::string g_framePath;
thread_local int t_drawMapDepth = 0;
thread_local bool t_framePending = false;
std::mutex g_uiMutex;
std::map<Il2CppObject*, UiTexture> g_uiTextures;
std::vector<Il2CppObject*> g_uiPending;
thread_local bool g_assetLoad = false;
Il2CppObject* (*g_loadTexture)(Il2CppObject*, Il2CppString*, const MethodInfo*) = nullptr;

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

bool itemTableReady() {
    static FieldInfo* field = nullptr;
    if (!field) {
        Il2CppClass* cls = il2cpp::findClass({"Terraria.GameContent", "TextureAssets", {}});
        field = cls ? il2cpp::findField(cls, "Item") : nullptr;
        if (!field) return false;
    }
    Il2CppArray* items = nullptr;
    il2cpp::api().field_static_get_value(field, &items);
    return items && items->length > 1 && static_cast<Il2CppObject**>(arrayData(items))[1];
}

bool applyNamed(Il2CppObject* original, bool loadOriginal = true) {
    const std::string name = content::textureAssetName(original);
    auto candidates = g_named.find(canonical(name));
    if (candidates == g_named.end()) return false;
    auto& a = il2cpp::api();
    auto saved = g_namedSaved.find(original);
    if (saved != g_namedSaved.end()) {
        // Keep original Source: reload/Wait must not see a sourceless asset.
        return content::replaceTextureAssetValue(original, a.gchandle_get_target(saved->second.replacement),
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
        BL_DEBUG("Texture pack %s: applied %s -> %s", candidate.uid.c_str(), candidate.name.c_str(), name.c_str());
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
}

// Failed once != failed forever; retry occasionally (bounded).
void retryFailedCandidates() {
    if (++g_sweepRounds < 20) return;
    g_sweepRounds = 0;
    for (auto& [key, candidates] : g_named)
        for (auto& candidate : candidates) candidate.failed = false;
}

void sweepNamedAssets() {
    retryFailedCandidates();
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
    if (g_frameTexture) content::destroyGameTexture(g_frameTexture);
    if (g_frameHandle) a.gchandle_free(g_frameHandle);
    g_frameTexture = nullptr;
    g_frameHandle = 0;
    g_framePath.clear();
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
        if (spec.entry == "@texture") packs.push_back({spec.id, root + "/" + spec.id + "/Images"});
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
}

void drawMapHook(void* self, const MethodInfo* method) {
    if (t_drawMapDepth == 0) t_framePending = g_frameTexture != nullptr;
    ++t_drawMapDepth;
    g_drawMap(self, method);
    if (--t_drawMapDepth == 0) t_framePending = false;
}

void drawFrameHook(void* self, void* texture, FrameRect rect, uint32_t color, const MethodInfo* method) {
    if (t_framePending && t_drawMapDepth > 0) {
        t_framePending = false;
        if (g_frameTexture) texture = g_frameTexture;
    }
    g_drawFrame(self, texture, rect, color, method);
}

// Decode once here, not in draw; only the Default style file counts.
void loadMinimapFrameTexture(std::vector<Candidate>& candidates) {
    if (g_frameTexture) return;
    for (auto& candidate : candidates) {
        if (candidate.failed || candidate.path == g_framePath) continue;
        int w = 0, h = 0;
        Il2CppObject* texture = content::loadPackTexture(candidate.path, &w, &h);
        uint32_t handle = texture ? il2cpp::api().gchandle_new(texture, false) : 0;
        if (!handle) {
            if (texture) content::destroyGameTexture(texture);
            candidate.failed = true;
            BL_WARN("Texture pack %s: could not load the minimap frame %s; keeping the original frame",
                    candidate.uid.c_str(), candidate.name.c_str());
            continue;
        }
        g_frameTexture = texture;
        g_frameHandle = handle;
        g_framePath = candidate.path;
        BL_INFO("Texture pack %s: minimap frame %s (%dx%d) will replace the mobile map frame, scaled to its rectangle",
                candidate.uid.c_str(), candidate.name.c_str(), w, h);
        return;
    }
}

void installMinimapFrameHooks() {
    if (!g_drawMapHooked) {
        Il2CppClass* map = il2cpp::findClass({"", "GUIMap", {}});
        const MethodInfo* drawMap = map ? il2cpp::api().class_get_method_from_name(map, "DrawMap", 0) : nullptr;
        g_drawMapHooked = drawMap && hook::install(drawMap, drawMapHook, &g_drawMap);
        if (!g_drawMapHooked) BL_WARN("Texture packs: GUIMap.DrawMap hook is unavailable; the minimap frame stays original");
    }
    if (!g_drawFrameHooked) {
        Il2CppClass* batch = il2cpp::findClass({"Microsoft.Xna.Framework.Graphics", "SpriteBatch", {}});
        const MethodInfo* draw = batch ? il2cpp::findMethodBySignature(
            batch, il2cpp::parseSignature("void Draw(Texture2D texture, Rectangle destinationRectangle, Color color)")) : nullptr;
        g_drawFrameHooked = draw && hook::install(draw, drawFrameHook, &g_drawFrame);
        if (!g_drawFrameHooked) BL_WARN("Texture packs: SpriteBatch.Draw hook is unavailable; the minimap frame stays original");
    }
}

// No pack frame, no hooks.
void prepareMinimapFrame() {
    auto candidates = g_named.find(kMinimapFrameKey);
    if (candidates == g_named.end()) return;
    loadMinimapFrameTexture(candidates->second);
    if (g_frameTexture) installMinimapFrameHooks();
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
    g_queueAt = 0;
    g_queueStart = std::chrono::steady_clock::now();
    g_finished = true;
    drainQueue();
    prepareMinimapFrame();
}
}

void prepareTexturePacks(const std::string& root, const std::vector<ModSpec>& enabled) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_active = packsOf(root, enabled);
    g_pending = g_active;
    if (g_active.empty()) return;
    index(g_active);
    installLoadHook();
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
    }
    if (g_active.empty()) return;
    if (itemTableReady()) drainUi();
    if (!g_finished) {
        if (staticFlag(g_asyncLoaded, "_isAsyncLoadComplete") && itemTableReady()) finish();
        return;
    }
    if (!g_queue.empty()) drainQueue();
    else sweep();
}
}
