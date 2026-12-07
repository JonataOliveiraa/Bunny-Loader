using Terraria;

namespace BunnyLoader;

public sealed class ConsoleGlobals
{
    public Player player => Main.LocalPlayer;

    public void print(object? value)
    {
        string text = value as string ?? DevConsole.Format(value);
        Main.NewText(text, 255, 255, 255, false);
        DevConsole.Print('p', text);
    }
}
