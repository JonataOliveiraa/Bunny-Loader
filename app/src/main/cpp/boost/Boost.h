#pragma once
#include <atomic>
#include <cstdint>

namespace bl::boost {

enum Counter { ScansSeen, ScansSkipped, CounterCount };

extern std::atomic<bool> g_enabled;
extern std::atomic<int64_t> g_counters[CounterCount];

inline bool enabled() { return g_enabled.load(std::memory_order_relaxed); }
inline void count(Counter c) { g_counters[c].fetch_add(1, std::memory_order_relaxed); }

void installBoost();

}
