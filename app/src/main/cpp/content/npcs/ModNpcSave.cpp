#include "content/npcs/ModNpcSave.h"
#include "core/Log.h"
#include "hook/HookManager.h"
#include "il2cpp/Api.h"
#include "il2cpp/Resolver.h"
#include "il2cpp/Signature.h"
#include "content/common/GameRefs.h"
#include "content/npcs/ModNpcs.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <map>
#include <mutex>
#include <string>
#include <unistd.h>
#include <vector>

namespace bl::runtime {

namespace {

constexpr const char* kSuffix = ".npcs.bl";
constexpr const char* kHeader = "bunny-npcs 1";
constexpr int kTravellingMerchant = 368;
constexpr int kOldMan = 37;

struct SavedNpc {
    std::string key;
    float x = 0, y = 0;
    int homeless = 1, homeX = 0, homeY = 0, variation = 0;
    std::string name;
};
struct SavedRoom {
    std::string key;
    int x = 0, y = 0;
};

std::mutex g_mx;
ManagedNpcNeeds g_needs = nullptr;
ManagedNpcSave g_save = nullptr;
ManagedNpcLoad g_load = nullptr;
std::map<std::string, std::vector<std::string>> g_kept;
bool g_ready = false;
bool g_installTried = false;

struct Point { int32_t x, y; };

struct Refs {
    bool ok = false;
    FieldInfo* activeWorld = nullptr;
    int32_t path = -1, cloud = -1;
    FieldInfo* npcs = nullptr;
    FieldInfo* shimmered = nullptr;
    FieldInfo* savesAndLoads = nullptr;
    FieldInfo* townManager = nullptr;
    FieldInfo* canSpawn = nullptr;
    FieldInfo* prioritized = nullptr;
    FieldInfo* isTownPet = nullptr;
    int32_t active = -1, type = -1, townNPC = -1, position = -1, homeless = -1;
    int32_t homeX = -1, homeY = -1, variation = -1, givenName = -1;
    const MethodInfo* setDefaults = nullptr;
    const MethodInfo* setGivenName = nullptr;
    const MethodInfo* hasRoom = nullptr;
    const MethodInfo* kickOut = nullptr;
    const MethodInfo* setRoom = nullptr;
    Il2CppClass* byteCls = nullptr;
};
Refs g_refs;

bool resolve() {
    using namespace il2cpp;
    auto& a = api();
    Il2CppClass* main = findClass({"Terraria", "Main", {}});
    Il2CppClass* fileData = findClass({"Terraria.IO", "FileData", {}});
    Il2CppClass* npc = findClass({"Terraria", "NPC", {}});
    Il2CppClass* sets = findClass({"Terraria.ID", "NPCID", "Sets"});
    Il2CppClass* worldGen = findClass({"Terraria", "WorldGen", {}});
    Il2CppClass* rooms = findClass({"Terraria.GameContent", "TownRoomManager", {}});
    if (!main || !fileData || !npc || !sets || !worldGen || !rooms) return false;
    Refs& r = g_refs;
    r.activeWorld = findField(main, "ActiveWorldFileData");
    r.path = fieldOffset(fileData, "_path");
    r.cloud = fieldOffset(fileData, "_isCloudSave");
    r.npcs = findField(main, "npc");
    r.shimmered = findField(npc, "ShimmeredTownNPCs");
    r.savesAndLoads = findField(sets, "SavesAndLoads");
    r.townManager = findField(worldGen, "TownManager");
    r.canSpawn = findField(main, "townNPCCanSpawn");
    r.prioritized = findField(worldGen, "prioritizedTownNPCType");
    r.isTownPet = findField(sets, "IsTownPet");
    r.active = fieldOffset(npc, "active");
    r.type = fieldOffset(npc, "type");
    r.townNPC = fieldOffset(npc, "townNPC");
    r.position = fieldOffset(npc, "position");
    r.homeless = fieldOffset(npc, "homeless");
    r.homeX = fieldOffset(npc, "homeTileX");
    r.homeY = fieldOffset(npc, "homeTileY");
    r.variation = fieldOffset(npc, "townNpcVariationIndex");
    r.givenName = fieldOffset(npc, "_givenName");
    r.setDefaults = findMethodBySignature(npc, parseSignature("void SetDefaults(int Type, NPCSpawnParams spawnparams)"));
    r.setGivenName = a.class_get_method_from_name(npc, "set_GivenName", 1);
    r.hasRoom = findMethodBySignature(rooms, parseSignature("bool HasRoom(int npcID, out Point roomPosition)"));
    r.kickOut = findMethodBySignature(rooms, parseSignature("void KickOut(int npcType)"));
    r.setRoom = findMethodBySignature(rooms, parseSignature("void SetRoom(int npcID, int x, int y)"));
    r.byteCls = findClass({"System", "Byte", {}});
    r.ok = r.activeWorld && r.path >= 0 && r.cloud >= 0 && r.npcs && r.shimmered && r.savesAndLoads &&
           r.townManager && r.canSpawn && r.prioritized && r.isTownPet && r.active >= 0 && r.type >= 0 && r.townNPC >= 0 && r.position >= 0 &&
           r.homeless >= 0 && r.homeX >= 0 && r.homeY >= 0 && r.variation >= 0 && r.givenName >= 0 &&
           r.setDefaults && r.setGivenName && r.hasRoom && r.kickOut && r.setRoom && r.byteCls;
    return r.ok;
}

template <typename T>
T& at(Il2CppObject* obj, int32_t offset) {
    return *reinterpret_cast<T*>(reinterpret_cast<uint8_t*>(obj) + offset);
}

template <typename T>
T readStatic(FieldInfo* f) {
    T v{};
    il2cpp::api().field_static_get_value(f, &v);
    return v;
}

std::string toUtf8(Il2CppString* s) {
    std::string out;
    if (!s) return out;
    for (int32_t i = 0; i < s->length; ++i) {
        const char32_t c = s->chars[i];
        if (c == '\t' || c == '\n' || c == '\r') { out += ' '; continue; }
        if (c < 0x80) out += static_cast<char>(c);
        else if (c < 0x800) { out += static_cast<char>(0xC0 | (c >> 6)); out += static_cast<char>(0x80 | (c & 0x3F)); }
        else {
            out += static_cast<char>(0xE0 | (c >> 12));
            out += static_cast<char>(0x80 | ((c >> 6) & 0x3F));
            out += static_cast<char>(0x80 | (c & 0x3F));
        }
    }
    return out;
}

std::string activeWorldPath() {
    Il2CppObject* data = readStatic<Il2CppObject*>(g_refs.activeWorld);
    if (!data || at<uint8_t>(data, g_refs.cloud)) return {};
    return toUtf8(at<Il2CppString*>(data, g_refs.path));
}

std::string keyOf(int type) {
    for (const ModNpcInfo& n : modNpcs()) {
        if (n.type == type) return n.mod + "/" + n.name;
    }
    return {};
}

int typeOf(const std::string& key) {
    const size_t slash = key.find('/');
    if (slash == std::string::npos) return -1;
    return modNpcTypeByName(key.substr(0, slash), key.substr(slash + 1));
}

std::vector<std::string> split(const std::string& s) {
    std::vector<std::string> cols;
    size_t start = 0;
    for (size_t tab; (tab = s.find('\t', start)) != std::string::npos; start = tab + 1) {
        cols.push_back(s.substr(start, tab - start));
    }
    cols.push_back(s.substr(start));
    return cols;
}

std::vector<std::string> readLines(const std::string& path) {
    std::vector<std::string> out;
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return out;
    std::string all;
    char chunk[4096];
    for (size_t got; (got = std::fread(chunk, 1, sizeof(chunk), f)) > 0;) {
        all.append(chunk, got);
        if (all.size() > 4 * 1024 * 1024) {
            BL_ERROR("mod town NPCs: %s is too large; ignored and kept as .bak", path.c_str());
            std::fclose(f);
            std::rename(path.c_str(), (path + ".bak").c_str());
            return out;
        }
    }
    std::fclose(f);
    bool header = false;
    for (size_t start = 0; start < all.size();) {
        size_t end = all.find('\n', start);
        if (end == std::string::npos) end = all.size();
        std::string s = all.substr(start, end - start);
        start = end + 1;
        while (!s.empty() && s.back() == '\r') s.pop_back();
        if (!header) {
            header = true;
            if (s != kHeader) {
                BL_ERROR("mod town NPCs: %s has an unknown header; kept as .bak, not overwritten", path.c_str());
                std::rename(path.c_str(), (path + ".bak").c_str());
                return {};
            }
            continue;
        }
        if (!s.empty()) out.push_back(s);
    }
    return out;
}

void writeLines(const std::string& path, const std::vector<std::string>& lines) {
    if (lines.empty()) {
        std::remove(path.c_str());
        return;
    }
    const std::string tmp = path + ".tmp" + std::to_string(static_cast<long>(::getpid()));
    FILE* f = std::fopen(tmp.c_str(), "wb");
    if (!f) {
        BL_ERROR("mod town NPCs: could not write %s", tmp.c_str());
        return;
    }
    bool ok = std::fprintf(f, "%s\n", kHeader) >= 0;
    for (const std::string& l : lines) ok = ok && std::fprintf(f, "%s\n", l.c_str()) >= 0;
    ok = ok && std::fflush(f) == 0 && ::fsync(::fileno(f)) == 0;
    ok = std::fclose(f) == 0 && ok;
    if (!ok || std::rename(tmp.c_str(), path.c_str()) != 0) {
        BL_ERROR("mod town NPCs: failed to save %s", path.c_str());
        std::remove(tmp.c_str());
        return;
    }
    const size_t slash = path.find_last_of('/');
    if (slash != std::string::npos) {
        const int dir = ::open(path.substr(0, slash).c_str(), O_RDONLY);
        if (dir >= 0) { ::fsync(dir); ::close(dir); }
    }
}

std::string managedData(Il2CppObject* n) {
    std::string data;
    if (g_save && !g_save(n, &data)) data.clear();
    for (char& c : data) {
        if (c == '\t' || c == '\n' || c == '\r') c = ' ';
    }
    return data;
}

std::string savedColumns(const Refs& r, Il2CppObject* n) {
    char buf[128];
    std::snprintf(buf, sizeof(buf), "%.2f\t%.2f\t%d\t%d\t%d\t%d", at<float>(n, r.position),
                  at<float>(n, r.position + 4), at<uint8_t>(n, r.homeless) ? 1 : 0, at<int32_t>(n, r.homeX),
                  at<int32_t>(n, r.homeY), at<int32_t>(n, r.variation));
    return std::string(buf) + "\t" + toUtf8(at<Il2CppString*>(n, r.givenName));
}

// takes the mod NPCs out of what SaveNPCs wrote; false: unknown layout
bool withoutModNpcs(const std::string& in, std::string& out) {
    size_t at = 0;
    bool ok = true;
    auto skip = [&](size_t size) {
        ok = ok && size <= in.size() - at;
        if (ok) at += size;
        return ok;
    };
    auto number = [&] {
        int32_t value = 0;
        if (skip(sizeof(value))) std::memcpy(&value, in.data() + at - sizeof(value), sizeof(value));
        return value;
    };
    auto byte = [&] { return skip(1) ? static_cast<uint8_t>(in[at - 1]) : uint8_t{0}; };

    int32_t shimmered = 0;
    out.assign(sizeof(shimmered), '\0');
    for (int32_t left = number(); ok && left > 0; --left) {
        if (isModNpc(number())) continue;
        out.append(in, at - sizeof(int32_t), sizeof(int32_t));
        ++shimmered;
    }
    std::memcpy(out.data(), &shimmered, sizeof(shimmered));

    for (const bool town : {true, false}) {
        for (size_t start = at; byte(); start = at) {
            const int32_t type = number();
            if (town) {
                size_t name = 0;
                uint8_t part = 0;
                for (int shift = 0; shift < 35; shift += 7) {
                    part = byte();
                    name |= static_cast<size_t>(part & 0x7F) << shift;
                    if (!(part & 0x80)) break;
                }
                skip(name + 17);               // position, homeless, home
                skip((byte() & 1) ? 5 : 1);    // variation, homelessDespawn
            } else {
                skip(8);                       // position
            }
            if (ok && !isModNpc(type)) out.append(in, start, at - start);
        }
        out += '\0';
    }
    out.append(in, at, std::string::npos);
    return ok;
}

// direct call: a game exception aborts the save, as in the game's own code
template <typename R, typename... A>
R callStream(Il2CppObject* stream, const char* name, A... args) {
    auto& a = il2cpp::api();
    const MethodInfo* m = a.class_get_method_from_name(a.object_get_class(stream), name, sizeof...(A));
    return reinterpret_cast<R (*)(Il2CppObject*, A..., const MethodInfo*)>(il2cpp::methodPointer(m))(stream, args..., m);
}

bool uniqueTownType(int type, Il2CppArray* pets) {
    if (type <= 0 || type == kTravellingMerchant || type == kOldMan) return false;
    if (pets && static_cast<uintptr_t>(type) < pets->length &&
        static_cast<uint8_t*>(arrayData(pets))[type]) return false;
    return true;
}

int townScore(const Refs& r, Il2CppObject* n, int index, bool roomMatch) {
    int score = roomMatch ? 100 : 0;
    if (!at<uint8_t>(n, r.homeless)) score += 50;
    Il2CppString* name = at<Il2CppString*>(n, r.givenName);
    if (name && name->length > 0) score += 10;
    return score * 1000 - index;
}

void dedupeTownNpcs(const char* when) {
    const Refs& r = g_refs;
    if (!r.isTownPet) return;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    Il2CppArray* pets = readStatic<Il2CppArray*>(r.isTownPet);
    if (!npcs || !pets) return;
    int seen[256];
    int seenCount = 0;
    bool duplicate = false;
    for (uintptr_t i = 0; i < npcs->length && !duplicate; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active) || !at<uint8_t>(n, r.townNPC)) continue;
        const int type = at<int32_t>(n, r.type);
        if (!uniqueTownType(type, pets)) continue;
        for (int j = 0; j < seenCount; ++j) duplicate = duplicate || seen[j] == type;
        if (!duplicate && seenCount < 256) seen[seenCount++] = type;
        else if (!duplicate) duplicate = true;
    }
    if (!duplicate) return;
    struct Candidate { Il2CppObject* npc; int index; int score; };
    std::map<int, std::vector<Candidate>> byType;
    for (uintptr_t i = 0; i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active) || !at<uint8_t>(n, r.townNPC)) continue;
        const int type = at<int32_t>(n, r.type);
        if (uniqueTownType(type, pets)) byType[type].push_back({n, static_cast<int>(i), 0});
    }
    Il2CppObject* rooms = r.townManager ? readStatic<Il2CppObject*>(r.townManager) : nullptr;
    for (auto& [type, group] : byType) {
        if (group.size() < 2) continue;
        Point room{};
        bool hasRoom = false;
        if (rooms && r.hasRoom) {
            auto fn = reinterpret_cast<bool (*)(Il2CppObject*, int32_t, Point*, const MethodInfo*)>(
                *reinterpret_cast<void* const*>(r.hasRoom));
            hasRoom = fn(rooms, type, &room, r.hasRoom);
        }
        Candidate* keep = nullptr;
        for (Candidate& c : group) {
            const bool match = hasRoom && !at<uint8_t>(c.npc, r.homeless) &&
                               at<int32_t>(c.npc, r.homeX) == room.x && at<int32_t>(c.npc, r.homeY) == room.y;
            c.score = townScore(r, c.npc, c.index, match);
            if (!keep || c.score > keep->score) keep = &c;
        }
        for (Candidate& c : group) {
            if (&c == keep) continue;
            Il2CppString* keepName = at<Il2CppString*>(keep->npc, r.givenName);
            Il2CppString* extraName = at<Il2CppString*>(c.npc, r.givenName);
            if ((!keepName || keepName->length == 0) && extraName && extraName->length > 0)
                at<Il2CppString*>(keep->npc, r.givenName) = extraName;
            if (at<uint8_t>(keep->npc, r.homeless) && !at<uint8_t>(c.npc, r.homeless)) {
                at<uint8_t>(keep->npc, r.homeless) = 0;
                at<int32_t>(keep->npc, r.homeX) = at<int32_t>(c.npc, r.homeX);
                at<int32_t>(keep->npc, r.homeY) = at<int32_t>(c.npc, r.homeY);
            }
            at<uint8_t>(c.npc, r.active) = 0;
            const std::string key = keyOf(type);
            BL_WARN("town NPC dedupe (%s): type %d%s%s kept slot %d, removed duplicate slot %d",
                    when, type, key.empty() ? "" : " ", key.c_str(), keep->index, c.index);
        }
    }
}

