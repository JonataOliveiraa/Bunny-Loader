#include "content/textures/BatchOrder.h"

#include "core/Log.h"
#include "hook/HookManager.h"
#include "il2cpp/Resolver.h"

#include <string>

namespace bl::runtime::textures {
namespace {
struct TextureLayout { int shared = -1, headInsert = -1, atlas = -1, ownIndex = -1, orderIndex = -1; };
struct BatcherLayout { int items = -1, count = -1, key = -1, texture = -1; };
using DrawBatch = void (*)(Il2CppObject*, int, Il2CppObject*, bool, Il2CppObject*, const MethodInfo*);
using GetMaterial = Il2CppObject* (*)(Il2CppObject*, Il2CppObject*, Il2CppObject*, Il2CppObject*, Il2CppObject*, const MethodInfo*);

constexpr const char* kGraphics = "Microsoft.Xna.Framework.Graphics";
constexpr const char* kVariants[] = {"", "_Cloud", "_NatureLit"};
constexpr int kVariantCount = 3;

TextureLayout g_texture;
BatcherLayout g_batchers[kVariantCount];
DrawBatch g_drawBatch[kVariantCount] = {};
GetMaterial g_getMaterial = nullptr;
bool g_attempted = false;
bool g_ready = false;

template <typename T>
T& at(Il2CppObject* object, int offset) {
    return *reinterpret_cast<T*>(reinterpret_cast<char*>(object) + offset);
}

bool borrowsOrder(Il2CppObject* texture) {
    return texture && !at<void*>(texture, g_texture.atlas) &&
           at<int>(texture, g_texture.orderIndex) != at<int>(texture, g_texture.ownIndex);
}

template <int V>
void drawBatchHook(Il2CppObject* self, int sortMode, Il2CppObject* effect, bool deferred, Il2CppObject* first, const MethodInfo* method) {
    const BatcherLayout& layout = g_batchers[V];
    auto* list = at<Il2CppArray*>(self, layout.items);
    const int count = at<int>(self, layout.count);
    if (g_ready && list && count > 0 && static_cast<uintptr_t>(count) <= list->length) {
        auto** items = static_cast<Il2CppObject**>(arrayData(list));
        for (int i = 0; i < count; ++i) {
            if (!items[i]) continue;
            auto* texture = at<Il2CppObject*>(items[i], layout.texture);
            if (borrowsOrder(texture))
                at<int>(items[i], layout.key) += at<int>(texture, g_texture.ownIndex) - at<int>(texture, g_texture.orderIndex);
        }
    }
    g_drawBatch[V](self, sortMode, effect, deferred, first, method);
}

Il2CppObject* getMaterialHook(Il2CppObject* self, Il2CppObject* t0, Il2CppObject* t1, Il2CppObject* t2, Il2CppObject* t3, const MethodInfo* method) {
    if (!g_ready || !borrowsOrder(t0)) return g_getMaterial(self, t0, t1, t2, t3, method);
    int& index = at<int>(t0, g_texture.orderIndex);
    const int order = index;
    index = at<int>(t0, g_texture.ownIndex);
    auto* material = g_getMaterial(self, t0, t1, t2, t3, method);
    index = order;
    return material;
}

int offsetOf(Il2CppClass* cls, const char* name) {
    return cls ? il2cpp::fieldOffset(cls, name) : -1;
}

template <int V>
bool installBatcher() {
    const std::string suffix = kVariants[V];
    Il2CppClass* batcher = il2cpp::findClass({kGraphics, "SpriteBatcher" + suffix, {}});
    Il2CppClass* item = il2cpp::findClass({kGraphics, "SpriteBatchItem" + suffix, {}});
    BatcherLayout& layout = g_batchers[V];
    layout = {offsetOf(batcher, "_batchItemList"), offsetOf(batcher, "_batchItemCount"), offsetOf(item, "BatchKey"), offsetOf(item, "Texture")};
    if (layout.items < 0 || layout.count < 0 || layout.key < 0 || layout.texture < 0) return false;
    const MethodInfo* draw = il2cpp::api().class_get_method_from_name(batcher, "DrawBatch", 4);
    return draw && hook::install(draw, drawBatchHook<V>, &g_drawBatch[V]);
}
}

void installBatchOrder() {
    if (g_attempted) return;
    g_attempted = true;
    Il2CppClass* texture = il2cpp::findClass({kGraphics, "Texture2D", {}});
    Il2CppClass* partition = il2cpp::findClass({kGraphics, "MaterialBuffer", "MaterialPartition"});
    g_texture = {offsetOf(texture, "SharedBatching"), offsetOf(texture, "NonSharedHeadInsert"), offsetOf(texture, "_textureAtlas"),
                 offsetOf(texture, "_batchTextureIndex"), offsetOf(texture, "BatchTextureIndex")};
    const MethodInfo* material = partition ? il2cpp::api().class_get_method_from_name(partition, "GetMaterial", 4) : nullptr;
    const bool layout = g_texture.shared >= 0 && g_texture.headInsert >= 0 && g_texture.atlas >= 0 && g_texture.ownIndex >= 0 && g_texture.orderIndex >= 0;
    g_ready = layout && material && hook::install(material, getMaterialHook, &g_getMaterial) &&
              installBatcher<0>() && installBatcher<1>() && installBatcher<2>();
    if (!g_ready) BL_WARN("Texture packs: the draw order hooks are unavailable; replaced textures may cover other sprites");
}

void inheritBatchOrder(Il2CppObject* replacement, Il2CppObject* original) {
    auto& a = il2cpp::api();
    if (!g_ready || !replacement || !original || a.object_get_class(replacement) != a.object_get_class(original)) return;
    at<bool>(replacement, g_texture.shared) = at<bool>(original, g_texture.shared);
    at<bool>(replacement, g_texture.headInsert) = at<bool>(original, g_texture.headInsert);
    at<int>(replacement, g_texture.orderIndex) = at<int>(original, g_texture.orderIndex);
}

}
