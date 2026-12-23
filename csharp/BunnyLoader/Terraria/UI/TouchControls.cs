using Microsoft.Xna.Framework;

namespace Terraria.UI;

/// <summary>How a mod UI blocks the game's touch controls while open.</summary>
public enum TouchControlBlockMode
{
    /// <summary>No blocking (default).</summary>
    None,

    /// <summary>Block every game touch control while the UI is open.</summary>
    FullScreen,

    /// <summary>Block only touches on the UI itself; controls outside keep working.</summary>
    Regional,
}

/// <summary>Opt-in blocking of the game's touch controls behind a mod UI.</summary>
public static class TouchControls
{
    /// <summary>Block touch controls while called every frame; expires on its own when calls stop, so controls always come back. Game thread only.</summary>
    public static void SuppressGameControlsThisFrame() => UIInput.SuppressTouchControls();

    /// <summary>Like <see cref="SuppressGameControlsThisFrame"/>, but only inside <paramref name="region"/> (UI coordinates). Game thread only.</summary>
    public static void SuppressGameControlsInRegionThisFrame(Rectangle region) =>
        UIInput.SuppressTouchControlsInRegion(region);
}
