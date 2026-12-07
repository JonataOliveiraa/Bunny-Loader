#pragma once
#include <string>
#include <vector>

namespace bl::dotnet {

void consoleSubmit(std::string code);
void consoleComplete(std::string code, int cursor, int serial);
std::vector<std::string> consoleTake();

void tickConsole();

void consolePrint(char kind, const std::string& text);

void installConsoleLog();

}
