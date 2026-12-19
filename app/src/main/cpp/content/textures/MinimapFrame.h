#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace bl::runtime::textures {

std::string minimapFrameFallback(const std::string& key);
bool fitMinimapFrame(const std::string& key, std::vector<uint8_t>& rgba, int& width, int& height, int targetWidth, int targetHeight);

}
