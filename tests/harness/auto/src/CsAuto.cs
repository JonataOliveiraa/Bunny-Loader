using System;
using System.IO;
using BunnyLoader.Interop;
using Microsoft.Xna.Framework;
using Terraria;
using Terraria.ID;
using Terraria.IO;
using Terraria.ModLoader;

namespace CsAuto;

public sealed class CsAutoMod : Mod
{
    const float ClientOffset = 12 * 16f;
    const int TitleFrames = 150;
    const double RetrySeconds = 6, StuckSeconds = 40;

    static string last = "";
    static bool moved, cleaned, contentReady;
    static string[]? role;
    static int titleFrames, attempts, lastMode = -1;
    static string lastStatus = "";
    static DateTime nextTry, attemptAt;
    static GameHandle? clientBuffer;

    static CsAutoMod Instance => ModContent.GetInstance<CsAutoMod>();

    public override void Load()
    {
        On_Main.DoUpdate += DoUpdate;
        On_Player.DropTombstone += (orig, self, coinsOwned, deathText, hitDirection) => { };
        ReadRole();
    }

    public override void PostSetupContent() => contentReady = true;

    void ReadRole()
    {
        try
        {
            string path = Path.Combine(Folder, "role.txt");
            if (!File.Exists(path)) return;
            string text = File.ReadAllText(path).Trim();
            if (text.Length == 0) return;
            role = text.Split(' ', StringSplitOptions.RemoveEmptyEntries);
            Logger.Info($"csauto role {text}");
        }
        catch (Exception e) { Logger.Info($"csauto role unreadable: {e.Message}"); }
    }

    static void DoUpdate(On_Main.orig_DoUpdate orig, Main self, GameTime gameTime)
    {
        orig(self, gameTime);
        try
        {
            if (Main.gameMenu) moved = cleaned = false;
            else if (!cleaned && Main.netMode != 1) ClearTombstones();
            else if (!moved && Main.netMode == 1) MoveClient();
            if (Main.gameMenu) Drive();
            string state = Main.gameMenu
                ? $"menu mode={Main.menuMode} mp={Main.menuMultiplayer} server={Main.menuServer} net={Main.netMode}"
                : $"world net={Main.netMode} players={Players()} paused={Main.gamePaused}";
            if (state == last) return;
            last = state;
            Instance.Logger.Info($"csauto state {state}");
        }
        catch (Exception e) { Instance.Logger.Info($"csauto threw {e}"); }
    }

    static int syncPoll;
    static bool syncAccepted;

    static void AcceptModSync()
    {
        if (syncAccepted || role == null || role[0] != "client" || ++syncPoll % 60 != 0) return;
        Type? hooks = typeof(Mod).Assembly.GetType("Terraria.ModLoader.Core.ServerSyncHooks");
        var call = hooks?.GetMethod("Call", System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Static);
        if (call == null) return;
        string? state = call.Invoke(null, new object?[] { "state", null }) as string;
        if (state == null || !state.Contains("\"phase\":\"ready\"")) return;
        syncAccepted = true;
        Instance.Logger.Info($"csauto accepts the mod sync: {state}");
        call.Invoke(null, new object?[] { "apply", null });
    }

    static void Drive()
    {
        HideControlsPrompt();
        AcceptModSync();
        if (Main.menuMode != lastMode)
        {
            string status = Main.statusText ?? "";
            if (attempts > 0 && (lastMode == 10 || lastMode == 14) && Main.menuMode != 10 && Main.menuMode != 14)
                Instance.Logger.Info($"csauto left the connection screen: mode {lastMode} -> {Main.menuMode} status \"{status}\"");
            lastMode = Main.menuMode;
        }

        if (attempts > 0 && Main.menuMode == 14 && (Main.statusText ?? "") != lastStatus)
        {
            lastStatus = Main.statusText ?? "";
            Instance.Logger.Info($"csauto status \"{lastStatus}\"");
        }

        if (role == null || !contentReady) return;
        DateTime now = DateTime.UtcNow;
        if (Main.menuMode != 0)
        {
            titleFrames = 0;
            if (attemptAt != default && now - attemptAt > TimeSpan.FromSeconds(StuckSeconds) && Main.menuMode != 10)
            {
                Instance.Logger.Info($"csauto stuck at menu mode {Main.menuMode}; back to the title");
                attemptAt = default;
                Main.netMode = 0;
                Main.menuMode = 0;
            }
            return;
        }

        if (++titleFrames < TitleFrames || now < nextTry) return;
        nextTry = now.AddSeconds(RetrySeconds);
        attemptAt = now;
        attempts++;
        string kind = role[0];
        Instance.Logger.Info($"csauto attempt {attempts}: {string.Join(' ', role)}");
        if (kind == "host" && role.Length >= 3) Host(role[1], role[2], role.Length >= 4 ? role[3] : "");
        else if (kind == "client" && role.Length >= 4) Join(role[1], role[2], int.Parse(role[3]), role.Length >= 5 ? role[4] : "");
        else if (kind == "single" && role.Length >= 3) Single(role[1], role[2]);
        else Instance.Logger.Info("csauto role not understood");
    }

