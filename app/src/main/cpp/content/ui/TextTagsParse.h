#pragma once
// Terraria color tags [c/RRGGBB:text] plus the Bunny gradient
// [g/RRGGBB/RRGGBB[/RRGGBB...]:text] (2-64 stops: the dev picks how
// many colors, 64 is only a sanity cap, interpolated per visible
// character; a nested [c/...] wins). Invalid/unclosed tags stay literal.
// Pure parser (no game types) so the host test exercises the same code.
#include <cstdint>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace bl::runtime::texttags {

struct Run {
    std::u16string text;
    int32_t rgb = -1;  // 0xRRGGBB, or -1 for the caller's base color
    bool perChar = false;  // gradient run: chat expansion emits one tag/char
};

inline bool hasTags(std::u16string_view s) {
    return s.find(u"[c/") != std::u16string_view::npos ||
           s.find(u"[g/") != std::u16string_view::npos;
}

inline int hexVal(char16_t c) {
    if (c >= u'0' && c <= u'9') return c - u'0';
    if (c >= u'a' && c <= u'f') return c - u'a' + 10;
    if (c >= u'A' && c <= u'F') return c - u'A' + 10;
    return -1;
}

// "[c/RRGGBB:" or "[g/RRGGBB/RRGGBB...:" at s[i]; returns stops + tag length.
inline bool tagAt(std::u16string_view s, size_t i, bool& gradient,
                  std::vector<int32_t>& stops, size_t& tagLen) {
    if (i + 3 >= s.size() || s[i] != u'[' || s[i + 2] != u'/') return false;
    gradient = s[i + 1] == u'g';
    if (!gradient && s[i + 1] != u'c') return false;
    stops.clear();
    size_t p = i + 3;
    for (;;) {
        if (p + 6 > s.size()) return false;
        int32_t rgb = 0;
        for (int k = 0; k < 6; ++k) {
            int v = hexVal(s[p + k]);
            if (v < 0) return false;
            rgb = (rgb << 4) | v;
        }
        stops.push_back(rgb);
        p += 6;
        if (p < s.size() && s[p] == u':' && (!gradient || stops.size() >= 2)) break;
        if (!gradient || stops.size() >= 64 || p >= s.size() || s[p] != u'/')
            return false;
        ++p;
    }
    tagLen = p + 1 - i;
    return true;
}

inline size_t matchingBracket(std::u16string_view s, size_t open) {
    int depth = 0;
    for (size_t k = open; k < s.size(); ++k) {
        if (s[k] == u'[') ++depth;
        else if (s[k] == u']' && --depth == 0) return k;
    }
    return std::u16string_view::npos;
}

inline int32_t gradientAt(const std::vector<int32_t>& stops, float t) {
    float x = (t < 0 ? 0 : t > 1 ? 1 : t) * float(stops.size() - 1);
    size_t a = size_t(x);
    if (a > stops.size() - 2) a = stops.size() - 2;
    float f = x - float(a);
    int32_t out = 0;
    for (int shift : {16, 8, 0}) {
        int lo = (stops[a] >> shift) & 0xFF, hi = (stops[a + 1] >> shift) & 0xFF;
        out |= int32_t(lo + (hi - lo) * f) << shift;
    }
    return out;
}

inline void pushRun(std::vector<Run>& runs, std::u16string text, int32_t rgb,
                    bool perChar = false) {
    if (text.empty()) return;
    if (!runs.empty() && runs.back().rgb == rgb && runs.back().perChar == perChar)
        runs.back().text += text;
    else
        runs.push_back({std::move(text), rgb, perChar});
}

