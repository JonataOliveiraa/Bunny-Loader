#include "boot/SafeArea.h"
#include "core/Log.h"
#include "hook/HookManager.h"
#include "il2cpp/Api.h"
#include "il2cpp/Resolver.h"

#include <atomic>
#include <cstdint>

namespace bl::runtime {

namespace {

struct Rect {
    float x, y, width, height;
};

constexpr int kLandscapeLeft = 3;
constexpr int kLandscapeRight = 4;

std::atomic<int> g_side{0};
bool g_restoring = false;

using OrientationFn = int32_t (*)(const MethodInfo*);
using DefaultAreaFn = Rect (*)(void*, const MethodInfo*);
using RestoreFn = void (*)(void*, const MethodInfo*);
using WidthFn = int32_t (*)(const MethodInfo*);

OrientationFn g_origOrientation = nullptr;
DefaultAreaFn g_origDefaultArea = nullptr;
RestoreFn g_origRestore = nullptr;
const MethodInfo* g_screenWidth = nullptr;

// The game mirrors the margin by the motion sensor; use the side the screen is on.
int32_t hkOrientation(const MethodInfo* m) {
    const int side = g_side.load(std::memory_order_relaxed);
    return side ? side : g_origOrientation(m);
}

// The game stores the area as LandscapeLeft, but reads it as the screen is now.
Rect hkDefaultArea(void* self, const MethodInfo* m) {
    Rect area = g_origDefaultArea(self, m);
    if (g_restoring || g_side.load(std::memory_order_relaxed) != kLandscapeRight) return area;
    const int32_t width = reinterpret_cast<WidthFn>(il2cpp::methodPointer(g_screenWidth))(g_screenWidth);
    area.x = static_cast<float>(width) - (area.x + area.width);
    return area;
}

// RestoreDefaults goes through SetSafeArea, which already mirrors.
void hkRestore(void* self, const MethodInfo* m) {
    g_restoring = true;
    g_origRestore(self, m);
    g_restoring = false;
}

}

void setDisplayRotation(int rotation) {
    const int side = rotation == 2 || rotation == 3 ? kLandscapeRight : kLandscapeLeft;
    if (g_side.exchange(side, std::memory_order_relaxed) != side)
        BL_INFO("safe area: screen on %s", side == kLandscapeRight ? "LandscapeRight" : "LandscapeLeft");
}

void installSafeArea() {
    auto& a = il2cpp::api();
    Il2CppClass* input = il2cpp::findClass({"UnityEngine", "Input", {}});
    Il2CppClass* screen = il2cpp::findClass({"UnityEngine", "Screen", {}});
    Il2CppClass* calculator = il2cpp::findClass({"", "DeviceVPPICalculator", {}});
    Il2CppClass* editor = il2cpp::findClass({"", "GUIInterfaceEdit", {}});
    const MethodInfo* orientation = input ? a.class_get_method_from_name(input, "get_deviceOrientation", 0) : nullptr;
    const MethodInfo* area = calculator ? a.class_get_method_from_name(calculator, "GetDefaultSafeArea", 0) : nullptr;
    const MethodInfo* restore = editor ? a.class_get_method_from_name(editor, "RestoreDefaults", 0) : nullptr;
    g_screenWidth = screen ? a.class_get_method_from_name(screen, "get_width", 0) : nullptr;

    if (!orientation || !area || !restore || !g_screenWidth) {
        BL_ERROR("safe area: game methods missing; the touch controls can shift when the screen turns");
        return;
    }
    if (!hook::install(restore, hkRestore, &g_origRestore) ||
        !hook::install(area, hkDefaultArea, &g_origDefaultArea) ||
        !hook::install(orientation, hkOrientation, &g_origOrientation)) {
        BL_ERROR("safe area: hooks incomplete; the touch controls can shift when the screen turns");
    }
}

}