struct Pending { std::string path; std::vector<std::string> lines; };
Pending g_pending;

using SaveNpcsFn = int32_t (*)(Il2CppObject*, const MethodInfo*);
SaveNpcsFn g_origSaveNpcs = nullptr;

// save thread: never hide a live mod NPC, w/o townNPC the game despawns it if far
int32_t hkSaveNpcs(Il2CppObject* writer, const MethodInfo* m) {
    if (!g_ready) return g_origSaveNpcs(writer, m);
    {
        std::lock_guard<std::mutex> l(g_mx);
        g_pending = {};
    }
    dedupeTownNpcs("save");
    const Refs& r = g_refs;
    std::vector<std::string> lines;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    Il2CppArray* sets = readStatic<Il2CppArray*>(r.savesAndLoads);
    Il2CppArray* shimmer = readStatic<Il2CppArray*>(r.shimmered);
    for (uintptr_t i = 0; npcs && i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active)) continue;
        const int type = at<int32_t>(n, r.type);
        const bool saves = sets && static_cast<uintptr_t>(type) < sets->length &&
                           static_cast<uint8_t*>(arrayData(sets))[type];
        if (!isModNpc(type)) {
            if (!g_needs) continue;
            const bool inWorld = saves || (at<uint8_t>(n, r.townNPC) && type != kTravellingMerchant);
            if (inWorld) {
                const std::string data = managedData(n);
                if (data.empty()) continue;
                char buf[64];
                std::snprintf(buf, sizeof(buf), "%d\t%.2f\t%.2f", type, at<float>(n, r.position), at<float>(n, r.position + 4));
                lines.push_back("gdata\t" + std::string(buf) + "\t" + data);
            } else if (g_needs(n)) {
                lines.push_back("vnpc\t" + std::to_string(type) + "\t" + savedColumns(r, n) + "\t" + managedData(n));
            }
            continue;
        }
        if (!at<uint8_t>(n, r.townNPC) && !saves && !(g_needs && g_needs(n))) continue;
        const std::string key = keyOf(type);
        if (key.empty()) continue;
        lines.push_back("npc\t" + key + "\t" + savedColumns(r, n) + "\t" + managedData(n) + "\t" + (at<uint8_t>(n, r.townNPC) ? "1" : "0"));
    }
    for (int type = kVanillaNpcCount; shimmer && type < static_cast<int>(shimmer->length); ++type) {
        if (!static_cast<uint8_t*>(arrayData(shimmer))[type]) continue;
        const std::string key = keyOf(type);
        if (!key.empty()) lines.push_back("shimmer\t" + key);
    }

    Il2CppObject* stream = callStream<Il2CppObject*>(writer, "get_BaseStream");
    const int64_t start = callStream<int64_t>(stream, "get_Position");
    int32_t result = g_origSaveNpcs(writer, m);
    const int32_t size = static_cast<int32_t>(callStream<int64_t>(stream, "get_Position") - start);
    Il2CppArray* bytes = il2cpp::api().array_new(r.byteCls, static_cast<uintptr_t>(size));
    callStream<void>(stream, "set_Position", start);
    callStream<int32_t>(stream, "Read", bytes, int32_t{0}, size);
    const std::string written(static_cast<const char*>(arrayData(bytes)), static_cast<size_t>(size));
    std::string kept;
    if (!withoutModNpcs(written, kept)) {
        BL_ERROR("mod town NPCs: unknown NPC section in the .wld (%d bytes); left as the game wrote it", size);
    } else if (kept.size() < written.size()) {
        std::memcpy(arrayData(bytes), kept.data(), kept.size());
        callStream<void>(stream, "SetLength", start);
        callStream<void>(stream, "Write", bytes, int32_t{0}, static_cast<int32_t>(kept.size()));
        result = static_cast<int32_t>(start + static_cast<int64_t>(kept.size()));
    }
    {
        std::lock_guard<std::mutex> l(g_mx);
        g_pending = {activeWorldPath(), std::move(lines)};
    }
    return result;
}

