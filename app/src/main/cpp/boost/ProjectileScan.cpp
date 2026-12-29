#include "boost/ProjectileScan.h"
#include "boost/Boost.h"
#include "core/Log.h"
#include "hook/HookManager.h"
#include "il2cpp/Resolver.h"
#include "il2cpp/Signature.h"

#include <climits>
#include <cmath>

namespace bl::boost {

namespace {

using DamagePveFn = void (*)(void*, void*, float, const MethodInfo*);
DamagePveFn g_damagePve = nullptr;

struct Rect { int32_t x, y, w, h; };
struct Vec2 { float x, y; };

struct Offsets {
    int32_t projType, projAiStyle, projDamage;
    int32_t npcActive, npcPosition, npcWidth, npcHeight, npcNetOffset;
} g_at;

void* const* g_npcs = nullptr;
void* const* g_complex = nullptr;

constexpr int32_t kNpcCount = 200;
constexpr int32_t kMargin = 8;
constexpr int32_t kAhead = 6;
constexpr size_t kStaticFields = 0xB8;
constexpr size_t kArrayLength = 0x18;
constexpr size_t kArrayData = 0x20;

template <typename T>
const T& at(const void* object, size_t offset) {
    return *reinterpret_cast<const T*>(static_cast<const uint8_t*>(object) + offset);
}

int32_t toInt(float v) {
    if (v == INFINITY) return INT_MIN;
    return static_cast<int32_t>(v);
}

bool plainCollision(const void* projectile) {
    const int32_t style = at<int32_t>(projectile, g_at.projAiStyle);
    if (style == 15 || style == 19 || style == 137 || style == 190) return false;
    const void* complex = *g_complex;
    const int32_t type = at<int32_t>(projectile, g_at.projType);
    if (!complex || type < 0 || static_cast<uint64_t>(type) >= at<uint64_t>(complex, kArrayLength)) return false;
    return at<uint8_t>(complex, kArrayData + static_cast<size_t>(type)) == 0;
}

// margin: NPC 414 is hit 8 px outside its box; the game's own test decides the rest
bool near(const Rect& p, float px, float py, const void* npc) {
    const int64_t x = int64_t{toInt(px)} - kMargin, y = int64_t{toInt(py)} - kMargin;
    const int64_t w = at<int32_t>(npc, g_at.npcWidth) + 2 * kMargin, h = at<int32_t>(npc, g_at.npcHeight) + 2 * kMargin;
    return p.x < x + w && x < p.x + p.w && p.y < y + h && y < p.y + p.h;
}

bool nearAny(const Rect& p, const void* npcs) {
    const auto* list = &at<const uint8_t*>(npcs, kArrayData);
    for (int32_t i = 0; i < kNpcCount; ++i) {
        // the NPCs are scattered in memory: fetch a few ahead
        if (i + kAhead < kNpcCount && list[i + kAhead]) {
            __builtin_prefetch(list[i + kAhead] + g_at.npcPosition);
            __builtin_prefetch(list[i + kAhead] + g_at.npcActive);
            __builtin_prefetch(list[i + kAhead] + g_at.npcNetOffset);
        }
        const void* npc = list[i];
        if (!npc) return true;
        if (!at<uint8_t>(npc, g_at.npcActive)) continue;
        const Vec2& position = at<Vec2>(npc, g_at.npcPosition);
        const Vec2& net = at<Vec2>(npc, g_at.npcNetOffset);
        if (near(p, position.x + net.x, position.y + net.y, npc)) return true;
    }
    return false;
}

void hkDamagePve(void* self, void* rectangle, float multiplier, const MethodInfo* method) {
    if (enabled() && at<int32_t>(self, g_at.projDamage) > 0 && plainCollision(self)) {
        count(ScansSeen);
        const void* npcs = *g_npcs;
        if (npcs && at<uint64_t>(npcs, kArrayLength) >= kNpcCount && !nearAny(*static_cast<const Rect*>(rectangle), npcs)) {
            count(ScansSkipped);
            return;
        }
    }
    g_damagePve(self, rectangle, multiplier, method);
}

void* const* staticSlot(Il2CppClass* owner, std::string_view name) {
    auto& a = il2cpp::api();
    FieldInfo* field = il2cpp::findField(owner, name);
    if (!field) return nullptr;
    if (a.runtime_class_init) a.runtime_class_init(owner);
    void* expected = nullptr;
    a.field_static_get_value(field, &expected);
    const auto* statics = at<const uint8_t*>(owner, kStaticFields);
    if (!statics) return nullptr;
    auto* slot = reinterpret_cast<void* const*>(statics + a.field_get_offset(field));
    return *slot == expected ? slot : nullptr;
}

}

bool installProjectileScan() {
    using namespace bl::il2cpp;
    Il2CppClass* projectile = findClass({"Terraria", "Projectile", {}});
    Il2CppClass* npc = findClass({"Terraria", "NPC", {}});
    Il2CppClass* entity = findClass({"Terraria", "Entity", {}});
    Il2CppClass* main = findClass({"Terraria", "Main", {}});
    Il2CppClass* sets = findClass({"Terraria.ID", "ProjectileID", "Sets"});
    if (!projectile || !npc || !entity || !main || !sets) return false;
    g_at = {fieldOffset(projectile, "type"), fieldOffset(projectile, "aiStyle"), fieldOffset(projectile, "damage"),
            fieldOffset(npc, "active"), fieldOffset(entity, "position"),
            fieldOffset(entity, "width"), fieldOffset(entity, "height"), fieldOffset(npc, "netOffset")};
    for (int32_t offset : {g_at.projType, g_at.projAiStyle, g_at.projDamage, g_at.npcActive, g_at.npcPosition,
                           g_at.npcWidth, g_at.npcHeight, g_at.npcNetOffset})
        if (offset <= 0) return false;
    g_npcs = staticSlot(main, "npc");
    g_complex = staticSlot(sets, "IsAComplexCollision");
    const MethodInfo* method = findMethodBySignature(projectile, parseSignature("void Damage_PVE(ref Rectangle projRectangle, float projectileSpecificDamageMultiplier)"));
    if (!g_npcs || !g_complex || !method) {
        BL_ERROR("boost: projectile scan needs %s", !g_npcs ? "Main.npc" : !g_complex ? "IsAComplexCollision" : "Damage_PVE");
        return false;
    }
    return hook::install(method, hkDamagePve, &g_damagePve);
}

}
