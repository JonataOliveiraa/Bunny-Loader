namespace Terraria.UI;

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
}