using RoomsSaveFn = void (*)(Il2CppObject*, Il2CppObject*, const MethodInfo*);
RoomsSaveFn g_origRoomsSave = nullptr;

void hkRoomsSave(Il2CppObject* self, Il2CppObject* writer, const MethodInfo* m) {
    if (!g_ready) { g_origRoomsSave(self, writer, m); return; }
    const Refs& r = g_refs;
    std::vector<std::pair<int, Point>> rooms;
    for (const ModNpcInfo& n : modNpcs()) {
        Point p{};
        int32_t type = n.type;
        auto hasRoom = reinterpret_cast<bool (*)(Il2CppObject*, int32_t, Point*, const MethodInfo*)>(
            *reinterpret_cast<void* const*>(r.hasRoom));
        if (!hasRoom(self, type, &p, r.hasRoom)) continue;
        rooms.push_back({type, p});
        auto kick = reinterpret_cast<void (*)(Il2CppObject*, int32_t, const MethodInfo*)>(
            *reinterpret_cast<void* const*>(r.kickOut));
        for (int guard = 0; guard < 16; ++guard) {
            kick(self, type, r.kickOut);
            Point again{};
            if (!hasRoom(self, type, &again, r.hasRoom)) break;
            if (guard == 15) BL_WARN("town NPC rooms: type %d still has a room after 16 kick-outs", type);
            else BL_WARN("town NPC rooms: duplicate room entry for type %d removed before save", type);
        }
    }
    auto setRoom = reinterpret_cast<void (*)(Il2CppObject*, int32_t, int32_t, int32_t, const MethodInfo*)>(
        *reinterpret_cast<void* const*>(r.setRoom));
    g_origRoomsSave(self, writer, m);
    for (const auto& [type, p] : rooms) setRoom(self, type, p.x, p.y, r.setRoom);

    const std::string path = activeWorldPath();
    std::vector<std::string> lines;
    {
        std::lock_guard<std::mutex> l(g_mx);
        if (!g_pending.lines.empty() && g_pending.path != path) {
            BL_WARN("mod town NPCs: pending save for another world discarded, not written here");
        } else {
            lines = std::move(g_pending.lines);
        }
        g_pending = {};
    }
    if (path.empty()) {
        if (!lines.empty())
            BL_WARN("mod town NPCs: cloud world, %zu companion line(s) not persisted", lines.size());
        return;
    }
    for (const auto& [type, p] : rooms) {
        const std::string key = keyOf(type);
        if (!key.empty()) lines.push_back("room\t" + key + "\t" + std::to_string(p.x) + "\t" + std::to_string(p.y));
    }
    {
        std::lock_guard<std::mutex> l(g_mx);
        auto it = g_kept.find(path);
        if (it != g_kept.end()) {
            for (const std::string& line : it->second) {
                const std::vector<std::string> c = split(line);
                bool generatedRoom = false;
                if (c.size() >= 2 && c[0] == "room")
                    for (const std::string& l : lines) {
                        const std::vector<std::string> g = split(l);
                        generatedRoom = generatedRoom || (g.size() >= 2 && g[0] == "room" && g[1] == c[1]);
                    }
                if (!generatedRoom) lines.push_back(line);
            }
        } else {
            for (const std::string& line : readLines(path + kSuffix)) {
                const std::vector<std::string> c = split(line);
                if (c.size() >= 2 && (c[0] == "npc" || c[0] == "room" || c[0] == "shimmer") && typeOf(c[1]) < 0)
                    lines.push_back(line);
            }
        }
    }
    writeLines(path + kSuffix, lines);
    if (!lines.empty()) {
        BL_INFO("mod town NPCs: world saved with no mod town NPC in the .wld; %zu line(s) in %s",
                lines.size(), (path + kSuffix).c_str());
    }
}

