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
#include <utility>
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

struct Point { int32_t x, y; };

struct Refs {
    bool ok = false;
    FieldInfo* activeWorld = nullptr;
    int32_t path = -1, cloud = -1;
    FieldInfo* npcs = nullptr;
    FieldInfo* shimmered = nullptr;
    FieldInfo* savesAndLoads = nullptr;
    FieldInfo* townManager = nullptr;
    FieldInfo* isTownPet = nullptr;
    FieldInfo* netMode = nullptr;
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
    r.isTownPet = findField(sets, "IsTownPet");
    r.netMode = findField(main, "netMode");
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
           r.townManager && r.active >= 0 && r.type >= 0 && r.townNPC >= 0 && r.position >= 0 &&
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
    // no size cap: a mod may save a lot per NPC
    for (size_t got; (got = std::fread(chunk, 1, sizeof(chunk), f)) > 0;) all.append(chunk, got);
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
    // fixed name: next save reuses it if the game dies mid-write
    const std::string tmp = path + ".tmp";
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

bool uniqueVanillaTownType(int type, Il2CppArray* pets) {
    if (type <= 0 || type >= kVanillaNpcCount || type == kTravellingMerchant || type == kOldMan) return false;
    if (pets && static_cast<uintptr_t>(type) < pets->length &&
        static_cast<uint8_t*>(arrayData(pets))[type]) return false;
    return true;
}

int townScore(const Refs& r, Il2CppObject* n, int index) {
    int score = 0;
    if (!at<uint8_t>(n, r.homeless)) score += 50;
    Il2CppString* name = at<Il2CppString*>(n, r.givenName);
    if (name && name->length > 0) score += 10;
    return score * 1000 - index;
}

void dedupeVanillaTownNpcsOnLoad() {
    const Refs& r = g_refs;
    if (!r.isTownPet || !r.netMode) {
        BL_WARN("town NPC dedupe (load): skipped, %s reference not resolved", r.isTownPet ? "netMode" : "IsTownPet");
        return;
    }
    const int netMode = readStatic<int32_t>(r.netMode);
    if (netMode == 1) return;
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
        if (!uniqueVanillaTownType(type, pets)) continue;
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
        if (uniqueVanillaTownType(type, pets)) byType[type].push_back({n, static_cast<int>(i), 0});
    }
    for (auto& [type, group] : byType) {
        if (group.size() < 2) continue;
        Candidate* keep = nullptr;
        for (Candidate& c : group) {
            c.score = townScore(r, c.npc, c.index);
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
            BL_WARN("town NPC dedupe (load): vanilla type %d kept slot %d, removed duplicate slot %d",
                    type, keep->index, c.index);
        }
    }
}

bool companionEligible(const Refs& r, Il2CppObject* n, int type, Il2CppArray* sets) {
    const bool saves = sets && type >= 0 && static_cast<uintptr_t>(type) < sets->length &&
                       static_cast<uint8_t*>(arrayData(sets))[type];
    return at<uint8_t>(n, r.townNPC) || saves || (g_needs && g_needs(n));
}

struct Pending { std::string path; std::vector<std::string> lines; };
Pending g_pending;

using SaveNpcsFn = int32_t (*)(Il2CppObject*, const MethodInfo*);
SaveNpcsFn g_origSaveNpcs = nullptr;

std::vector<std::string> companionNpcLines() {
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
        if (!companionEligible(r, n, type, sets)) continue;
        const std::string key = keyOf(type);
        if (key.empty()) continue;
        lines.push_back("npc\t" + key + "\t" + savedColumns(r, n) + "\t" + managedData(n));
    }
    for (int type = kVanillaNpcCount; shimmer && type < static_cast<int>(shimmer->length); ++type) {
        if (!static_cast<uint8_t*>(arrayData(shimmer))[type]) continue;
        const std::string key = keyOf(type);
        if (!key.empty()) lines.push_back("shimmer\t" + key);
    }
    return lines;
}

