#pragma once
#include <cstdint>
#include <string>
#include <vector>

namespace bl::runtime::textures {

std::vector<std::string> minimapFrameKeys();
std::vector<std::string> minimapFrameSources(const std::string& key);
bool fitMinimapFrame(std::vector<uint8_t>& rgba, int& width, int& height, int targetWidth, int targetHeight);

}