using LoadNpcsFn = void (*)(Il2CppObject*, const MethodInfo*);
LoadNpcsFn g_origLoadNpcs = nullptr;

Il2CppObject* freeNpc() {
    const Refs& r = g_refs;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    for (uintptr_t i = 0; npcs && i + 1 < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (n && !at<uint8_t>(n, r.active)) return n;
    }
    return nullptr;
}

Il2CppObject* activeOfType(int type) {
    const Refs& r = g_refs;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    for (uintptr_t i = 0; npcs && i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (n && at<uint8_t>(n, r.active) && at<int32_t>(n, r.type) == type) return n;
    }
    return nullptr;
}

Il2CppObject* restoreNpc(const SavedNpc& s, int type, bool* restored = nullptr, bool allowRepeat = false) {
    if (restored) *restored = false;
    const Refs& r = g_refs;
    if (!allowRepeat) {
        if (Il2CppObject* existing = activeOfType(type)) {
            BL_WARN("mod NPC save: %s already active in the world; companion copy skipped", s.key.c_str());
            return existing;
        }
    }
    auto& a = il2cpp::api();
    Il2CppObject* n = freeNpc();
    if (!n) {
        BL_ERROR("mod NPC save: no free slot in Main.npc for %s", s.key.c_str());
        return nullptr;
    }
    int32_t t = type;
    alignas(8) uint8_t spawnParams[32] = {};
    void* args[2] = {&t, spawnParams};
    Il2CppObject* exc = nullptr;
    a.runtime_invoke(r.setDefaults, n, args, &exc);
    if (exc) {
        BL_ERROR("mod NPC save: SetDefaults of %s threw", s.key.c_str());
        return nullptr;
    }
    at<float>(n, r.position) = s.x;
    at<float>(n, r.position + 4) = s.y;
    at<uint8_t>(n, r.homeless) = s.homeless ? 1 : 0;
    at<int32_t>(n, r.homeX) = s.homeX;
    at<int32_t>(n, r.homeY) = s.homeY;
    at<int32_t>(n, r.variation) = s.variation;
    at<uint8_t>(n, r.active) = 1;
    Il2CppString* name = a.string_new(s.name.c_str());
    void* nameArg[1] = {name};
    exc = nullptr;
    a.runtime_invoke(r.setGivenName, n, nameArg, &exc);
    if (exc) BL_WARN("mod NPC save: SetGivenName of %s threw; NPC kept without the saved name", s.key.c_str());
    if (restored) *restored = true;
    return n;
}