int32_t saveNpcsWithoutMods(Il2CppObject* writer, const MethodInfo* m) {
    Il2CppObject* stream = callStream<Il2CppObject*>(writer, "get_BaseStream");
    const int64_t start = callStream<int64_t>(stream, "get_Position");
    const int32_t end = g_origSaveNpcs(writer, m);
    const int32_t size = static_cast<int32_t>(callStream<int64_t>(stream, "get_Position") - start);
    Il2CppArray* bytes = il2cpp::api().array_new(g_refs.byteCls, static_cast<uintptr_t>(size));
    callStream<void>(stream, "set_Position", start);
    callStream<int32_t>(stream, "Read", bytes, int32_t{0}, size);
    const std::string written(static_cast<const char*>(arrayData(bytes)), static_cast<size_t>(size));
    std::string kept;
    if (!withoutModNpcs(written, kept)) {
        BL_ERROR("mod town NPCs: unknown NPC section in the .wld (%d bytes); left as the game wrote it", size);
        return end;
    }
    if (kept.size() >= written.size()) return end;
    std::memcpy(arrayData(bytes), kept.data(), kept.size());
    callStream<void>(stream, "SetLength", start);
    callStream<void>(stream, "Write", bytes, int32_t{0}, static_cast<int32_t>(kept.size()));
    return static_cast<int32_t>(start + static_cast<int64_t>(kept.size()));
}

// save thread: never hide a live mod NPC, w/o townNPC the game despawns it if far
int32_t hkSaveNpcs(Il2CppObject* writer, const MethodInfo* m) {
    {
        std::lock_guard<std::mutex> l(g_mx);
        g_pending = {};
    }
    // path before the NPCs: a world switch from here on shows up in hkRoomsSave
    const std::string path = activeWorldPath();
    std::vector<std::string> lines = companionNpcLines();
    const int32_t end = saveNpcsWithoutMods(writer, m);
    std::lock_guard<std::mutex> l(g_mx);
    g_pending = {path, std::move(lines)};
    return end;
}

using RoomsSaveFn = void (*)(Il2CppObject*, Il2CppObject*, const MethodInfo*);
RoomsSaveFn g_origRoomsSave = nullptr;

using ModRooms = std::vector<std::pair<int, Point>>;

void setRoom(Il2CppObject* manager, int type, int x, int y) {
    const MethodInfo* m = g_refs.setRoom;
    reinterpret_cast<void (*)(Il2CppObject*, int32_t, int32_t, int32_t, const MethodInfo*)>(
        *reinterpret_cast<void* const*>(m))(manager, type, x, y, m);
}

ModRooms takeModRooms(Il2CppObject* manager) {
    const Refs& r = g_refs;
    auto hasRoom = reinterpret_cast<bool (*)(Il2CppObject*, int32_t, Point*, const MethodInfo*)>(
        *reinterpret_cast<void* const*>(r.hasRoom));
    auto kickOut = reinterpret_cast<void (*)(Il2CppObject*, int32_t, const MethodInfo*)>(
        *reinterpret_cast<void* const*>(r.kickOut));
    ModRooms rooms;
    for (const ModNpcInfo& n : modNpcs()) {
        Point p{};
        if (!hasRoom(manager, n.type, &p, r.hasRoom)) continue;
        rooms.push_back({n.type, p});
        kickOut(manager, n.type, r.kickOut);
    }
    return rooms;
}

// false: the world switched mid-save, leave its companion file alone
bool takePending(const std::string& path, std::vector<std::string>& lines) {
    std::lock_guard<std::mutex> l(g_mx);
    Pending pending = std::exchange(g_pending, {});
    if (pending.path != path) return false;
    lines = std::move(pending.lines);
    return true;
}

void appendRooms(std::vector<std::string>& lines, const ModRooms& rooms) {
    for (const auto& [type, p] : rooms) {
        const std::string key = keyOf(type);
        if (!key.empty()) lines.push_back("room\t" + key + "\t" + std::to_string(p.x) + "\t" + std::to_string(p.y));
    }
}

