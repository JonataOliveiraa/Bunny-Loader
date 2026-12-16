#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace bl {

struct ModSpec {
    std::string id;
    std::string entry;
};

ModSpec parseModSpec(const std::string& texto);

// Resource pack misto tem entrada "@texture+sound" (tokens separados por
// '+'); pack comum continua "@texture"/"@font"/"@sound".
inline bool entryHasKind(const std::string& entry, const char* kind) {
    if (entry.empty() || entry[0] != '@') return false;
    size_t start = 1;
    while (start <= entry.size()) {
        size_t plus = entry.find('+', start);
        if (entry.compare(start, (plus == std::string::npos ? entry.size() : plus) - start, kind) == 0) {
            return true;
        }
        if (plus == std::string::npos) break;
        start = plus + 1;
    }
    return false;
}

inline bool isResourcePackEntry(const std::string& entry) {
    return !entry.empty() && entry[0] == '@';
}

struct Config {
    std::string gameLibDir;
    std::string modsDir;
    std::vector<ModSpec> enabledMods;
    std::string logPath;
    std::string cmdPath;
    bool showErrors = true;
    bool verboseLog = false;
    int64_t gameVersion = 0;
    std::string dotnetDir;
    bool fastBoot = false;
    std::string quickPlayer;
    std::string quickWorld;
    std::string joinAddress;
    int32_t joinPort = 0;
    std::string joinPassword;
    std::string joinPlayer;
    std::string gameTexts;
};

inline Config& config() {
    static Config instance;
    return instance;
}

bool loadConfigFromFile(const char* path);

constexpr const char* kBunnyBaseDir =
    "/sdcard/Android/data/com.and.games505.TerrariaPaid/files/bunny";
constexpr const char* kDefaultConfigPath =
    "/sdcard/Android/data/com.and.games505.TerrariaPaid/files/bunny/config";

}
