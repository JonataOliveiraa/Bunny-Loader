#include "content/textures/MinimapFrame.h"

#include <algorithm>
#include <cstdlib>
#include <string_view>

namespace bl::runtime::textures {
namespace {
constexpr std::string_view kFolder = "images/ui/minimap/";
constexpr std::string_view kFrame = "/minimapframe";
constexpr std::string_view kLargeFrame = "/minimapframeconsole";
constexpr int kMapSide = 240;
constexpr int kMargin = 15;
constexpr int kSmallBottomMargin = 12;

constexpr std::string_view kStyles[] = {"default", "golden", "remix", "sticks", "stonegold", "twigleaf", "leaf", "retro", "valkyrie"};

// PC frame sizes and where the map starts in them. By size, not style: packs copy one image to all styles.
struct PcFrame { int width, height, left, top; };
constexpr PcFrame kPcFrames[] = {
    {256, 264, 8, 15}, {252, 268, 10, 10}, {252, 256, 10, 10}, {270, 272, 15, 15}, {272, 270, 20, 20}, {270, 270, 20, 20},
};

std::string keyOf(std::string_view style, std::string_view frame) {
    return std::string(kFolder) + std::string(style) + std::string(frame);
}

int lineDifference(const std::vector<uint8_t>& rgba, int width, int a, int b) {
    const uint8_t* p = rgba.data() + static_cast<size_t>(a) * width * 4;
    const uint8_t* q = rgba.data() + static_cast<size_t>(b) * width * 4;
    int total = 0;
    for (int x = 0; x < width; ++x, p += 4, q += 4) {
        total += std::abs(p[3] - q[3]);
        for (int c = 0; c < 3; ++c) total += std::abs(p[c] * p[3] - q[c] * q[3]) / 255;
    }
    return total;
}

void resizeRows(std::vector<uint8_t>& rgba, int width, int& height, int target) {
    if (target == height || target < 2 || height < 2) return;
    std::vector<int64_t> change(static_cast<size_t>(height) + 1, 0);
    for (int y = 1; y < height; ++y) change[y + 1] = change[y] + lineDifference(rgba, width, y, y - 1);
    const int count = std::abs(height - target);
    int best = height / 2;
    int64_t bestCost = -1;
    if (target < height) {
        for (int y = 1; y + count < height; ++y) {
            const int64_t cost = change[y + count] - change[y] + 8ll * lineDifference(rgba, width, y - 1, y + count);
            if (bestCost < 0 || cost < bestCost) { best = y; bestCost = cost; }
        }
    } else {
        for (int y = 8; y + 9 <= height; ++y) {
            const int64_t cost = change[y + 9] - change[y - 7];
            if (bestCost < 0 || cost < bestCost) { best = y; bestCost = cost; }
        }
    }
    const auto line = static_cast<std::ptrdiff_t>(width) * 4;
    if (target < height) {
        rgba.erase(rgba.begin() + best * line, rgba.begin() + (best + count) * line);
    } else {
        const std::vector<uint8_t> row(rgba.begin() + best * line, rgba.begin() + (best + 1) * line);
        std::vector<uint8_t> extra;
        for (int i = 0; i < count; ++i) extra.insert(extra.end(), row.begin(), row.end());
        rgba.insert(rgba.begin() + best * line, extra.begin(), extra.end());
    }
    height = target;
}

void transpose(std::vector<uint8_t>& rgba, int& width, int& height) {
    std::vector<uint8_t> out(rgba.size());
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            std::copy_n(rgba.data() + (static_cast<size_t>(y) * width + x) * 4, 4, out.data() + (static_cast<size_t>(x) * height + y) * 4);
        }
    }
    rgba.swap(out);
    std::swap(width, height);
}
}

std::vector<std::string> minimapFrameKeys() {
    std::vector<std::string> keys;
    for (const auto style : kStyles) {
        for (const auto frame : {kFrame, kLargeFrame}) keys.push_back(keyOf(style, frame));
    }
    return keys;
}

// The key's own style first, then the others in the game's order.
std::vector<std::string> minimapFrameSources(const std::string& key) {
    const bool large = std::string_view(key).ends_with(kLargeFrame);
    std::vector<std::string> sources;
    const auto add = [&](std::string_view style) {
        if (large) sources.push_back(keyOf(style, kLargeFrame));
        sources.push_back(keyOf(style, kFrame));
    };
    for (const auto style : kStyles) {
        if (key == keyOf(style, large ? kLargeFrame : kFrame)) add(style);
    }
    for (const auto style : kStyles) add(style);
    return sources;
}

bool fitMinimapFrame(std::vector<uint8_t>& rgba, int& width, int& height, int targetWidth, int targetHeight) {
    const auto* pc = std::find_if(std::begin(kPcFrames), std::end(kPcFrames), [&](const PcFrame& f) { return f.width == width && f.height == height; });
    if (pc == std::end(kPcFrames)) return false;
    if (rgba.size() != static_cast<size_t>(width) * height * 4) return false;
    const int bottom = targetHeight < targetWidth ? kSmallBottomMargin : kMargin;
    const int left = std::max(0, kMargin - pc->left);
    const int top = std::max(0, kMargin - pc->top);
    const int right = std::max(0, kMargin - (pc->width - kMapSide - pc->left));
    const int below = std::max(0, bottom - (pc->height - kMapSide - pc->top));
    const int innerWidth = targetWidth - left - right, innerHeight = targetHeight - top - below;
    if (innerWidth < kMapSide / 2 || innerHeight < kMapSide / 2) return false;
    resizeRows(rgba, width, height, innerHeight);
    transpose(rgba, width, height);
    resizeRows(rgba, width, height, innerWidth);
    transpose(rgba, width, height);
    std::vector<uint8_t> canvas(static_cast<size_t>(targetWidth) * targetHeight * 4, 0);
    for (int y = 0; y < height; ++y) {
        std::copy_n(rgba.data() + static_cast<size_t>(y) * width * 4, static_cast<size_t>(width) * 4,
                    canvas.data() + (static_cast<size_t>(y + top) * targetWidth + left) * 4);
    }
    rgba.swap(canvas);
    width = targetWidth;
    height = targetHeight;
    return true;
}

}