void appendKept(std::vector<std::string>& lines, const std::string& path) {
    std::lock_guard<std::mutex> l(g_mx);
    auto it = g_kept.find(path);
    if (it != g_kept.end()) lines.insert(lines.end(), it->second.begin(), it->second.end());
}

void hkRoomsSave(Il2CppObject* self, Il2CppObject* writer, const MethodInfo* m) {
    const ModRooms rooms = takeModRooms(self);
    g_origRoomsSave(self, writer, m);
    for (const auto& [type, p] : rooms) setRoom(self, type, p.x, p.y);

    const std::string path = activeWorldPath();
    std::vector<std::string> lines;
    if (!takePending(path, lines)) {
        BL_WARN("mod town NPCs: the world changed during the save; companion file not written");
        return;
    }
    if (path.empty()) {
        if (!lines.empty())
            BL_WARN("mod town NPCs: cloud world, %zu companion line(s) not persisted", lines.size());
        return;
    }
    appendRooms(lines, rooms);
    appendKept(lines, path);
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

void applySavedIdentity(Il2CppObject* n, const SavedNpc& s) {
    const Refs& r = g_refs;
    at<float>(n, r.position) = s.x;
    at<float>(n, r.position + 4) = s.y;
    at<uint8_t>(n, r.homeless) = s.homeless ? 1 : 0;
    at<int32_t>(n, r.homeX) = s.homeX;
    at<int32_t>(n, r.homeY) = s.homeY;
    at<int32_t>(n, r.variation) = s.variation;
    Il2CppString* name = il2cpp::api().string_new(s.name.c_str());
    void* nameArg[1] = {name};
    Il2CppObject* exc = nullptr;
    il2cpp::api().runtime_invoke(r.setGivenName, n, nameArg, &exc);
}

int identityScore(Il2CppObject* n, const SavedNpc& s) {
    const Refs& r = g_refs;
    int score = 0;
    if (toUtf8(at<Il2CppString*>(n, r.givenName)) == s.name) score += 40;
    if ((at<uint8_t>(n, r.homeless) != 0) == (s.homeless != 0) &&
        at<int32_t>(n, r.homeX) == s.homeX && at<int32_t>(n, r.homeY) == s.homeY) score += 25;
    if (at<int32_t>(n, r.variation) == s.variation) score += 15;
    const float dx = std::fabs(at<float>(n, r.position) - s.x);
    const float dy = std::fabs(at<float>(n, r.position + 4) - s.y);
    if (dx <= 1 && dy <= 1) score += 20;
    else if (dx <= 32 && dy <= 32) score += 10;
    else if (dx <= 128 && dy <= 128) score += 5;
    return score;
}

Il2CppObject* restoreNpc(const SavedNpc& s, int type) {
    const Refs& r = g_refs;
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
    applySavedIdentity(n, s);
    at<uint8_t>(n, r.active) = 1;
    return n;
}

SavedNpc parseSaved(const std::vector<std::string>& c) {
    SavedNpc s;
    s.key = c[1];
    s.x = std::strtof(c[2].c_str(), nullptr);
    s.y = std::strtof(c[3].c_str(), nullptr);
    s.homeless = std::atoi(c[4].c_str());
    s.homeX = std::atoi(c[5].c_str());
    s.homeY = std::atoi(c[6].c_str());
    s.variation = std::atoi(c[7].c_str());
    s.name = c[8];
    return s;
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

using NpcsByType = std::map<int, std::vector<Il2CppObject*>>;

NpcsByType activeModNpcs() {
    const Refs& r = g_refs;
    NpcsByType byType;
    Il2CppArray* npcs = readStatic<Il2CppArray*>(r.npcs);
    Il2CppArray* sets = readStatic<Il2CppArray*>(r.savesAndLoads);
    for (uintptr_t i = 0; npcs && i < npcs->length; ++i) {
        Il2CppObject* n = static_cast<Il2CppObject**>(arrayData(npcs))[i];
        if (!n || !at<uint8_t>(n, r.active)) continue;
        const int type = at<int32_t>(n, r.type);
        if (isModNpc(type) && companionEligible(r, n, type, sets)) byType[type].push_back(n);
    }
    return byType;
}

void matchByIdentity(const std::vector<std::string>& lines, const std::vector<size_t>& indices,
                     const std::vector<Il2CppObject*>& existing, std::vector<Il2CppObject*>& matched) {
    struct Pair { int score; size_t line; size_t existing; };
    std::vector<Pair> pairs;
    pairs.reserve(indices.size() * existing.size());
    for (size_t i : indices) {
        const SavedNpc saved = parseSaved(split(lines[i]));
        for (size_t j = 0; j < existing.size(); ++j) pairs.push_back({identityScore(existing[j], saved), i, j});
    }
    std::sort(pairs.begin(), pairs.end(), [](const Pair& a, const Pair& b) {
        if (a.score != b.score) return a.score > b.score;
        if (a.line != b.line) return a.line < b.line;
        return a.existing < b.existing;
    });
    std::vector<char> taken(existing.size(), 0);
    for (const Pair& p : pairs) {
        if (matched[p.line] || taken[p.existing]) continue;
        matched[p.line] = existing[p.existing];
        taken[p.existing] = 1;
    }
}

// for each line, the NPC already in the world that it describes, or null
std::vector<Il2CppObject*> matchExisting(const std::vector<std::string>& lines) {
    std::vector<Il2CppObject*> matched(lines.size(), nullptr);
    const NpcsByType active = activeModNpcs();
    if (active.empty()) return matched;
    std::map<int, std::vector<size_t>> linesByType;
    for (size_t i = 0; i < lines.size(); ++i) {
        const std::vector<std::string> c = split(lines[i]);
        if (c.size() < 9 || c[0] != "npc") continue;
        const int type = typeOf(c[1]);
        if (type >= 0) linesByType[type].push_back(i);
    }
    for (const auto& [type, indices] : linesByType) {
        auto it = active.find(type);
        if (it == active.end()) continue;
        const std::vector<Il2CppObject*>& existing = it->second;
        if (indices.size() <= 100000 / existing.size()) {
            matchByIdentity(lines, indices, existing, matched);
        } else {
            for (size_t i = 0; i < indices.size() && i < existing.size(); ++i) matched[indices[i]] = existing[i];
        }
    }
    return matched;
}

struct LoadPass {
    std::vector<std::string> kept, seen;
    std::vector<Il2CppObject*> used;
    int restored = 0, matched = 0;
};

bool repeatedLine(const std::vector<std::string>& c, LoadPass& pass) {
    if (c[0] != "room" && c[0] != "shimmer") return false;
    const std::string id = c[0] + "\t" + c[1];
    if (std::find(pass.seen.begin(), pass.seen.end(), id) != pass.seen.end()) return true;
    pass.seen.push_back(id);
    return false;
}

void loadVanillaLine(const std::vector<std::string>& c, LoadPass& pass) {
    const int type = std::atoi(c[1].c_str());
    if (type <= 0 || type >= kVanillaNpcCount) return;
    if (c[0] == "gdata" && c.size() >= 5) {
        loadData(vanillaAt(type, std::strtof(c[2].c_str(), nullptr), std::strtof(c[3].c_str(), nullptr), pass.used), c, 4);
    } else if (c[0] == "vnpc" && c.size() >= 9) {
        loadData(restoreNpc(parseSaved(c), type), c, 9);
        ++pass.restored;
    }
}

void loadModLine(const std::string& line, const std::vector<std::string>& c, Il2CppObject* existing, LoadPass& pass) {
    const int type = typeOf(c[1]);
    if (type < 0 || c[0] == "room") {
        pass.kept.push_back(line);
    } else if (c[0] == "npc" && c.size() >= 9) {
        loadData(existing ? existing : restoreNpc(parseSaved(c), type), c, 9);
        ++(existing ? pass.matched : pass.restored);
    } else if (c[0] == "shimmer") {
        Il2CppArray* shimmer = readStatic<Il2CppArray*>(g_refs.shimmered);
        if (shimmer && static_cast<uintptr_t>(type) < shimmer->length)
            static_cast<uint8_t*>(arrayData(shimmer))[type] = 1;
    }
}

void hkLoadNpcs(Il2CppObject* reader, const MethodInfo* m) {
    g_origLoadNpcs(reader, m);
    dedupeVanillaTownNpcsOnLoad();
    const std::string path = activeWorldPath();
    if (path.empty()) return;

    const std::vector<std::string> lines = readLines(path + kSuffix);
    const std::vector<Il2CppObject*> existing = matchExisting(lines);
    LoadPass pass;
    for (size_t i = 0; i < lines.size(); ++i) {
        const std::vector<std::string> c = split(lines[i]);
        if (c.size() < 2) continue;
        if (repeatedLine(c, pass)) {
            BL_WARN("mod town NPCs: duplicate companion line %s %s skipped", c[0].c_str(), c[1].c_str());
        } else if (c[0] == "gdata" || c[0] == "vnpc") {
            loadVanillaLine(c, pass);
        } else {
            loadModLine(lines[i], c, existing[i], pass);
        }
    }

    std::lock_guard<std::mutex> l(g_mx);
    g_kept[path] = std::move(pass.kept);
    if (pass.matched > 0)
        BL_INFO("mod town NPCs: %d companion line(s) matched NPCs already active, not restored again", pass.matched);
    if (pass.restored > 0) BL_INFO("mod town NPCs: %d restored from the companion file", pass.restored);
}

using RoomsLoadFn = void (*)(Il2CppObject*, Il2CppObject*, const MethodInfo*);
RoomsLoadFn g_origRoomsLoad = nullptr;

void hkRoomsLoad(Il2CppObject* self, Il2CppObject* reader, const MethodInfo* m) {
    g_origRoomsLoad(self, reader, m);
    const std::string path = activeWorldPath();
    if (path.empty()) return;
    std::lock_guard<std::mutex> l(g_mx);
    auto it = g_kept.find(path);
    if (it == g_kept.end()) return;
    std::vector<std::string> still;
    for (const std::string& line : it->second) {
        const std::vector<std::string> c = split(line);
        const int type = c.size() >= 4 && c[0] == "room" ? typeOf(c[1]) : -1;
        if (type < 0) {
            still.push_back(line);
            continue;
        }
        setRoom(self, type, std::atoi(c[2].c_str()), std::atoi(c[3].c_str()));
    }
    it->second = still;
}

}

void setManagedNpcData(ManagedNpcNeeds needs, ManagedNpcSave save, ManagedNpcLoad load) {
    g_needs = needs;
    g_save = save;
    g_load = load;
}

void installModNpcSave() {
    Il2CppClass* worldFile = il2cpp::findClass({"Terraria.IO", "WorldFile", {}});
    Il2CppClass* rooms = il2cpp::findClass({"Terraria.GameContent", "TownRoomManager", {}});
    auto& a = il2cpp::api();
    const MethodInfo* save = worldFile ? a.class_get_method_from_name(worldFile, "SaveNPCs", 1) : nullptr;
    const MethodInfo* load = worldFile ? a.class_get_method_from_name(worldFile, "LoadNPCs", 1) : nullptr;
    const MethodInfo* roomsSave = rooms ? a.class_get_method_from_name(rooms, "Save", 1) : nullptr;
    const MethodInfo* roomsLoad = rooms ? a.class_get_method_from_name(rooms, "Load", 1) : nullptr;
    if (!resolve() || !save || !load || !roomsSave || !roomsLoad ||
        !hook::install(save, hkSaveNpcs, &g_origSaveNpcs) || !hook::install(load, hkLoadNpcs, &g_origLoadNpcs) ||
        !hook::install(roomsSave, hkRoomsSave, &g_origRoomsSave) ||
        !hook::install(roomsLoad, hkRoomsLoad, &g_origRoomsLoad)) {
        BL_ERROR("mod town NPCs: no world save hook; a mod town NPC would go into the .wld by number");
        return;
    }
    BL_DEBUG("mod town NPCs: world save ready (%s)", kSuffix);
}

}
