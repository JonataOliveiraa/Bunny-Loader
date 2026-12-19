// Host test for the in-game color/gradient tag parser.
// Build: g++ -std=c++20 -I app/src/main/cpp tests/ui/TextTagsParseTest.cpp -o /tmp/tags && /tmp/tags
#include "content/ui/TextTagsParse.h"
#include <cassert>
#include <cstdio>

using namespace bl::runtime::texttags;

int main() {
    // Hover case from bench v64: two [c/...] runs + plain life text.
    auto hover = parse(u"[c/FF00FF:Slime] [c/00BFFF:Colorido]: 50/50");
    assert(plain(hover) == u"Slime Colorido: 50/50");
    assert(hover[0].rgb == 0xFF00FF && hover[2].rgb == 0x00BFFF);
    assert(hover.back().rgb == -1);

    // Gradient 2 stops: ends exact, middle truncated like the launcher.
    auto two = parse(u"[g/FF0000/0000FF:abc]");
    assert(plain(two) == u"abc" && two.size() == 3);
    assert(two[0].rgb == 0xFF0000 && two[1].rgb == 0x7F007F &&
           two[2].rgb == 0x0000FF);

    // Gradient 3 and 4 stops land on stops at character positions.
    auto three = parse(u"[g/FF0000/00FF00/0000FF:abc]");
    assert(three[1].rgb == 0x00FF00);
    auto four = parse(u"[g/FF0000/FFFF00/00FF00/0000FF:abcd]");
    assert(four[1].rgb == 0xFFFF00 && four[2].rgb == 0x00FF00 &&
           four[3].rgb == 0x0000FF);

    // Many stops: 16 land exactly; 64 accepted, 65 stays literal.
    auto many = parse(u"[g/000000/111111/222222/333333/444444/555555/666666/"
                      u"777777/888888/999999/AAAAAA/BBBBBB/CCCCCC/DDDDDD/"
                      u"EEEEEE/FFFFFF:abcdefghijklmnop]");
    assert(many.size() == 16 && many[0].rgb == 0x000000 &&
           many[7].rgb == 0x777777 && many[15].rgb == 0xFFFFFF);
    std::u16string tag64 = u"[g/", tag65 = u"[g/";
    for (int k = 0; k < 65; ++k) {
        if (k) { tag65 += u'/'; if (k < 64) tag64 += u'/'; }
        if (k < 64) tag64 += u"FF0000";
        tag65 += u"FF0000";
    }
    assert(plain(parse(tag64 + u":x]")) == u"x");
    assert(plain(parse(tag65 + u":x]")) == tag65 + u":x]");

    // Nested [c/...] wins inside a gradient; gradient keeps advancing.
    auto nested = parse(u"[g/FF0000/0000FF:a[c/00FF00:b]c]");
    assert(plain(nested) == u"abc" && nested[1].rgb == 0x00FF00 &&
           nested[2].rgb == 0x0000FF);

    // Invalid/unclosed tags stay literal; plain text untouched.
    for (auto bad : {u"[c/XYZ:oi]", u"[c/FF0000:sem fechar", u"[g/FF0000:uma]",
                     u"[g/FF0000/XYZ:oi]", u"[g/FF0000/0000FF:sem fechar",
                     u"texto puro"})
        assert(plain(parse(bad)) == std::u16string(bad));

    // [n] becomes newline; accents survive.
    assert(plain(parse(u"[c/FF0000:ação][n]fim")) == u"ação\nfim");

    // Chat expansion: gradient -> per-char [c/...], [c/...] kept as one tag.
    auto chat = expandGradientForChat(u"[g/FF0000/0000FF:ab] [c/00FF00:ok]");
    assert(chat && *chat == u"[c/FF0000:a][c/0000FF:b] [c/00FF00:ok]");
    assert(!expandGradientForChat(u"[c/FF0000:so cor]"));
    assert(!expandGradientForChat(u"sem tag"));

    // UTF-16 -> UTF-8 for il2cpp_string_new: accent + surrogate pair.
    assert(utf8(u"ação \U0001F600") == "ação \xF0\x9F\x98\x80");

    std::puts("TextTagsParseTest: ok");
}