bool parseFloat(const std::string& v, float& out) {
    char* end = nullptr;
    out = std::strtof(v.c_str(), &end);
    return end != v.c_str() && *end == '\0' && std::isfinite(out) && std::fabs(out) < 1e7f;
}
bool parseInt(const std::string& v, int& out, int lo, int hi) {
    char* end = nullptr;
    const long n = std::strtol(v.c_str(), &end, 10);
    if (end == v.c_str() || *end != '\0' || n < lo || n > hi) return false;
    out = static_cast<int>(n);
    return true;
}
bool parseSaved(const std::vector<std::string>& c, SavedNpc& s) {
    s.key = c[1];
    return parseFloat(c[2], s.x) && parseFloat(c[3], s.y) && parseInt(c[4], s.homeless, 0, 1) &&
           parseInt(c[5], s.homeX, -100, 20000) && parseInt(c[6], s.homeY, -100, 20000) &&
           parseInt(c[7], s.variation, 0, 255) && (s.name = c[8], s.name.size() <= 128);
}

void loadData(Il2CppObject* n, const std::vector<std::string>& c, size_t column) {
    if (n && g_load && c.size() > column && !c[column].empty()) g_load(n, c[column].c_str());
}

Il2CppObject* vanillaAt(int type, float x, float y, std::vector<Il2CppObject*>& used) {
    const Refs& r = g_refs;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    for (uintptr_t i = 0; npcs && i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active) || at<int32_t>(n, r.type) != type) continue;
        if (std::fabs(at<float>(n, r.position) - x) > 1 || std::fabs(at<float>(n, r.position + 4) - y) > 1) continue;
        if (std::find(used.begin(), used.end(), n) != used.end()) continue;
        used.push_back(n);
        return n;
    }
    return nullptr;
}

