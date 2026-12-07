using System.Collections.Generic;
using System.Linq;

namespace CsTile;

public static class HookOrder
{
    static readonly Dictionary<string, int> calls = new();

    static int next;

    public static void Mark(string hook) => calls.TryAdd(hook, ++next);

    public static void Reset()
    {
        calls.Clear();
        next = 0;
    }

    public static bool InOrder(params string[] hooks)
    {
        int last = 0;
        foreach (string hook in hooks)
        {
            if (!calls.TryGetValue(hook, out int at) || at <= last)
                return false;
            last = at;
        }

        return true;
    }

    public static string Calls => string.Join(" ", calls.OrderBy(c => c.Value).Select(c => c.Key));
}