    static void HideControlsPrompt()
    {
        GUIInstance gui = GUIInstance.Active;
        if (gui.IsNull) return;
        GUIConfigureTouchControlsPopup popup = gui.GUIConfigureTouchControlsPopup;
        if (!popup.IsNull && !popup.DisableCheck) popup.DisableCheck = true;
    }

    static PlayerFileData FindPlayer(string name)
    {
        Main.LoadPlayers();
        var players = new GameList(Main.PlayerList);
        for (int i = 0; !players.IsNull && i < players.Count; i++)
        {
            var data = new PlayerFileData(players.Get<IntPtr>(i));
            if (!data.IsNull && (data.Name == name || data.GetFileName(false) == name)) return data;
        }

        Instance.Logger.Info($"csauto player '{name}' not found");
        return default;
    }

    static WorldFileData FindWorld(string name)
    {
        Main.LoadWorlds();
        var worlds = new GameList(Main.WorldList);
        for (int i = 0; !worlds.IsNull && i < worlds.Count; i++)
        {
            var data = new WorldFileData(worlds.Get<IntPtr>(i));
            if (!data.IsNull && (data.GetFileName(false) == name || data.Name == name)) return data;
        }

        Instance.Logger.Info($"csauto world '{name}' not found");
        return default;
    }

    static bool Select(string playerName)
    {
        PlayerFileData player = FindPlayer(playerName);
        if (player.IsNull) return false;
        Main.SelectPlayer(player);
        return true;
    }

    static void Host(string playerName, string worldName, string password)
    {
        if (!Select(playerName)) return;
        WorldFileData world = FindWorld(worldName);
        if (world.IsNull) return;
        world.SetAsActive();
        Main.menuMultiplayer = true;
        Main.menuServer = true;
        Netplay.ServerPassword = password;
        GUIMultiplayerHost host = GUIInstance.Active.GUIMultiplayerHost;
        if (host.IsNull)
        {
            Instance.Logger.Info("csauto no host menu to start the server from");
            return;
        }

        if (host.maxPlayers < 2) host.maxPlayers = 8;
        host._password = password;
        Instance.Logger.Info($"csauto hosting {worldName} as {playerName}");
        host.HostServer();
        Instance.Logger.Info($"csauto server password set: {Netplay.ServerPassword.Length > 0}");
    }

    static void Join(string playerName, string address, int port, string password)
    {
        if (!Select(playerName)) return;
        var buffers = NetMessage.buffer;
        if (!buffers.IsNull && buffers.Length > 256 && buffers[256].IsNull)
        {
            MessageBuffer buffer = MessageBuffer.New();
            buffer.whoAmI = 256;
            clientBuffer?.Dispose();
            clientBuffer = new GameHandle(buffer.Pointer);
            buffers[256] = buffer;
        }

        Main.menuMultiplayer = true;
        Main.menuServer = false;
        Main.netMode = 1;
        Netplay.ListenPort = port;
        Netplay.ServerPassword = password;
        Main.autoPass = password.Length > 0;
        Main.getIP = address;
        if (!Netplay.SetRemoteIP(address))
        {
            Instance.Logger.Info($"csauto the address {address} was refused");
            Main.netMode = 0;
            return;
        }

        MPSessionManager sessions = MPSessionManager.Instance;
        if (!sessions.IsNull)
            sessions.CurrentSession = sessions.CreateNewDirectSession(PlatformUser.CurrentUser, MPSessionManager.LobbyState.InProgress, address, port);
        Instance.Logger.Info($"csauto joining {address}:{port} as {playerName}");
        Main.menuMode = 10;
        Netplay.StartTcpClient(false);
    }

    static void Single(string playerName, string worldName)
    {
        if (!Select(playerName)) return;
        WorldFileData world = FindWorld(worldName);
        if (world.IsNull) return;
        world.SetAsActive();
        Main.menuMultiplayer = false;
        Main.menuServer = false;
        Main.netMode = 0;
        Instance.Logger.Info($"csauto playing {worldName} as {playerName}");
        Main.menuMode = 10;
        WorldGen.playWorld();
    }

    static void MoveClient()
    {
        Player me = Main.LocalPlayer;
        if (me.IsNull || !me.active || me.velocity.Y != 0f) return;
        moved = true;
        me.position = new Vector2(me.position.X + ClientOffset, me.position.Y);
        NetMessage.SendData(13, number: Main.myPlayer);
        Instance.Logger.Info($"csauto moved the client {ClientOffset / 16f} tiles right");
    }

    static void ClearTombstones()
    {
        cleaned = true;
        TileData tiles = Main.tile;
        int bottom = Math.Min(Main.maxTilesY - 1, (int)Main.worldSurface + 100), removed = 0;
        for (int x = 1; x < Main.maxTilesX - 1; x++)
            for (int y = 1; y < bottom; y++)
            {
                Tile tile = tiles[x, y];
                if (!tile.HasTile || tile.TileType != TileID.Tombstones) continue;
                WorldGen.KillTile(x, y, noItem: true);
                removed++;
            }
        if (removed == 0) return;
        Instance.Logger.Info($"csauto removed {removed} tombstone tile(s)");
        if (Main.netMode == 0) WorldFile.SaveWorld();
    }

    static int Players()
    {
        int count = 0;
        for (int i = 0; i < 255; i++)
            if (Main.player[i].active) count++;
        return count;
    }
}
