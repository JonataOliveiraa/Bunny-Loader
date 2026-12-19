#include "content/ui/TextTags.h"
#include "content/ui/TextTagsParse.h"
#include "core/Log.h"
#include "hook/HookManager.h"
#include "il2cpp/Resolver.h"
#include "il2cpp/Signature.h"

#include <cmath>
#include <string>
#include <vector>

// Chat/NPC chat/item tooltip parse [c/...] natively via
// ChatManager.ParseMessage (bench v64: chat ok, NPC hover raw), so there we
// only expand [g/...] to per-char [c/...]. Everything else (hover, boss
// bar, bestiary, popup/combat, item name) reaches DrawString raw: parse
// and draw runs there, and measure plain text so boxes stay right.
namespace bl::runtime {
namespace {

using namespace texttags;
struct Vec2 { float x, y; };
using DrawFloatFn = void (*)(void*, void*, void*, Vec2, uint32_t, float, Vec2,
                             float, int32_t, float, const MethodInfo*);
using DrawVecFn = void (*)(void*, void*, void*, Vec2, uint32_t, float, Vec2,
                           Vec2, int32_t, float, const MethodInfo*);
using DrawSimpleFn = void (*)(void*, void*, void*, Vec2, uint32_t, const MethodInfo*);
using DrawCharsFn = void (*)(void*, void*, void*, Vec2, uint32_t, float, Vec2,
                             float, int32_t, float, void*, void*, const MethodInfo*);
using DrawOffsetsFn = void (*)(void*, void*, void*, Vec2, uint32_t, float, Vec2,
                               float, int32_t, float, void*, const MethodInfo*);
using MeasureFn = Vec2 (*)(void*, void*, const MethodInfo*);
using ParseFn = void* (*)(void*, uint32_t, float, const MethodInfo*);

DrawFloatFn g_drawFloat = nullptr;
DrawVecFn g_drawVec = nullptr;
DrawVecFn g_drawCentre = nullptr, g_drawRight = nullptr;
DrawSimpleFn g_drawSimple = nullptr;
DrawCharsFn g_drawChars = nullptr;      // charOffsets + charColors
DrawOffsetsFn g_drawOffsets = nullptr;  // charOffsets only
MeasureFn g_measure = nullptr;
ParseFn g_parse = nullptr;
const MethodInfo* g_measureMethod = nullptr;
Il2CppClass *g_vec2Cls = nullptr, *g_colorCls = nullptr;
bool g_loggedDraw = false;

std::u16string toU16(const Il2CppString* s) {
    return s ? std::u16string(s->chars, size_t(s->length)) : std::u16string();
}

Il2CppString* toGame(const std::u16string& s) {
    return il2cpp::api().string_new(utf8(s).c_str());
}

// Tag x caller color: white = exact tag, black border/shadow stays black.
// The game's Color is SequentialLayout byte fields A,B,G,R (DummyDll), so
// as a little-endian uint32 it is R<<24|G<<16|B<<8|A -- not PC XNA's
// PackedValue order (bench v65 print: green tag drew magenta, blue drew
// yellow, exactly the byte rotation the old order produced).
uint32_t tint(uint32_t base, int32_t rgb) {
    if (rgb < 0) return base;
    uint32_t out = base & 0xFFu;  // alpha, low byte
    for (int shift : {24, 16, 8}) {  // R, G, B high-to-low
        uint32_t tag = uint32_t(rgb >> (shift - 8)) & 0xFF;
        out |= (tag * ((base >> shift) & 0xFF) / 255) << shift;
    }
    return out;
}

float measureX(void* font, const std::u16string& s) {
    if (!g_measure || s.empty()) return 0;
    return g_measure(font, toGame(s), g_measureMethod).x;
}

// Draw runs line by line via the float-scale original; false = draw raw.
bool drawRuns(void* self, void* font, const std::vector<Run>& runs, Vec2 pos,
              uint32_t color, float rotation, Vec2 origin, Vec2 scale,
              int32_t effects, float depth, const MethodInfo* method) {
    if (!g_drawFloat || effects != 0) return false;
    if (!g_loggedDraw) {
        g_loggedDraw = true;
        BL_INFO("text tags: drawing colored runs in-game");
    }
    float lineH = 0;
    if (g_measure)
        lineH = (g_measure(font, toGame(u"A\nA"), g_measureMethod).y -
                 g_measure(font, toGame(u"A"), g_measureMethod).y) * scale.y;
    float cx = 0, cy = 0, cosr = std::cos(rotation), sinr = std::sin(rotation);
    for (const Run& run : runs) {
        size_t start = 0;
        for (size_t i = 0; i <= run.text.size(); ++i) {
            if (i < run.text.size() && run.text[i] != u'\n') continue;
            std::u16string part = run.text.substr(start, i - start);
            start = i + 1;
            if (!part.empty()) {
                Vec2 at{pos.x + cx * cosr - cy * sinr,
                        pos.y + cx * sinr + cy * cosr};
                g_drawFloat(self, font, toGame(part), at, tint(color, run.rgb),
                            rotation, origin, scale.x, effects, depth, method);
                cx += measureX(font, part) * scale.x;
            }
            if (i < run.text.size()) { cx = 0; cy += lineH; }
        }
    }
    return true;
}

bool taggedRuns(void* text, std::vector<Run>& runs) {
    auto s = toU16(static_cast<Il2CppString*>(text));
    if (!hasTags(s)) return false;
    runs = parse(s);
    for (auto& r : runs)
        if (r.rgb >= 0) return true;
    return false;  // only invalid tags: literal, as in the launcher
}

void hkDrawFloat(void* self, void* font, void* text, Vec2 pos, uint32_t color,
                 float rotation, Vec2 origin, float scale, int32_t effects,
                 float depth, const MethodInfo* method) {
    std::vector<Run> runs;
    if (taggedRuns(text, runs) &&
        drawRuns(self, font, runs, pos, color, rotation, origin,
                 {scale, scale}, effects, depth, method))
        return;
    g_drawFloat(self, font, text, pos, color, rotation, origin, scale,
                effects, depth, method);
}

void hkDrawVec(void* self, void* font, void* text, Vec2 pos, uint32_t color,
               float rotation, Vec2 origin, Vec2 scale, int32_t effects,
               float depth, const MethodInfo* method) {
    std::vector<Run> runs;
    // Non-uniform scale cannot use the float original; draw plain.
    if (taggedRuns(text, runs) && scale.x == scale.y &&
        drawRuns(self, font, runs, pos, color, rotation, origin, scale,
                 effects, depth, method))
        return;
    if (!runs.empty() && scale.x != scale.y)
        text = toGame(plain(runs));
    g_drawVec(self, font, text, pos, color, rotation, origin, scale,
              effects, depth, method);
}

void hkDrawSimple(void* self, void* font, void* text, Vec2 pos, uint32_t color,
                  const MethodInfo* method) {
    std::vector<Run> runs;
    if (taggedRuns(text, runs) &&
        drawRuns(self, font, runs, pos, color, 0, {0, 0}, {1, 1}, 0, 0, method))
        return;
    g_drawSimple(self, font, text, pos, color, method);
}

// Popup/combat per-char overload: plain text + zero offsets + our colors.
void hkDrawChars(void* self, void* font, void* text, Vec2 pos, uint32_t color,
                 float rotation, Vec2 origin, float scale, int32_t effects,
                 float depth, void* offsets, void* colors,
                 const MethodInfo* method) {
    std::vector<Run> runs;
    if (!taggedRuns(text, runs) || !g_vec2Cls || !g_colorCls) {
        g_drawChars(self, font, text, pos, color, rotation, origin, scale,
                    effects, depth, offsets, colors, method);
        return;
    }
    auto flat = plain(runs);
    auto& a = il2cpp::api();
    Il2CppArray* offs = a.array_new(g_vec2Cls, flat.size());
    Il2CppArray* cols = a.array_new(g_colorCls, flat.size());
    auto* colData = static_cast<uint32_t*>(arrayData(cols));
    size_t at = 0;
    for (auto& r : runs)
        for (size_t k = 0; k < r.text.size(); ++k)
            colData[at++] = tint(color, r.rgb);
    g_drawChars(self, font, toGame(flat), pos, color, rotation, origin, scale,
                effects, depth, offs, cols, method);
}

void hkDrawOffsets(void* self, void* font, void* text, Vec2 pos, uint32_t color,
                   float rotation, Vec2 origin, float scale, int32_t effects,
                   float depth, void* offsets, const MethodInfo* method) {
    std::vector<Run> runs;
    if (taggedRuns(text, runs) &&
        drawRuns(self, font, runs, pos, color, rotation, origin,
                 {scale, scale}, effects, depth, method))
        return;
    g_drawOffsets(self, font, text, pos, color, rotation, origin, scale,
                  effects, depth, offsets, method);
}

// Multi-line GUI layouts centre lines themselves; strip tags there.
void stripAndDraw(DrawVecFn orig, void* self, void* font, void* text, Vec2 pos,
                  uint32_t color, float rotation, Vec2 origin, Vec2 scale,
                  int32_t effects, float depth, const MethodInfo* method) {
    std::vector<Run> runs;
    if (taggedRuns(text, runs)) text = toGame(plain(runs));
    orig(self, font, text, pos, color, rotation, origin, scale, effects, depth,
         method);
}
void hkDrawCentre(void* s, void* f, void* t, Vec2 p, uint32_t c, float r,
                  Vec2 o, Vec2 sc, int32_t e, float d, const MethodInfo* m) {
    stripAndDraw(g_drawCentre, s, f, t, p, c, r, o, sc, e, d, m);
}
void hkDrawRight(void* s, void* f, void* t, Vec2 p, uint32_t c, float r,
                 Vec2 o, Vec2 sc, int32_t e, float d, const MethodInfo* m) {
    stripAndDraw(g_drawRight, s, f, t, p, c, r, o, sc, e, d, m);
}

Vec2 hkMeasure(void* self, void* text, const MethodInfo* method) {
    auto s = toU16(static_cast<Il2CppString*>(text));
    if (hasTags(s)) {
        auto runs = parse(s);
        for (auto& r : runs)
            if (r.rgb >= 0) return g_measure(self, toGame(plain(runs)), method);
    }
    return g_measure(self, text, method);
}

void* hkParse(void* text, uint32_t baseColor, float maxWidth,
              const MethodInfo* method) {
    auto s = toU16(static_cast<Il2CppString*>(text));
    if (auto expanded = expandGradientForChat(s))
        text = toGame(*expanded);
    return g_parse(text, baseColor, maxWidth, method);
}

template <typename Fn>
bool hook(Il2CppClass* cls, const char* sig, Fn replacement, Fn* original,
          const char* what) {
    const MethodInfo* m = cls ? il2cpp::findMethodBySignature(
                                    cls, il2cpp::parseSignature(sig))
                              : nullptr;
    if (!m || !hook::install(m, replacement, original)) {
        BL_ERROR("text tags: %s not hooked; that path keeps raw tags", what);
        return false;
    }
    return true;
}

}  // namespace

bool installTextTags() {
    using namespace il2cpp;
    auto* batch = findClass({"Microsoft.Xna.Framework.Graphics", "SpriteBatch", ""});
    auto* font = findClass({"Microsoft.Xna.Framework.Graphics", "SpriteFont", ""});
    auto* chat = findClass({"Terraria.UI.Chat", "ChatManager", ""});
    g_vec2Cls = findClass({"Microsoft.Xna.Framework", "Vector2", ""});
    // Color lives in .Graphics in this game (DummyDll TypeDef and the
    // DrawString charColors signature); Vector2 is the one in the parent
    // namespace. Quiet fallback keeps a stray "class not found" out of
    // the log when the first lookup already succeeded.
    bool ok = true;
    g_colorCls = findClassQuiet("Microsoft.Xna.Framework.Graphics", "Color");
    if (!g_colorCls)
        g_colorCls = findClassQuiet("Microsoft.Xna.Framework", "Color");
    if (!g_colorCls) {
        BL_ERROR("text tags: Color class not found; popup/combat text keeps raw tags");
        ok = false;
    }
    ok &= hook(batch, "void DrawString(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth)",
               hkDrawFloat, &g_drawFloat, "DrawString(float scale)");
    ok &= hook(batch, "void DrawString(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
               hkDrawVec, &g_drawVec, "DrawString(Vector2 scale)");
    ok &= hook(batch, "void DrawStringMultiLineCentre(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
               hkDrawCentre, &g_drawCentre, "DrawStringMultiLineCentre");
    ok &= hook(batch, "void DrawStringMultiLineRight(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, Vector2 scale, SpriteEffects effects, float layerDepth)",
               hkDrawRight, &g_drawRight, "DrawStringMultiLineRight");
    ok &= hook(batch, "void DrawString(SpriteFont spriteFont, string text, Vector2 position, Color color)",
               hkDrawSimple, &g_drawSimple, "DrawString(simple)");
    ok &= hook(batch, "void DrawString(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth, Vector2[] charOffsets, Color[] charColors)",
               hkDrawChars, &g_drawChars, "DrawString(charColors)");
    ok &= hook(batch, "void DrawString(SpriteFont spriteFont, string text, Vector2 position, Color color, float rotation, Vector2 origin, float scale, SpriteEffects effects, float layerDepth, Vector2[] charOffsets)",
               hkDrawOffsets, &g_drawOffsets, "DrawString(charOffsets)");
    g_measureMethod = font ? findMethodBySignature(
                                 font, parseSignature("Vector2 MeasureString(string text)"))
                           : nullptr;
    if (!g_measureMethod ||
        !hook::install(g_measureMethod, hkMeasure, &g_measure)) {
        BL_ERROR("text tags: MeasureString not hooked; tagged text may sit off-center");
        ok = false;
    }
    ok &= hook(chat, "TextSnippet[] ParseMessage(string text, Color baseColor, float maxWidth)",
               hkParse, &g_parse, "ChatManager.ParseMessage (chat gradient)");
    BL_INFO("text tags: installed (%s)", ok ? "all paths" : "partial, see errors");
    return ok;
}

}  // namespace bl::runtime