inline void parseInto(std::u16string_view s, int32_t base, int depth,
                      std::vector<Run>& runs) {
    size_t i = 0;
    while (i < s.size()) {
        if (s.compare(i, 3, u"[n]") == 0) {
            pushRun(runs, u"\n", base);
            i += 3;
            continue;
        }
        bool gradient;
        std::vector<int32_t> stops;
        size_t tagLen;
        size_t close = std::u16string_view::npos;
        if (depth < 8 && tagAt(s, i, gradient, stops, tagLen))
            close = matchingBracket(s, i);
        if (close == std::u16string_view::npos) {
            pushRun(runs, std::u16string(1, s[i++]), base);
            continue;
        }
        std::u16string_view inner = s.substr(i + tagLen, close - i - tagLen);
        if (!gradient) {
            parseInto(inner, stops[0], depth + 1, runs);
        } else {
            std::vector<Run> flat;
            parseInto(inner, -1, depth + 1, flat);
            size_t total = 0;
            for (auto& r : flat) total += r.text.size();
            size_t at = 0;
            for (auto& r : flat)
                for (char16_t ch : r.text) {
                    float t = total <= 1 ? 0 : float(at) / float(total - 1);
                    pushRun(runs, std::u16string(1, ch),
                            r.rgb >= 0 ? r.rgb : gradientAt(stops, t), true);
                    ++at;
                }
        }
        i = close + 1;
    }
}

inline std::vector<Run> parse(std::u16string_view s) {
    std::vector<Run> runs;
    parseInto(s, -1, 0, runs);
    return runs;
}

inline std::u16string plain(const std::vector<Run>& runs) {
    std::u16string out;
    for (auto& r : runs) out += r.text;
    return out;
}

// Chat already parses [c/...] natively; expand only gradients into per-char
// [c/...] tags so the native parser does the rest. Nullopt: nothing to do.
inline std::optional<std::u16string> expandGradientForChat(std::u16string_view s) {
    if (s.find(u"[g/") == std::u16string_view::npos) return std::nullopt;
    auto runs = parse(s);
    bool any = false;
    for (auto& r : runs) any |= r.perChar;
    if (!any) return std::nullopt;
    static constexpr char16_t kHex[] = u"0123456789ABCDEF";
    std::u16string out;
    for (auto& r : runs) {
        if (r.rgb < 0) { out += r.text; continue; }
        if (!r.perChar && r.text.find_first_of(u"[]") != std::u16string::npos) {
            out += r.text;  // brackets would break the re-emitted tag
            continue;
        }
        if (!r.perChar) {  // re-emit the original [c/...] run as one tag
            out += u"[c/";
            for (int shift = 20; shift >= 0; shift -= 4)
                out += kHex[(r.rgb >> shift) & 0xF];
            out += u':';
            out += r.text;
            out += u']';
            continue;
        }
        for (char16_t ch : r.text) {
            if (ch == u'[' || ch == u']') { out += ch; continue; }
            out += u"[c/";
            for (int shift = 20; shift >= 0; shift -= 4)
                out += kHex[(r.rgb >> shift) & 0xF];
            out += u':';
            out += ch;
            out += u']';
        }
    }
    if (out.size() > 8192) return std::nullopt;
    return out;
}

// UTF-16 (game strings) to UTF-8 for il2cpp_string_new; pure, host-tested.
inline std::string utf8(std::u16string_view s) {
    std::string out;
    for (size_t i = 0; i < s.size(); ++i) {
        uint32_t cp = s[i];
        if (cp >= 0xD800 && cp < 0xDC00 && i + 1 < s.size() &&
            s[i + 1] >= 0xDC00 && s[i + 1] < 0xE000)
            cp = 0x10000 + ((cp - 0xD800) << 10) + (s[++i] - 0xDC00);
        if (cp < 0x80) out += char(cp);
        else if (cp < 0x800) { out += char(0xC0 | cp >> 6); out += char(0x80 | (cp & 0x3F)); }
        else if (cp < 0x10000) {
            out += char(0xE0 | cp >> 12); out += char(0x80 | ((cp >> 6) & 0x3F));
            out += char(0x80 | (cp & 0x3F));
        } else {
            out += char(0xF0 | cp >> 18); out += char(0x80 | ((cp >> 12) & 0x3F));
            out += char(0x80 | ((cp >> 6) & 0x3F)); out += char(0x80 | (cp & 0x3F));
        }
    }
    return out;
}

}  // namespace bl::runtime::texttags
