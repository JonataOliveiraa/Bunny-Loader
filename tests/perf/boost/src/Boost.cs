using System.Runtime.InteropServices;

namespace CsBoost;

static class Boost
{
    [DllImport("libbunny.so")]
    static extern int bl_boost_set(int on);

    [DllImport("libbunny.so")]
    static extern long bl_boost_counter(int index);

    public static bool Set(bool on) => bl_boost_set(on ? 1 : 0) != 0;

    public static long Seen => bl_boost_counter(0);

    public static long Skipped => bl_boost_counter(1);
}
