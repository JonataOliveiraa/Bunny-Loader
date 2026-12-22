#include "Game.h"
#include "content/common/PngDecode.h"

#include <fstream>

namespace bl::runtime::content {

bool decodePngFile(const std::string& path, bool bottomUp, int* width, int* height,
                   std::vector<uint8_t>& rgba, std::string* error) {
    ++game().decodes;
    std::ifstream in(path);
    if (!(in >> *width >> *height) || *width <= 0 || *height <= 0) {
        if (error) *error = "not a PNG";
        return false;
    }
    rgba.assign(static_cast<size_t>(*width) * *height * 4, 0);
    for (int y = 0; y < *height; ++y) {
        const int row = bottomUp ? *height - 1 - y : y;
        for (int x = 0; x < *width; ++x) {
            uint8_t* pixel = rgba.data() + (static_cast<size_t>(y) * *width + x) * 4;
            pixel[0] = static_cast<uint8_t>(row & 255);
            pixel[1] = static_cast<uint8_t>(row >> 8);
            pixel[2] = static_cast<uint8_t>(x & 255);
            pixel[3] = 255;
        }
    }
    return true;
}

}
