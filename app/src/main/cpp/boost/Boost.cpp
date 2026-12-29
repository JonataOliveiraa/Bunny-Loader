#include "boost/Boost.h"
#include "boost/ProjectileScan.h"
#include "core/Log.h"

namespace bl::boost {

std::atomic<bool> g_enabled{true};
std::atomic<int64_t> g_counters[CounterCount] = {};

void installBoost() {
    BL_INFO("boost: projectile scan %s", installProjectileScan() ? "ready" : "unavailable");
}

}

extern "C" {

__attribute__((visibility("default"))) int32_t bl_boost_set(int32_t on) {
    return bl::boost::g_enabled.exchange(on != 0) ? 1 : 0;
}

__attribute__((visibility("default"))) int64_t bl_boost_counter(int32_t index) {
    if (index < 0 || index >= bl::boost::CounterCount) return 0;
    return bl::boost::g_counters[index].load();
}

}