void hkLoadNpcs(Il2CppObject* reader, const MethodInfo* m) {
    g_origLoadNpcs(reader, m);
    if (!g_ready) return;
    const std::string path = activeWorldPath();
    if (path.empty()) {
        BL_WARN("mod town NPCs: cloud world, companion file not loaded");
        return;
    }
    std::vector<std::string> kept;
    std::vector<std::string> seen;
    int restored = 0, invalid = 0;
    Il2CppArray* shimmer = readStatic<Il2CppArray*>(g_refs.shimmered);
    std::vector<Il2CppObject*> used;
    for (const std::string& line : readLines(path + kSuffix)) {
        const std::vector<std::string> c = split(line);
        if (c.size() < 2) { ++invalid; kept.push_back(line); continue; }
        const std::string id = c[0] + "\t" + c[1];
        const bool repeatable = c[0] == "vnpc" || (c[0] == "npc" && c.size() >= 11 && c[10] == "0");
        if (!repeatable && (c[0] == "npc" || c[0] == "room" || c[0] == "shimmer") &&
            std::find(seen.begin(), seen.end(), id) != seen.end()) {
            BL_WARN("mod town NPCs: duplicate companion line %s %s skipped", c[0].c_str(), c[1].c_str());
            continue;
        }
        seen.push_back(id);
        if (c[0] == "gdata" || c[0] == "vnpc") {
            int vanilla = -1;
            float gdataX = 0, gdataY = 0;
            if (!parseInt(c[1], vanilla, 1, kVanillaNpcCount - 1)) { ++invalid; kept.push_back(line); continue; }
            if (c[0] == "gdata" && c.size() >= 5 && parseFloat(c[2], gdataX) && parseFloat(c[3], gdataY)) {
                if (!g_load) kept.push_back(line);
                else loadData(vanillaAt(vanilla, gdataX, gdataY, used), c, 4);
            } else if (c[0] == "vnpc" && c.size() >= 9) {
                SavedNpc saved;
                if (!parseSaved(c, saved)) { ++invalid; kept.push_back(line); continue; }
                bool restoredNew = false;
                Il2CppObject* n = restoreNpc(saved, vanilla, &restoredNew, true);
                if (!n) kept.push_back(line);
                else if (restoredNew) { loadData(n, c, 9); ++restored; }
            } else { ++invalid; kept.push_back(line); }
            continue;
        }
        const int type = typeOf(c[1]);
        if (type < 0) {
            kept.push_back(line);
            continue;
        }
        if (c[0] == "npc" && c.size() >= 9) {
            SavedNpc saved;
            if (!parseSaved(c, saved)) { ++invalid; kept.push_back(line); continue; }
            bool restoredNew = false;
            Il2CppObject* n = restoreNpc(saved, type, &restoredNew, c.size() >= 11 && c[10] == "0");
            if (!n) kept.push_back(line);
            else if (restoredNew) { loadData(n, c, 9); ++restored; }
        } else if (c[0] == "shimmer" && shimmer && static_cast<uintptr_t>(type) < shimmer->length) {
            static_cast<uint8_t*>(arrayData(shimmer))[type] = 1;
        } else if (c[0] == "room") {
            kept.push_back(line);
        } else { ++invalid; kept.push_back(line); }
    }
    if (invalid > 0) BL_WARN("mod town NPCs: %d invalid companion line(s) kept, not applied", invalid);
    dedupeTownNpcs("load");
    std::lock_guard<std::mutex> l(g_mx);
    g_kept[path] = kept;
    if (restored > 0) BL_INFO("mod town NPCs: %d restored from the companion file", restored);
}

