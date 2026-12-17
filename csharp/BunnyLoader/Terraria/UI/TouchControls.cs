using Microsoft.Xna.Framework;

namespace Terraria.UI;

/// <summary>
/// How a mod UI blocks the game's touch controls while it is open.
/// </summary>
public enum TouchControlBlockMode
{
    /// <summary>No blocking (default).</summary>
    None,

    /// <summary>
    /// Block every game touch control while the UI is open: move/aim/jump
    /// buttons and touches behind the window stop working.
    /// </summary>
    FullScreen,

    /// <summary>
    /// Block only touches that land on the UI itself. Controls outside
    /// the window keep working normally, so a side panel (boss checklist,
    /// AFK helper, ...) can stay open while the player walks and fights:
    /// a button behind the panel does not receive the touch, the walk
    /// button outside it does.
    /// </summary>
    Regional,
}

/// <summary>
/// Opt-in control over the game's touch controls (move/aim/jump buttons and
/// touches behind a mod UI) while a mod interface is open.
/// </summary>
public static class TouchControls
{
    /// <summary>
    /// Blocks the game's touch controls for as long as the mod keeps calling
    /// this every frame (for example from a GameInterfaceLayer draw or a
    /// ModSystem update while its UI is open). The block expires on its own
    /// shortly after the calls stop, so closing the UI, an error in the mod,
    /// or disabling the mod always gives the controls back: there is no
    /// matching "unblock" call to forget.
    /// Mods using <see cref="UserInterface"/> can instead set
    /// <see cref="UserInterface.BlockGameTouchControls"/> once.
    /// Call from the game thread only.
    /// </summary>
    public static void SuppressGameControlsThisFrame() => UIInput.SuppressTouchControls();

    /// <summary>
    /// Regional version of <see cref="SuppressGameControlsThisFrame"/>:
    /// blocks only touches inside <paramref name="region"/> (UI
    /// coordinates, same space as UI element dimensions) while the mod
    /// keeps calling this every frame. Controls outside the region keep
    /// working. Expires on its own when the calls stop.
    /// Call from the game thread only.
    /// </summary>
    public static void SuppressGameControlsInRegionThisFrame(Rectangle region) =>
        UIInput.SuppressTouchControlsInRegion(region);
}
