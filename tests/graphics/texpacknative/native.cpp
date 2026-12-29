#include "Game.h"
#include "content/textures/TexturePackNames.h"
#include "content/textures/TexturePacks.h"

#include <array>
#include <cstdio>
#include <cstdlib>
#include <deque>
#include <filesystem>
#include <fstream>
#include <functional>
#include <map>
#include <string>
#include <sys/prctl.h>
#include <thread>
#include <unistd.h>
#include <utility>
#include <vector>

namespace {
namespace fs = std::filesystem;
using bl::runtime::configureTexturePacks;
using bl::runtime::texturePacksBusy;
using bl::runtime::tickTexturePacks;

const std::vector<std::pair<std::string, std::string>> kTables = {
    {"Item_1.png", "Item"}, {"NPC_1.png", "Npc"}, {"Projectile_1.png", "Projectile"},
    {"Tiles_1.png", "Tile"}, {"Wall_1.png", "Wall"}, {"Buff_1.png", "Buff"}, {"Gore_1.png", "Gore"},
    {"Armor_Head_1.png", "ArmorHead"}, {"Armor_Body_1.png", "ArmorBody"},
    {"Armor_Arm_1.png", "ArmorArm"}, {"Armor_Legs_1.png", "ArmorLeg"},
    {"Female_Body_1.png", "FemaleBody"}, {"Armor/Armor_1.png", "ArmorBodyComposite"}
};
const int kTableCount = static_cast<int>(kTables.size());

fs::path g_root;
std::deque<Asset> g_assets;
Il2CppObject g_tableSource{};
Il2CppObject g_contentSource{};
int g_checks = 0;
int g_failures = 0;

void check(bool ok, const std::string& what) {
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", what.c_str());
    ++g_checks;
    if (!ok) ++g_failures;
}

void file(const std::string& pack, const std::string& name, const char* text) {
    const auto path = g_root / pack / "Images" / name;
    fs::create_directories(path.parent_path());
    std::ofstream(path) << text;
}

void settle() {
    for (int i = 0; i < 100 && texturePacksBusy(); ++i) tickTexturePacks();
}

void enable(const std::vector<bl::ModSpec>& specs) {
    configureTexturePacks(g_root.string(), specs);
    settle();
}

Asset* add(const std::string& name, Texture* value, Il2CppObject* source = nullptr) {
    Asset& created = g_assets.emplace_back();
    created.name = name;
    created.value = value;
    created.source = source;
    created.state = value ? 2 : 0;
    return &created;
}

Asset* entry(const std::string& table, int index) {
    return static_cast<Asset*>(static_cast<Il2CppObject**>(arrayData(game().fields.at(table).array))[index]);
}

Texture* valueOf(const Asset* asset) {
    return static_cast<Texture*>(asset->value);
}

bool from(const Texture* texture, const std::string& path) {
    return texture && texture->origin.ends_with(path);
}

bool everyTable(const std::function<bool(const std::string& file, const std::string& table)>& test) {
    for (const auto& [name, table] : kTables) if (!test(name, table)) return false;
    return true;
}

void offGameThread(const std::function<void()>& work) {
    std::thread([&] {
        prctl(PR_SET_NAME, "Worker", 0, 0, 0);
        work();
    }).join();
}

std::array<int, 4> pixel(const Texture* texture, int x, int y) {
    const size_t at = (static_cast<size_t>(y) * texture->width + x) * 4;
    if (at + 4 > texture->pixels.size()) return {-1, -1, -1, -1};
    const uint8_t* p = texture->pixels.data() + at;
    return {p[0], p[1], p[2], p[3]};
}

void checkNames() {
    using bl::runtime::textures::targetFor;
    check(everyTable([](const std::string& name, const std::string& table) {
        const auto target = targetFor(name);
        return target.table == table && target.index == 1;
    }), "each table file name maps to its table and index");
    bool rejected = true;
    for (const char* name : {"NPC_-1.png", "Item_.png", "Item_2147483648.png", "Item_1 (Alternative).png", "Misc/NPC_1.png",
                             "UI/Bestiary/NPC_1.png", "Extra_1.png", "Item_1.jpg", "NPC_1.PNG", "Item_1.png/evil"}) {
        rejected = rejected && targetFor(name).index == -1;
    }
    check(rejected, "other folders, names, extensions and out-of-range indexes map to no table");
    check(targetFor("Item_2147483647.png").index == 2147483647, "the largest int index still maps");
}

void makeTables() {
    for (const auto& [name, table] : kTables) {
        const std::string prefix = table == "Gore" ? "Gore_Mobile_" : name.substr(0, name.size() - 5);
        auto* array = static_cast<Il2CppArray*>(std::calloc(1, sizeof(Il2CppArray) + 4 * sizeof(void*)));
        array->length = 4;
        auto** slots = static_cast<Il2CppObject**>(arrayData(array));
        for (int i = 0; i < 4; ++i) {
            slots[i] = add("Images/" + prefix + std::to_string(i), game().texture(16, 16, "game"), &g_tableSource);
            game().repository.push_back(slots[i]);
        }
        game().fields.emplace(table, FieldInfo{table, array, false});
    }
    game().fields.emplace("_isAsyncLoadComplete", FieldInfo{"_isAsyncLoadComplete", nullptr, false});
}

void checkTables() {
    std::map<std::string, Asset*> assets;
    std::map<std::string, Texture*> originals;
    for (const auto& [name, table] : kTables) {
        assets[table] = entry(table, 1);
        originals[table] = valueOf(entry(table, 1));
        file("upper", name, "32 16");
        file("lower", name, "48 16");
    }
    Texture* item2 = valueOf(entry("Item", 2));
    Texture* item3 = valueOf(entry("Item", 3));
    Texture* npc3 = valueOf(entry("Npc", 3));
    file("upper", "Item_2.png", "corrupt");
    file("lower", "Item_2.png", "16 16");
    file("upper", "Item_99.png", "16 16");
    file("upper", "Misc/NPC_3.png", "100 100");
    file("upper", "Item_1 (Alternative).png", "100 100");
    file("script", "NPC_3.png", "100 100");
    fs::create_symlink(g_root / "upper/Images/Item_1.png", g_root / "upper/Images/Item_3.png");

    configureTexturePacks(g_root.string(), {{"upper", "@texture"}, {"script", "main.js"}, {"lower", "@texture"}});
    tickTexturePacks();
    check(game().loads == 0 && texturePacksBusy(), "nothing loads before the game finishes loading its content");
    game().fields.at("_isAsyncLoadComplete").flag = true;
    settle();
    check(everyTable([&](const std::string& name, const std::string& table) {
        return entry(table, 1) == assets[table] && from(valueOf(assets[table]), "/upper/Images/" + name);
    }), "every table takes the upper pack's file inside its own asset");
    check(from(valueOf(assets["Gore"]), "/upper/Images/Gore_1.png"), "a table asset under another name is reached through its index");
    check(everyTable([&](const std::string&, const std::string& table) { return valueOf(assets[table])->order == originals[table]->order; }),
          "each replacement keeps the draw order of the texture it replaces");
    check(everyTable([&](const std::string&, const std::string& table) { return assets[table]->source == nullptr; }),
          "a replaced asset drops its content source");
    check(game().logged("size mismatch: PNG 32x16, original 16x16") == kTableCount, "a size that differs from the original is reported once per file");
    check(from(valueOf(entry("Item", 2)), "/lower/Images/Item_2.png") && game().logged("upper: could not apply Item_2.png") == 1,
          "a corrupt file falls back to the lower pack");
    check(game().logged("unsupported index for Item_99.png") == 1, "an index past the end of its table is skipped");
    check(valueOf(entry("Item", 3)) == item3, "a symlinked file is not read");
    check(valueOf(entry("Npc", 3)) == npc3, "a mod whose entry is not @texture is not a pack");
    check(game().loads == kTableCount + 2, "each file loads once");

    tickTexturePacks();
    check(game().loads == kTableCount + 2, "a settled pack loads nothing on later frames");
    Texture* replaced = valueOf(assets["Item"]);
    assets["Item"]->value = originals["Item"];
    for (int i = 0; i < 30; ++i) tickTexturePacks();
    check(valueOf(assets["Item"]) == replaced && game().loads == kTableCount + 2, "a value the game puts back is replaced again by the sweep, without loading");

    enable({{"lower", "@texture"}, {"upper", "@texture"}});
    check(everyTable([&](const std::string& name, const std::string& table) { return from(valueOf(assets[table]), "/lower/Images/" + name); }),
          "a new priority order puts the other pack on top");
    check(game().destroyed == kTableCount + 1, "the previous replacements are destroyed");

    enable({});
    check(everyTable([&](const std::string&, const std::string& table) {
        return assets[table]->value == originals[table] && assets[table]->source == &g_tableSource && assets[table]->state == 2;
    }) && valueOf(entry("Item", 2)) == item2, "disabling every pack restores each asset's value, source and state");
    check(game().handles.empty(), "every GC handle is released");
    check(game().destroyed == 2 * (kTableCount + 1), "every replacement is destroyed");
}

void checkNamedAssets() {
    Texture* inventoryTexture = game().texture(40, 40, "game");
    Texture* bestiaryTexture = game().texture(25, 25, "game");
    Texture* npcTexture = game().texture(16, 16, "game");
    Texture* linkedTexture = game().texture(30, 30, "game");
    Asset* inventory = add("Images/Inventory_Back", inventoryTexture, &g_contentSource);
    Asset* bestiary = add("Images/UI/Bestiary/NPC_3", bestiaryTexture);
    Asset* npc = add("Images/NPC_3", npcTexture);
    Asset* linked = add("Images/Linked/Skipped", linkedTexture);
    Asset* lazy = add("Images\\UI\\Minimap\\Default\\MinimapFrame", nullptr);
    Asset* skipped = add("Images/UI/Skipped", nullptr);
    Texture* lazyTexture = game().content[lazy->name] = game().texture(256, 264, "game");
    Texture* skippedTexture = game().content[skipped->name] = game().texture(30, 30, "game");
    const size_t tableAssets = game().repository.size();
    for (Asset* asset : {inventory, bestiary, bestiary, npc, linked, lazy}) game().repository.push_back(asset);
    file("named-upper", "Inventory_Back.PNG", "40 40");
    file("named-upper", "UI/Bestiary/NPC_3.png", "corrupt");
    file("named-lower", "UI/Bestiary/NPC_3.png", "25 25");
    file("named-upper", "UI/Minimap/Default/MinimapFrame.png", "200 200");
    file("named-upper", "UI/Skipped.png", "30 30");
    fs::create_directory_symlink(g_root / "named-upper/Images/UI", g_root / "named-upper/Images/Linked");
    const int loads = game().loads;
    const int destroyed = game().destroyed;

    enable({{"named-upper", "@texture"}, {"named-lower", "@texture"}});
    check(from(valueOf(inventory), "/named-upper/Images/Inventory_Back.PNG") && inventory->source == nullptr,
          "a named asset matches its full path in any case, uppercase extension included");
    check(from(valueOf(bestiary), "/named-lower/Images/UI/Bestiary/NPC_3.png"), "a corrupt named file falls back to the lower pack");
    check(npc->value == npcTexture, "a file in another folder does not replace an asset with the same file name");
    check(linked->value == linkedTexture, "a symlinked folder is not read");
    check(lazy->value == nullptr && lazy->state == 0, "an asset the game has not loaded yet is left alone");
    check(game().loads == loads + 5, "the named files load once, minimap frame and slot-back preloads included");

    offGameThread([&] { game().loadAsset(skipped); });
    check(skipped->value == skippedTexture && game().loads == loads + 5, "an asset loaded off the game thread keeps the game's texture");
    game().loadAsset(lazy);
    check(from(valueOf(lazy), "/named-upper/Images/UI/Minimap/Default/MinimapFrame.png") && game().loads == loads + 6,
          "an asset the game loads later takes the pack's texture as it loads");
    check(game().logged("MinimapFrame.png size mismatch: PNG 200x200, original 256x264") == 1, "its size is checked against the texture the game loaded");
    Texture* lazyReplacement = valueOf(lazy);
    game().loadAsset(lazy);
    check(valueOf(lazy) == lazyReplacement && game().loads == loads + 6, "a repeated load reuses the replacement");

    enable({});
    check(inventory->value == inventoryTexture && inventory->source == &g_contentSource && bestiary->value == bestiaryTexture,
          "disabling the packs restores the named assets and their sources");
    check(lazy->value == lazyTexture && lazy->state == 2, "an asset loaded under a pack gets the texture the game loaded");
    check(game().destroyed == destroyed + 5, "every named and layout replacement is destroyed");
    check(game().handles.empty(), "every GC handle is released, so the game's load inside an asset was not taken for an interface texture");
    game().repository.resize(tableAssets);
}

void checkHudTwins() {
    const std::string sets = "Images/UI/PlayerResourceSets/";
    const std::vector<std::string> names = {"Images/Heart", sets + "FancyClassic/Heart_Fill", sets + "HorizontalBars/HP_Fill",
                                            "Images/Mana", sets + "FancyClassic/Star_Fill", sets + "HorizontalBars/MP_Fill"};
    const size_t tableAssets = game().repository.size();
    std::vector<Asset*> hud;
    std::vector<Texture*> originals;
    for (const auto& name : names) {
        originals.push_back(game().texture(22, 22, "game"));
        hud.push_back(add(name, originals.back(), &g_contentSource));
        game().repository.push_back(hud.back());
    }
    file("hud-classic", "Heart.png", "22 22");
    file("hud-fancy", "UI/PlayerResourceSets/FancyClassic/Heart_Fill.png", "22 22");
    file("hud-fancy", "UI/PlayerResourceSets/FancyClassic/Star_Fill.png", "22 22");
    file("hud-bars", "UI/PlayerResourceSets/HorizontalBars/HP_Fill.png", "12 12");
    file("hud-both", "Mana.png", "22 22");
    file("hud-both", "UI/PlayerResourceSets/FancyClassic/Star_Fill.png", "22 22");

    enable({{"hud-classic", "@texture"}});
    check(from(valueOf(hud[0]), "/hud-classic/Images/Heart.png") && from(valueOf(hud[1]), "/hud-classic/Images/Heart.png"),
          "a pack's classic heart is used in the fancy HUD too");
    check(hud[2]->value == originals[2] && hud[3]->value == originals[3] && hud[4]->value == originals[4],
          "the bars and the stars keep the game's textures");

    enable({{"hud-bars", "@texture"}});
    check(from(valueOf(hud[2]), "/hud-bars/Images/UI/PlayerResourceSets/HorizontalBars/HP_Fill.png") &&
          hud[0]->value == originals[0] && hud[1]->value == originals[1], "a pack's bar fill stays in the bars");

    enable({{"hud-both", "@texture"}});
    check(from(valueOf(hud[3]), "/hud-both/Images/Mana.png") && from(valueOf(hud[4]), "FancyClassic/Star_Fill.png"),
          "a pack with both files uses each in its own HUD");

    enable({{"hud-classic", "@texture"}, {"hud-fancy", "@texture"}});
    check(from(valueOf(hud[1]), "/hud-classic/Images/Heart.png") && from(valueOf(hud[3]), "/hud-fancy/Images/UI/PlayerResourceSets/FancyClassic/Star_Fill.png"),
          "the upper pack wins in both HUDs, and the lower one fills what is missing");

    enable({});
    bool restored = true;
    for (size_t i = 0; i < hud.size(); ++i) restored = restored && hud[i]->value == originals[i] && hud[i]->source == &g_contentSource;
    check(restored && game().handles.empty(), "disabling the packs restores every HUD texture");
    game().repository.resize(tableAssets);
}

Il2CppString* layoutId(const std::string& text) {
    auto& buffer = game().strings.emplace_back(
        std::make_unique<char[]>(sizeof(Il2CppString) + text.size() * sizeof(char16_t)));
    auto* id = reinterpret_cast<Il2CppString*>(buffer.get());
    id->length = static_cast<int32_t>(text.size());
    for (size_t i = 0; i < text.size(); ++i) id->chars[i] = static_cast<char16_t>(text[i]);
    return id;
}

void checkLayout() {
    Texture* vanilla = game().texture(272, 180, "game");
    game().layoutVanilla = vanilla;
    file("slot-exact", "Inventory_Back.png", "40 40");
    file("slot-exact", "Inventory_Back2.png", "41 41");
    file("slot-exact", "Inventory_Back2H.png", "42 42");
    file("slot-exact", "UI/Minimap/Default/MinimapFrame.png", "200 200");
    enable({{"slot-exact", "@texture"}});
    const auto width = [](const char* id) {
        Asset layout;
        layout.value = reinterpret_cast<Il2CppObject*>(layoutId(id));
        auto* texture = static_cast<Texture*>(game().layoutTexture(&layout));
        return texture ? texture->width : -1;
    };
    check(width("Images/UI/Minimap/Default/MinimapFrame") == 200,
          "a layout panel the pack names returns the pack texture");
    check(width("Images/UI/Minimap/Default/ShowMiniMap") == 272,
          "a layout id the pack does not bring keeps the original texture");
    check(width("Images/Inventory_BackH") == 40,
          "a highlighted slot-back variant the pack does not bring aliases the plain back");
    check(width("Images/Inventory_Back2H") == 42,
          "an exact highlighted slot-back file wins its own variant");
    enable({});
    check(width("Images/UI/Minimap/Default/MinimapFrame") == 272,
          "disabling the packs returns layout panels to the original texture");
    check(game().handles.empty(), "layout replacements release every GC handle");
}

void checkInterface() {
    file("interface", "UI/Settings_Panel.png", "60 40");
    file("interface", "UI/Minimap/Default/MinimapFrame.png", "256 264");
    file("interface", "UI/Minimap/Golden/MinimapFrame.png", "50 50");
    file("interface", "UI/Placeholder.png", "8 8");
    auto& content = game().content;
    const std::string panelName = "Content\\Images\\UI\\Settings_Panel";
    const std::string frameName = "Images/UI/Minimap/Default/MinimapFrame";
    const std::string consoleName = "Images/UI/Minimap/Default/MinimapFrameConsole";
    const std::string goldenName = "Images/UI/Minimap/Golden/MinimapFrame";
    Texture* panel = content[panelName] = game().texture(60, 40, "game");
    Texture* frame = content[frameName] = game().texture(270, 270, "game");
    Texture* console = content[consoleName] = game().texture(400, 300, "game");
    Texture* golden = content[goldenName] = game().texture(300, 300, "game");
    Texture* placeholder = content["Images/UI/Placeholder"] = game().texture(1, 1, "game");
    content["Fonts/Item_Stack"] = game().texture(8, 8, "game");
    const int panelOrder = panel->order;
    const int frameOrder = frame->order;
    const int loads = game().loads;
    const int decodes = game().decodes;
    const int destroyed = game().destroyed;
    const std::string pixelsFrame = "UI/Minimap/Default/MinimapFrame.png";

    enable({{"interface", "@texture"}});
    offGameThread([&] { game().loadTexture(panelName); });
    check(panel->origin == "game", "an interface texture requested off the game thread is not touched there");
    tickTexturePacks();
    check(from(panel, "/interface/Images/UI/Settings_Panel.png") && panel->width == 60, "the next frame swaps the pack's texture into the same object");
    check(panel->order == panelOrder, "the swapped texture keeps its draw order");

    game().loadTexture(frameName);
    check(frame->origin == pixelsFrame && frame->width == 270 && frame->height == 270 && frame->order == frameOrder,
          "a PC minimap frame is fitted to the mobile frame's size");
    check(pixel(frame, 7, 6) == std::array<int, 4>{7, 1, 0, 255} && pixel(frame, 262, 269) == std::array<int, 4>{0, 0, 255, 255} &&
          pixel(frame, 7, 0)[3] == 0 && pixel(frame, 6, 6)[3] == 0 && pixel(frame, 263, 6)[3] == 0,
          "the fitted frame keeps the PC pixels in place and reaches the GPU bottom-up");
    game().loadTexture(consoleName);
    check(console->origin == pixelsFrame && console->width == 400 && console->height == 300,
          "the large minimap frame falls back to the pack's normal frame, fitted to its own size");
    game().loadTexture(goldenName);
    check(from(golden, "/interface/Images/UI/Minimap/Golden/MinimapFrame.png") && golden->width == 50 &&
          game().logged("size mismatch in the interface") == 1, "a minimap frame that is not a PC frame is used as it is, with a size warning");
    game().loadTexture("Images/UI/Placeholder");
    check(placeholder->origin == "game", "a 1x1 placeholder is not replaced");
    const size_t tracked = game().handles.size();
    game().loadTexture("Fonts/Item_Stack");
    check(game().handles.size() == tracked, "a texture outside Images is not tracked");
    game().loadTexture(panelName);
    check(game().loads == loads + 3 && game().decodes == decodes + 3, "a repeated request reuses the replacement");

    enable({});
    check(panel->origin == "game" && panel->width == 60 && panel->order == panelOrder && frame->origin == "game" && frame->pixels.empty() &&
          console->origin == "game" && console->width == 400 && golden->origin == "game" && golden->width == 300,
          "disabling the packs swaps the game's own textures back");
    check(game().destroyed == destroyed + 5 && game().handles.size() == 5, "the replacements are destroyed and only the tracked textures keep a handle");

    enable({{"interface", "@texture"}});
    check(from(panel, "/interface/Images/UI/Settings_Panel.png") && frame->origin == pixelsFrame,
          "enabling the pack again swaps the textures the game already holds");
    enable({});
    check(panel->origin == "game" && frame->origin == "game" && game().handles.size() == 5, "disabling it again restores them");
}

void checkMinimapStyles() {
    file("map-twig", "UI/Minimap/TwigLeaf/MinimapFrame.png", "272 270");
    file("map-two", "UI/Minimap/Golden/MinimapFrame.png", "252 268");
    file("map-two", "UI/Minimap/Retro/MinimapFrame.png", "252 256");
    file("map-copy", "UI/Minimap/Sticks/MinimapFrame.png", "256 264");
    const std::string twigFrame = "UI/Minimap/TwigLeaf/MinimapFrame.png", goldenFrame = "UI/Minimap/Golden/MinimapFrame.png";
    const std::string retroFrame = "UI/Minimap/Retro/MinimapFrame.png", copyFrame = "UI/Minimap/Sticks/MinimapFrame.png";
    const auto name = [](const char* style, bool large) { return std::string("Images/UI/Minimap/") + style + (large ? "/MinimapFrameConsole" : "/MinimapFrame"); };
    std::map<std::string, Texture*> small, large;
    for (const char* style : {"Default", "Golden", "Sticks", "TwigLeaf", "Retro", "Valkyrie"}) {
        small[style] = game().content[name(style, false)] = game().texture(272, 180, "game");
        large[style] = game().content[name(style, true)] = game().texture(272, 272, "game");
    }
    const auto load = [&] {
        for (auto* set : {&small, &large}) for (auto& [style, texture] : *set) game().loadTexture(name(style.c_str(), set == &large));
    };
    const auto shows = [&](const std::string& style, const std::string& origin) {
        return small[style]->origin == origin && small[style]->height == 180 && large[style]->origin == origin && large[style]->height == 272;
    };
    const int warnings = game().logged("size mismatch in the interface");

    enable({{"map-twig", "@texture"}});
    load();
    bool everywhere = true;
    for (const auto& [style, texture] : small) everywhere = everywhere && shows(style, twigFrame);
    check(everywhere, "a pack with one border style shows it in every style, in both sizes");
    enable({{"map-two", "@texture"}, {"map-twig", "@texture"}});
    check(shows("Golden", goldenFrame) && shows("Retro", retroFrame), "a pack with the chosen style uses its own frame for it");
    check(shows("Default", goldenFrame) && shows("TwigLeaf", goldenFrame), "the upper pack wins in every style, even the ones the lower pack has");
    enable({{"map-copy", "@texture"}});
    check(shows("Sticks", copyFrame) && shows("Default", copyFrame) && game().logged("size mismatch in the interface") == warnings,
          "a frame drawn for another style is fitted by its size");
    enable({});
    bool restored = true;
    for (const auto& [style, texture] : small) restored = restored && shows(style, "game");
    check(restored, "disabling the packs restores every style");
}
}

int main() {
    prctl(PR_SET_NAME, "UnityMain", 0, 0, 0);
    g_root = fs::temp_directory_path() / ("bunny-textures-" + std::to_string(getpid()));
    fs::create_directories(g_root);
    checkNames();
    makeTables();
    checkTables();
    checkNamedAssets();
    checkHudTwins();
    checkLayout();
    checkInterface();
    checkMinimapStyles();
    check(game().misuse.empty(), "no texture is used after it is destroyed and no GC handle is freed twice");
    for (const auto& line : game().misuse) std::printf("  %s\n", line.c_str());
    if (g_failures) for (const auto& line : game().log) std::printf("  log: %s\n", line.c_str());
    for (auto& [name, field] : game().fields) std::free(field.array);
    fs::remove_all(g_root);
    std::printf("texturepacks: %d checks, %d failed\n", g_checks, g_failures);
    return g_failures ? 1 : 0;
}