using RoomsLoadFn = void (*)(Il2CppObject*, Il2CppObject*, const MethodInfo*);
RoomsLoadFn g_origRoomsLoad = nullptr;

void hkRoomsLoad(Il2CppObject* self, Il2CppObject* reader, const MethodInfo* m) {
    g_origRoomsLoad(self, reader, m);
    if (!g_ready) return;
    dedupeTownNpcs("rooms-load");
    const Refs& r = g_refs;
    const std::string path = activeWorldPath();
    if (path.empty()) return;
    auto setRoom = reinterpret_cast<void (*)(Il2CppObject*, int32_t, int32_t, int32_t, const MethodInfo*)>(
        *reinterpret_cast<void* const*>(r.setRoom));
    std::vector<std::string> lines;
    {
        std::lock_guard<std::mutex> l(g_mx);
        auto it = g_kept.find(path);
        if (it == g_kept.end()) return;
        lines = it->second;
    }
    std::vector<std::string> still;
    std::vector<int> roomTypes;
    for (const std::string& line : lines) {
        const std::vector<std::string> c = split(line);
        const int type = c.size() >= 4 && c[0] == "room" ? typeOf(c[1]) : -1;
        int x = 0, y = 0;
        if (type < 0 || !parseInt(c[2], x, -100, 20000) || !parseInt(c[3], y, -100, 20000) ||
            std::find(roomTypes.begin(), roomTypes.end(), type) != roomTypes.end()) {
            if (type >= 0) BL_WARN("town NPC rooms: invalid or duplicate room line for %s kept, not applied", c[1].c_str());
            still.push_back(line);
            continue;
        }
        roomTypes.push_back(type);
        setRoom(self, type, x, y, r.setRoom);
    }
    {
        std::lock_guard<std::mutex> l(g_mx);
        g_kept[path] = still;
    }
    dedupeTownNpcs("rooms-load");
}

}

