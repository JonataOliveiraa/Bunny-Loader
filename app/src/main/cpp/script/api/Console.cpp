#include "script/api/Console.h"

#include "core/Log.h"
#include "script/dotnet/DotnetHost.h"

#include <unistd.h>

#include <atomic>
#include <deque>
#include <mutex>
#include <optional>

namespace bl::script {

namespace {

constexpr size_t kMaxEntries = 400;

std::mutex g_mutex;
std::deque<std::string> g_out;
std::deque<std::string> g_csCode;

struct CompleteRequest {
    std::string code;
    int cursor = 0;
    int serial = 0;
};
std::optional<CompleteRequest> g_complete;

bool g_csActive = false;
std::atomic<bool> g_pending{false};

void push(char kind, const std::string& text) {
    std::lock_guard<std::mutex> guard(g_mutex);
    g_out.push_back(std::string(1, kind) + text);
    while (g_out.size() > kMaxEntries) g_out.pop_front();
}

void onLogLine(int level, const char* line) {
    push(level >= ANDROID_LOG_ERROR ? 'e' : level >= ANDROID_LOG_WARN ? 'w' : 'l', line);
}

}

void consoleSubmit(std::string code) {
    {
        std::lock_guard<std::mutex> guard(g_mutex);
        g_csCode.push_back(std::move(code));
    }
    g_pending.store(true, std::memory_order_release);
}

void consoleComplete(std::string code, int cursor, int serial) {
    {
        std::lock_guard<std::mutex> guard(g_mutex);
        g_complete = CompleteRequest{std::move(code), cursor, serial};
    }
    g_pending.store(true, std::memory_order_release);
}

void consolePrint(char kind, const std::string& text) {
    push(kind, text);
}

void installConsoleLog() {
    log::onLine(&onLogLine);
}

std::vector<std::string> consoleTake() {
    std::lock_guard<std::mutex> guard(g_mutex);
    std::vector<std::string> out(g_out.begin(), g_out.end());
    g_out.clear();
    return out;
}

void tickConsole() {
    if (g_csActive) dotnet::host().consoleTick();
    if (!g_pending.exchange(false, std::memory_order_acq_rel)) return;
    {
        std::deque<std::string> cs;
        std::optional<CompleteRequest> complete;
        {
            std::lock_guard<std::mutex> guard(g_mutex);
            cs.swap(g_csCode);
            complete.swap(g_complete);
        }
        for (const std::string& code : cs) {
            if (dotnet::host().consoleSubmit(code)) {
                g_csActive = true;
            } else {
                push('x', "C#: the .NET runtime is not running");
            }
        }
        if (complete) dotnet::host().consoleComplete(complete->code, complete->cursor, complete->serial);
    }
}

}