void setManagedNpcData(ManagedNpcNeeds needs, ManagedNpcSave save, ManagedNpcLoad load) {
    g_needs = needs;
    g_save = save;
    g_load = load;
}

using SpawnTownFn = void (*)(const MethodInfo*);
SpawnTownFn g_origSpawnTown = nullptr;

void hkSpawnTown(const MethodInfo* m) {
    g_origSpawnTown(m);
    if (!g_ready) return;
    dedupeTownNpcs("spawn-check");
    const Refs& r = g_refs;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    Il2CppArray* can = r.canSpawn ? readStatic<Il2CppArray*>(r.canSpawn) : nullptr;
    int32_t prioritized = 0;
    if (r.prioritized) il2cpp::api().field_static_get_value(r.prioritized, &prioritized);
    for (uintptr_t i = 0; npcs && i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active) || !at<uint8_t>(n, r.townNPC)) continue;
        const int type = at<int32_t>(n, r.type);
        if (can && type >= kVanillaNpcCount && static_cast<uintptr_t>(type) < can->length &&
            static_cast<uint8_t*>(arrayData(can))[type]) {
            static_cast<uint8_t*>(arrayData(can))[type] = 0;
            static std::vector<int> warned;
            if (std::find(warned.begin(), warned.end(), type) == warned.end()) {
                warned.push_back(type);
                BL_WARN("town NPC spawn: mod type %d already active; canSpawn cleared", type);
            }
        }
        if (type == prioritized && prioritized != 0) {
            prioritized = 0;
            if (r.prioritized) il2cpp::api().field_static_set_value(r.prioritized, &prioritized);
            BL_WARN("town NPC spawn: prioritized type %d already active; priority cleared", type);
        }
    }
}

void installModNpcSave() {
    if (g_installTried) return;
    g_installTried = true;
    Il2CppClass* worldFile = il2cpp::findClass({"Terraria.IO", "WorldFile", {}});
    Il2CppClass* rooms = il2cpp::findClass({"Terraria.GameContent", "TownRoomManager", {}});
    Il2CppClass* mainCls = il2cpp::findClass({"Terraria", "Main", {}});
    auto& a = il2cpp::api();
    const MethodInfo* save = worldFile ? a.class_get_method_from_name(worldFile, "SaveNPCs", 1) : nullptr;
    const MethodInfo* load = worldFile ? a.class_get_method_from_name(worldFile, "LoadNPCs", 1) : nullptr;
    const MethodInfo* roomsSave = rooms ? a.class_get_method_from_name(rooms, "Save", 1) : nullptr;
    const MethodInfo* roomsLoad = rooms ? a.class_get_method_from_name(rooms, "Load", 1) : nullptr;
    const MethodInfo* spawnTown = mainCls ? a.class_get_method_from_name(mainCls, "UpdateTime_SpawnTownNPCs", 0) : nullptr;
    if (!resolve() || !save || !load || !roomsSave || !roomsLoad || !spawnTown) {
        BL_ERROR("mod town NPCs: save hooks not installed (missing method or field); no partial hook");
        return;
    }
    struct Step { const char* name; const MethodInfo* method; void* hook; void** orig; };
    Step steps[] = {
        {"SaveNPCs", save, reinterpret_cast<void*>(hkSaveNpcs), reinterpret_cast<void**>(&g_origSaveNpcs)},
        {"LoadNPCs", load, reinterpret_cast<void*>(hkLoadNpcs), reinterpret_cast<void**>(&g_origLoadNpcs)},
        {"TownRoomManager.Save", roomsSave, reinterpret_cast<void*>(hkRoomsSave), reinterpret_cast<void**>(&g_origRoomsSave)},
        {"TownRoomManager.Load", roomsLoad, reinterpret_cast<void*>(hkRoomsLoad), reinterpret_cast<void**>(&g_origRoomsLoad)},
        {"UpdateTime_SpawnTownNPCs", spawnTown, reinterpret_cast<void*>(hkSpawnTown), reinterpret_cast<void**>(&g_origSpawnTown)},
    };
    for (const Step& step : steps) {
        if (!hook::install(step.method, step.hook, step.orig)) {
            BL_ERROR("mod town NPCs: hook %s failed; installed hooks stay passthrough, nothing hidden or written", step.name);
            return;
        }
    }
    g_ready = true;
    BL_DEBUG("mod town NPCs: world save ready (%s)", kSuffix);
}

}
