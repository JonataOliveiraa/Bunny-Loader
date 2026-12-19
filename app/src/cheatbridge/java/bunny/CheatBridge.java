package bunny;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.ViewConfiguration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.TypefaceSpan;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.view.MotionEvent;
import android.view.ViewGroup;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingDeque;
import android.widget.TextView;
import android.widget.Toast;

public class CheatBridge {

    static String tr(String key, Object... args) { return MenuLocalization.text(key, args); }

    public static native void nOnGive(int type, int stack);
    public static native void nOnSpawn(int type, int count);
    public static native String[] nItemNames();
    public static native String[] nNpcNames();
    public static native int nNamesGeneration();
    public static native int[] nNpcFrames();
    public static native byte[] nItemClasses();
    public static native int nVanillaNpcCount();
    public static native String[] nModNpcTextures();
    public static native void nSetPower(int id, int level);
    public static native boolean nInWorld();
    public static native boolean nCheatsBlocked();
    public static native void nSetTimeOfDay(int which);
    public static native int[] nWorldState();
    public static native int nVanillaItemCount();
    public static native String[] nModItemTextures();
    public static native int[] nItemTextureCopies();
    public static native int[] nItemAnimations();
    public static native String[] nModCategories();
    public static native int[] nModCategoryItems(int category);
    public static native byte[] nItemSubClasses();
    public static native byte[] nNpcClasses();
    public static native String[] nBuffNames();
    public static native byte[] nBuffClasses();
    public static native void nOnBuff(int type, int seconds);
    public static native int nVanillaBuffCount();
    public static native String[] nModBuffTextures();
    public static native void nConsoleRun(String code);
    public static native String[] nConsoleTake();
    public static native void nConsoleComplete(String code, int cursor, int serial);
    public static native void nRequestRestart(boolean save);
    public static native void nSetGameFrozen(boolean on);
    public static native boolean nRestartReady();

    static final int PANEL      = 0xFF3F5297;
    static final int PANEL_DARK = 0xFF2C3A6B;
    static final int PANEL_LIT  = 0xFF5468B4;
    static final int OUTLINE    = 0xFF131625;
    static final int GRASS      = 0xFF22A851;
    static final int GRASS_LIT  = 0xFF2EED52;
    static final int INK        = 0xFFFFFFFF;
    static final int INK_DIM    = 0xFFC3CBEA;
    static final int SCRIM      = 0xC0000000;
    static final int BUTTON      = 0xFF5268B6;
    static final int WELL = 0xFF2C3A6B;
    static final int GOLD = 0xFFE9B43A, GOLD_OUTLINE = 0xFF3A2608;
    static final int SELECTED = 0xFF4A5FB0, SELECTED_OUTLINE = 0xFFEBE27F;

    private static Activity sActivity;
    static View sOverlay;

    private static final int CL_OTHER = 0, CL_MELEE = 1, CL_RANGED = 2,
        CL_MAGIC = 3, CL_SUMMON = 4, CL_AMMO = 5, CL_TOOL = 6,
        CL_ACCESSORY = 7, CL_ARMOR = 8, CL_POTION = 9, CL_BLOCK = 10;
    private static final int N_CLASSES = 11;
    private static final int ALL_CLASSES = -1;

    private static final class Catalog {
        int generation;
        String[] itemNames, npcNames;
        String[] itemSearch, npcSearch;
        int[][] byClass;
        int[] allItems, allNpcs;
        int[] npcFrames;
        int[][][] bySub;
        int[][] npcByClass;
        String[] buffNames, buffSearch;
        int[] allBuffs;
        int[][] buffByClass;
    }

    private static final int NPC_OTHER = 0, NPC_BOSS = 1, NPC_MONSTER = 2, NPC_TOWN = 3,
        NPC_CRITTER = 4, N_NPC_CLASSES = 5;
    private static final int N_BUFF_CLASSES = 7;

    private static final String[][] SUB_NAMES = new String[N_CLASSES][];
    static {
        SUB_NAMES[CL_OTHER] = new String[] {"Other", "Materials", "PaintsAndDyes", "Bait",
            "Mounts", "BagsAndCrates"};
        SUB_NAMES[CL_MELEE] = new String[] {"Other", "Swords", "Shortswords", "Spears",
            "FlailsAndMaces", "Yoyos", "Boomerangs"};
        SUB_NAMES[CL_RANGED] = new String[] {"Other", "Bows", "Guns", "RocketLaunchers",
            "Throwables"};
        SUB_NAMES[CL_MAGIC] = new String[] {"Other", "Staves"};
        SUB_NAMES[CL_SUMMON] = new String[] {"Other", "Minions", "Sentries", "Whips"};
        SUB_NAMES[CL_AMMO] = new String[] {"OtherFeminine", "Arrows", "Bullets", "Rockets"};
        SUB_NAMES[CL_TOOL] = new String[] {"OtherFeminine", "Pickaxes", "Axes", "Hammers",
            "DrillsAndChainsaws", "FishingRods", "Hooks"};
        SUB_NAMES[CL_ACCESSORY] = new String[] {"Other", "Wings", "Footwear", "Shields"};
        SUB_NAMES[CL_ARMOR] = new String[] {"OtherFeminine", "Helmets", "Chestplates", "Leggings", "Vanity"};
        SUB_NAMES[CL_POTION] = new String[] {"OtherFeminine", "Healing", "Mana", "Food", "Buffs"};
        SUB_NAMES[CL_BLOCK] = new String[] {"Other", "Blocks", "Walls", "Torches", "FurnitureAndObjects"};
    }
    private static final String[] NPC_CLASS_NAMES = {"Other", "Bosses", "Monsters", "TownNPCs",
        "Critters"};
    private static final String[] BUFF_CLASS_NAMES = {"Other", "Buffs", "Debuffs", "Food",
        "Flasks", "PetsAndLights", "SummonsAndMounts"};

    private static volatile Catalog sCatalog;
    private static final ArrayList<Runnable> sOnCatalogReady = new ArrayList<Runnable>();
    private static boolean sCatalogLoading;

    private static void withCatalog(final Activity act, Runnable onReady) {
        if (sCatalog != null) {
            if (onReady != null) onReady.run();
            return;
        }
        if (onReady != null) sOnCatalogReady.add(onReady);
        if (sCatalogLoading) return;
        sCatalogLoading = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final Catalog c = buildCatalog();
                act.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        sCatalog = c;
                        sCatalogLoading = false;
                        ArrayList<Runnable> queue = new ArrayList<Runnable>(sOnCatalogReady);
                        sOnCatalogReady.clear();
                        for (Runnable r : queue) r.run();
                    }
                });
            }
        }, "bunny-catalog");
        t.setDaemon(true);
        t.start();
    }

    private static Catalog buildCatalog() {
        final long t0 = SystemClock.elapsedRealtime();
        String[] items, npcs, buffs;
        int generation;
        do {
            while ((generation = nNamesGeneration()) < 0) sleepQuietly(80);
            while ((items = nItemNames()) == null) sleepQuietly(80);
            while ((npcs = nNpcNames()) == null) sleepQuietly(80);
            buffs = nBuffNames();
        } while (nNamesGeneration() != generation);
        final long t1 = SystemClock.elapsedRealtime();
        Catalog c = new Catalog();
        c.generation = generation;
        c.itemNames = items;
        c.npcNames = npcs;
        c.npcFrames = nNpcFrames();
        c.allItems = sequence(items.length);
        c.allNpcs = sequence(npcs.length);
        c.byClass = splitByClass(nItemClasses(), items);
        c.bySub = splitBySub(nItemClasses(), nItemSubClasses(), items);
        c.npcByClass = splitGroups(nNpcClasses(), npcs, N_NPC_CLASSES);
        c.itemSearch = normalizeAll(items);
        c.npcSearch = normalizeAll(npcs);
        c.buffNames = buffs != null ? buffs : new String[0];
        c.buffSearch = normalizeAll(c.buffNames);
        c.allBuffs = named(c.buffNames);
        c.buffByClass = splitGroups(nBuffClasses(), c.buffNames, N_BUFF_CLASSES);
        Log.i("BunnyLoader", "menu: catalogo pronto; esperou o nativo " + (t1 - t0)
            + " ms, montou em " + (SystemClock.elapsedRealtime() - t1) + " ms");
        return c;
    }

    private static boolean isStale() {
        Catalog c = sCatalog;
        return c != null && c.generation != nNamesGeneration();
    }

    private static void sleepQuietly(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) {}
    }

    private static int[] sequence(int n) {
        int[] v = new int[Math.max(0, n - 1)];
        for (int k = 0; k < v.length; k++) v[k] = k + 1;
        return v;
    }

    private static int[][] splitByClass(byte[] cls, String[] names) {
        int[] counts = new int[N_CLASSES];
        int end = cls == null ? 0 : Math.min(cls.length, names.length);
        for (int i = 1; i < end; i++) {
            int c = cls[i] & 0xFF;
            if (c < N_CLASSES && names[i] != null) counts[c]++;
        }
        int[][] out = new int[N_CLASSES][];
        for (int c = 0; c < N_CLASSES; c++) out[c] = new int[counts[c]];
        int[] k = new int[N_CLASSES];
        for (int i = 1; i < end; i++) {
            int c = cls[i] & 0xFF;
            if (c < N_CLASSES && names[i] != null) out[c][k[c]++] = i;
        }
        return out;
    }

    private static int[][][] splitBySub(byte[] cls, byte[] sub, String[] names) {
        int[][][] out = new int[N_CLASSES][][];
        for (int c = 0; c < N_CLASSES; c++) {
            int subs = SUB_NAMES[c].length;
            int[] counts = new int[subs];
            int end = cls == null || sub == null ? 0 : Math.min(Math.min(cls.length, sub.length), names.length);
            for (int i = 1; i < end; i++) {
                if ((cls[i] & 0xFF) != c || names[i] == null) continue;
                int k = sub[i] & 0xFF;
                counts[k < subs ? k : 0]++;
            }
            out[c] = new int[subs][];
            for (int k = 0; k < subs; k++) out[c][k] = new int[counts[k]];
            int[] at = new int[subs];
            for (int i = 1; i < end; i++) {
                if ((cls[i] & 0xFF) != c || names[i] == null) continue;
                int k = sub[i] & 0xFF;
                if (k >= subs) k = 0;
                out[c][k][at[k]++] = i;
            }
        }
        return out;
    }

    private static int[][] splitGroups(byte[] cls, String[] names, int n) {
        int[] counts = new int[n];
        int end = cls == null ? 0 : Math.min(cls.length, names.length);
        for (int i = 1; i < end; i++) {
            int c = cls[i] & 0xFF;
            if (c < n && names[i] != null) counts[c]++;
        }
        int[][] out = new int[n][];
        for (int c = 0; c < n; c++) out[c] = new int[counts[c]];
        int[] k = new int[n];
        for (int i = 1; i < end; i++) {
            int c = cls[i] & 0xFF;
            if (c < n && names[i] != null) out[c][k[c]++] = i;
        }
        return out;
    }

    private static int[] named(String[] names) {
        int n = 0;
        for (int i = 1; i < names.length; i++) if (names[i] != null) n++;
        int[] v = new int[n];
        int k = 0;
        for (int i = 1; i < names.length; i++) if (names[i] != null) v[k++] = i;
        return v;
    }

    private static String[] normalizeAll(String[] names) {
        String[] b = new String[names.length];
        for (int i = 0; i < names.length; i++) b[i] = foldAccents(names[i]);
        return b;
    }

    private static int sVanilla = -1, sVanillaNpc = -1, sVanillaBuff = -1;
    private static String[] sModTextures, sModNpcTextures, sModBuffTextures;

    private static void loadModItems() {
        if (sVanilla >= 0) return;
        sVanilla = nVanillaItemCount();
        sModTextures = nModItemTextures();
        sVanillaNpc = nVanillaNpcCount();
        sModNpcTextures = nModNpcTextures();
        sVanillaBuff = nVanillaBuffCount();
        sModBuffTextures = nModBuffTextures();
    }

    private static final int SPR_ITEM = 0, SPR_NPC = 1, SPR_BUFF = 2;
    private static final String[] SPR_DIR = {"item/", "npc/", "buff/"};

    private static volatile int[] sTextureCopies, sItemAnimations;

    private static int[] textureCopies() {
        int[] v = sTextureCopies;
        if (v == null) sTextureCopies = v = nItemTextureCopies();
        return v;
    }

    private static int[] itemAnimations() {
        int[] v = sItemAnimations;
        if (v == null) sItemAnimations = v = nItemAnimations();
        return v;
    }

    private static final String[] VANILLA_PREFIX = {"Terraria/Images/Item_", "Terraria/Images/NPC_", "Terraria/Images/Buff_"};

    private static String vanillaSpriteKey(String texture) {
        for (int kind = 0; kind < VANILLA_PREFIX.length; kind++) {
            String prefix = VANILLA_PREFIX[kind];
            if (!texture.startsWith(prefix)) continue;
            String id = texture.substring(prefix.length());
            if (id.endsWith(".png")) id = id.substring(0, id.length() - 4);
            try { return spriteKey(kind, Integer.parseInt(id)); } catch (NumberFormatException e) { return null; }
        }
        return null;
    }

    private static Bitmap openSprite(Activity a, String key, BitmapFactory.Options o) {
        for (int hop = 0; hop < 4 && key != null; hop++) {
            InputStream in = null;
            try {
                in = a.getAssets().open("sprites/" + key + ".png");
                return BitmapFactory.decodeStream(in, null, o);
            } catch (Throwable t) {
                if (!key.startsWith(SPR_DIR[SPR_ITEM])) return null;
                int id = Integer.parseInt(key.substring(SPR_DIR[SPR_ITEM].length()));
                int[] copies = textureCopies();
                int from = copies != null && id >= 0 && id < copies.length ? copies[id] : -1;
                key = from > 0 && from != id ? spriteKey(SPR_ITEM, from) : null;
            } finally {
                if (in != null) try { in.close(); } catch (Throwable ignored) { }
            }
        }
        return null;
    }

    private static final Map<Bitmap, Integer> sItemOfBitmap =
        Collections.synchronizedMap(new java.util.WeakHashMap<Bitmap, Integer>());

    private static String modTexture(int kind, int id) {
        int vanilla = kind == SPR_NPC ? sVanillaNpc : kind == SPR_BUFF ? sVanillaBuff : sVanilla;
        String[] files = kind == SPR_NPC ? sModNpcTextures : kind == SPR_BUFF ? sModBuffTextures : sModTextures;
        if (vanilla < 0 || id < vanilla || files == null) return null;
        int i = id - vanilla;
        return i < files.length ? files[i] : null;
    }

    private static final int FOLDER_FIELDS = 6;

    private static void addModSections(ArrayList<Section> l) {
        String[] f = nModCategories();
        if (f == null) return;
        String mod = null, modName = null, modIcon = null;
        ArrayList<Section> folders = new ArrayList<Section>();
        for (int c = 0; c + FOLDER_FIELDS - 1 < f.length; c += FOLDER_FIELDS) {
            if (mod != null && !mod.equals(f[c])) {
                l.add(Section.modGroup(modName, modIcon, folders.toArray(new Section[0])));
                folders.clear();
            }
            mod = f[c];
            modName = f[c + 1];
            modIcon = f[c + 2];
            int[] ids = nModCategoryItems(c / FOLDER_FIELDS);
            if (ids == null || ids.length == 0) continue;
            int kind = "npc".equals(f[c + 5]) ? Section.NPC : "buff".equals(f[c + 5]) ? Section.BUFF : Section.ITEM;
            folders.add(Section.modFolder(tr(f[c + 3]), f[c + 4], kind, ids));
        }
        if (mod != null && !folders.isEmpty()) {
            l.add(Section.modGroup(modName, modIcon, folders.toArray(new Section[0])));
        }
    }

    private static final class Section {
        static final int ITEM = 0, NPC = 1, POWER = 2, FOLDERS = 3, BUFF = 4;

        final String title;
        final int kind;
        final int itemClass;
        final String[] fixedNames;
        final int[] fixedIds;
        final String icon;
        int iconItem;
        String iconFile;
        int iconKind = SPR_ITEM;
        int subClass = -1;
        final int defaultQty;
        Section[] children;
        int tab;
        boolean iconTabs, modsRoot;

        int[] ids;
        private String[] fixedSearch;

        private Section(String title, int kind, int itemClass,
                        String[] fixedNames, int[] fixedIds, String icon, int iconItem,
                        int defaultQty) {
            this.title = title; this.kind = kind;
            this.itemClass = itemClass; this.fixedNames = fixedNames; this.fixedIds = fixedIds;
            this.icon = icon; this.iconItem = iconItem; this.defaultQty = defaultQty;
        }

        static Section items(String title, int itemClass, String icon, int iconItem, int qty) {
            return new Section(title, ITEM, itemClass, null, null, icon, iconItem, qty);
        }

        static Section itemSub(String title, int itemClass, int sub, int qty) {
            Section s = new Section(title, ITEM, itemClass, null, null, null, 0, qty);
            s.subClass = sub;
            return s;
        }

        static Section npcClass(String title, int cls) {
            Section s = new Section(title, NPC, ALL_CLASSES, null, null, null, 0, 1);
            s.subClass = cls;
            s.iconKind = SPR_NPC;
            return s;
        }

        static Section buffClass(String title, int cls) {
            Section s = new Section(title, BUFF, ALL_CLASSES, null, null, null, 0, 5);
            s.subClass = cls;
            s.iconKind = SPR_BUFF;
            return s;
        }

        static Section group(String title, String icon, int iconItem, int iconKind,
                             Section[] children) {
            Section s = new Section(title, FOLDERS, ALL_CLASSES, null, null, icon, iconItem, 0);
            s.iconKind = iconKind;
            s.children = children;
            s.fromCatalog = true;
            s.childOne = "CategoryCountOne";
            s.childMany = "CategoryCountOther";
            return s;
        }

        boolean fromCatalog;
        String childOne = "FolderCountOne", childMany = "FolderCountOther";

        static Section mods(Section[] mods) {
            Section first = mods[0];
            Section s = new Section(tr("Mods"), FOLDERS, ALL_CLASSES, null, null, "ic_folder", first.iconItem, 0);
            s.children = mods;
            s.modsRoot = true;
            s.childOne = "ModCountOne";
            s.childMany = "ModCountOther";
            return s;
        }

        static Section npcs(String title, String[] n, int[] i, String icon) {
            return new Section(title, NPC, ALL_CLASSES, n, i, icon, 0, 1);
        }

        int[] powerGroups;

        static Section powers(String title, int iconItem, int... groups) {
            Section s = new Section(title, POWER, ALL_CLASSES, null, null, null, iconItem, 0);
            s.powerGroups = groups;
            return s;
        }

        static Section modFolder(String title, String icon, int kind, int[] ids) {
            Section s = new Section(title, kind, ALL_CLASSES, null, ids,
                null, ids[0], kind == BUFF ? 5 : 1);
            s.iconFile = icon == null || icon.length() == 0 ? null : icon;
            s.iconKind = kind == NPC ? SPR_NPC : kind == BUFF ? SPR_BUFF : SPR_ITEM;
            return s;
        }

        static Section modGroup(String title, String icon, Section[] folders) {
            Section first = folders[0];
            Section s = new Section(title, FOLDERS, ALL_CLASSES, null, null, null,
                first.iconItem, 0);
            s.iconFile = icon == null || icon.length() == 0 ? first.iconFile : icon;
            s.iconKind = first.iconKind;
            s.children = folders;
            return s;
        }

        boolean npc() { return kind == NPC; }
        boolean buff() { return kind == BUFF; }
        int spriteKind() { return npc() ? SPR_NPC : buff() ? SPR_BUFF : SPR_ITEM; }

        int[] filtered;

        int total() { return ids == null ? 0 : ids.length; }
        int count() { return filtered != null ? filtered.length : total(); }
        int indexAt(int position) { return filtered != null ? filtered[position] : position; }

        String nameAt(int k) {
            if (fixedNames != null) return fixedNames[k];
            return (npc() ? sCatalog.npcNames : buff() ? sCatalog.buffNames : sCatalog.itemNames)[ids[k]];
        }

        String searchText(int k) {
            if (fixedNames != null) {
                if (fixedSearch == null) fixedSearch = normalizeAll(fixedNames);
                return fixedSearch[k];
            }
            return (npc() ? sCatalog.npcSearch : buff() ? sCatalog.buffSearch : sCatalog.itemSearch)[ids[k]];
        }

        void applyFilter(String term) {
            String t = foldAccents(term).trim();
            if (t.length() == 0) { filtered = null; return; }
            int id = -1;
            try { id = Integer.parseInt(t); } catch (NumberFormatException e) {}

            final int total = total();
            int[] hits = new int[total];
            int n = 0;
            for (int k = 0; k < total; k++) {
                if (ids[k] == id || searchText(k).startsWith(t)) hits[n++] = k;
            }
            if (t.length() > 1) {
                for (int k = 0; k < total; k++) {
                    String b = searchText(k);
                    if (ids[k] != id && !b.startsWith(t) && b.contains(t)) hits[n++] = k;
                }
            }
            filtered = Arrays.copyOf(hits, n);
        }

        boolean load() {
            if (ids != null) return true;
            Catalog c = sCatalog;
            if (c == null) return false;
            if (fixedIds != null) ids = fixedIds;
            else if (buff()) ids = subClass < 0 ? c.allBuffs : c.buffByClass[subClass];
            else if (npc()) ids = subClass < 0 ? c.allNpcs
                : subClass == NPC_BOSS ? bosses(c) : c.npcByClass[subClass];
            else if (itemClass == ALL_CLASSES) ids = c.allItems;
            else ids = subClass < 0 ? c.byClass[itemClass] : c.bySub[itemClass][subClass];
            if (ids == null) ids = new int[0];
            if (icon == null && iconFile == null && iconItem == 0 && ids.length > 0) iconItem = ids[0];
            return true;
        }
    }

    private static int[] bosses(Catalog c) {
        int[] fixed = CheatData.BOSSES_I;
        int[] mod = c.npcByClass[NPC_BOSS];
        int extra = 0;
        for (int id : mod) if (id >= sVanillaNpc) extra++;
        int[] out = Arrays.copyOf(fixed, fixed.length + extra);
        int k = fixed.length;
        for (int id : mod) if (id >= sVanillaNpc) out[k++] = id;
        return out;
    }

    private static String foldAccents(String s) {
        if (s == null) return "";
        boolean ascii = true;
        for (int i = 0; i < s.length() && ascii; i++) ascii = s.charAt(i) < 128;
        if (ascii) return s.toLowerCase(Locale.ROOT);
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (Character.getType(c) != Character.NON_SPACING_MARK) b.append(c);
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }

    private static Section[] sections() {
        ArrayList<Section> l = new ArrayList<Section>();
        l.add(Section.powers(tr("Superpowers"), 3601, G_PLAYER, G_WORLD, G_EVENTS));

        Section[] items = {
            Section.items(tr("AllItems"), ALL_CLASSES, "ic_sec_tudo_item", 0, 9999),
            classGroup(tr("Melee"), CL_MELEE, "ic_sec_melee", 0, 1),
            classGroup(tr("Ranged"), CL_RANGED, "ic_sec_ranged", 0, 1),
            classGroup(tr("Magic"), CL_MAGIC, "ic_sec_magia", 0, 1),
            classGroup(tr("Summoning"), CL_SUMMON, "ic_sec_invoc", 0, 1),
            classGroup(tr("Ammo"), CL_AMMO, null, 40, 9999),
            classGroup(tr("Tools"), CL_TOOL, null, 3521, 1),
            classGroup(tr("Accessories"), CL_ACCESSORY, "ic_sec_acess", 0, 1),
            classGroup(tr("Armor"), CL_ARMOR, null, 231, 1),
            classGroup(tr("PotionsAndFood"), CL_POTION, "ic_sec_util", 0, 9999),
            classGroup(tr("BlocksAndFurniture"), CL_BLOCK, "ic_sec_blocos", 0, 9999),
            classGroup(tr("Other"), CL_OTHER, null, 29, 9999),
        };
        Section itemGroup = Section.group(tr("Items"), "ic_sec_tudo_item", 0, SPR_ITEM, items);
        itemGroup.iconTabs = true;
        l.add(itemGroup);

        Section[] npcs = {
            Section.npcClass(tr("FilterAll"), -1), Section.npcClass(tr("Bosses"), NPC_BOSS),
            Section.npcClass(tr("Monsters"), NPC_MONSTER), Section.npcClass(tr("TownNPCs"), NPC_TOWN),
            Section.npcClass(tr("Critters"), NPC_CRITTER), Section.npcClass(tr("Other"), NPC_OTHER),
        };
        l.add(Section.group(tr("NPCs"), "ic_sec_tudo_npc", 0, SPR_NPC, npcs));

        Section[] buffs = new Section[BUFF_CLASS_NAMES.length + 1];
        buffs[0] = Section.buffClass(tr("FilterAll"), -1);
        for (int c = 1; c < BUFF_CLASS_NAMES.length; c++) buffs[c] = Section.buffClass(tr(BUFF_CLASS_NAMES[c]), c);
        buffs[BUFF_CLASS_NAMES.length] = Section.buffClass(tr(BUFF_CLASS_NAMES[0]), 0);
        l.add(Section.group(tr("Buffs"), null, 3, SPR_BUFF, buffs));

        ArrayList<Section> mods = new ArrayList<Section>();
        addModSections(mods);
        if (!mods.isEmpty()) l.add(Section.mods(mods.toArray(new Section[0])));
        return l.toArray(new Section[0]);
    }

    private static Section classGroup(String title, int cls, String icon, int iconItem, int qty) {
        String[] names = SUB_NAMES[cls];
        Section[] children = new Section[names.length + 1];
        children[0] = Section.itemSub(tr("FilterAll"), cls, -1, qty);
        for (int k = 1; k < names.length; k++) children[k] = Section.itemSub(tr(names[k]), cls, k, qty);
        children[names.length] = Section.itemSub(tr(names[0]), cls, 0, qty);
        return Section.group(title, icon, iconItem, SPR_ITEM, children);
    }

    private static final String[] POWER_NAME = {
        "ExtraDamage", "SuperSpeed", "SuperJump", "FreezeTime", "Invincible",
        "InfiniteMana", "InfiniteJumps", "TurboMining", "FullVision",
        "Fly", "XRay", "InfiniteMinions", "Rain", "Wind", "Bestiary",
        "Enemies", "MapTeleport", "ClearInventory", "RevealMap",
        "Hardmode", "Difficulty", "QuickRespawn", "RemoveEnemies",
        "StopBiomeSpread", "StopEvents",
        "BloodMoon", "SolarEclipse", "SlimeRain", "GoblinArmy", "FrostLegion",
        "Pirates", "MartianMadness", "PumpkinMoon", "FrostMoon", "Party",
        "Sandstorm",
    };
    private static final String[] POWER_DESC = {
        "ExtraDamageDescription",
        "SuperSpeedDescription",
        "SuperJumpDescription",
        "FreezeTimeDescription",
        "InvincibleDescription",
        "InfiniteManaDescription",
        "InfiniteJumpsDescription",
        "TurboMiningDescription",
        "FullVisionDescription",
        "FlyDescription",
        "XRayDescription",
        "InfiniteMinionsDescription",
        "RainDescription",
        "WindDescription",
        "BestiaryDescription",
        "EnemiesDescription",
        "MapTeleportDescription",
        "ClearInventoryDescription",
        "RevealMapDescription",
        "HardmodeDescription",
        "DifficultyDescription",
        "QuickRespawnDescription",
        "RemoveEnemiesDescription",
        "StopBiomeSpreadDescription",
        "StopEventsDescription",
        "BloodMoonDescription",
        "SolarEclipseDescription",
        "SlimeRainDescription",
        "GoblinArmyDescription",
        "FrostLegionDescription",
        "PiratesDescription",
        "MartianMadnessDescription",
        "MoonEventDescription",
        "MoonEventDescription",
        "PartyDescription",
        "SandstormDescription",
    };
    private static final String[][] POWER_LEVELS = {
        {"x2", "x5", "x10"}, {"x2", "x3"}, {"x2", "x3"},
        {"On"}, {"On"}, {"On"}, {"On"}, {"On"}, {"On"},
        {"SpeedNormal", "SpeedFast"}, {"On"}, {"On"},
        {"On"}, {"On"},
        {},
        {"On"}, {"On"}, {}, {},
        {"On"}, {"Classic", "Expert", "Master", "Journey"},
        {"On"},
        {},
        {"On"}, {},
        {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
    };
    private static final int[] POWER_ICON = {
        1301,
        54,
        2423,
        3099,
        58,
        109,
        53,
        1294,
        296,
        493,
        298,
        1158,
        1244,
        4367,
        3095,
        0,
        2997,
        348,
        1315,
        367,
        3335,
        1291,
        0,
        66,
        3117,
        4271,
        2767,
        23,
        361,
        602,
        672,
        2749,
        1844,
        1958,
        3749,
        857,
    };

    private static final int P_NO_SPAWNS = 15;
    private static final int P_HARDMODE = 19;
    private static final int P_DIFFICULTY = 20;
    private static final int P_TIME_STOP = 3;
    private static final int P_RAIN = 12;
    private static final int P_WIND = 13;
    private static final int P_CLEAR_ENEMIES = 22;
    private static final int P_STOP_INFECTION = 23;

    private static final int SLIDER_LEVELS = 101;

    private static boolean isSlider(int id) {
        return id == P_RAIN || id == P_WIND || id == P_NO_SPAWNS;
    }

    private static int maxLevel(int id) {
        return isSlider(id) ? SLIDER_LEVELS : POWER_LEVELS[id].length;
    }

    private static final int G_PLAYER = 0, G_WORLD = 1, G_EVENTS = 2;
    private static final String[] POWER_GROUP_NAME = {"Player", "World", "Events"};
    private static final int[][] POWER_GROUPS = {
        {4, 21, 0, 1, 2, 6, 9, 5, 11, 7, 8, 10, 16, 17},
        {18, 14, 19, 20, 23},
        {24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35},
    };

    private static String powerRes(int id) {
        return id == P_NO_SPAWNS ? "ic_poder_spawn" : null;
    }

    private static boolean isWorldState(int id) {
        return id == P_HARDMODE || id == P_DIFFICULTY || id == P_STOP_INFECTION;
    }

    private static int worldSlot(int id) {
        return id == P_HARDMODE ? 0 : id == P_DIFFICULTY ? 1 : 2;
    }

    private static final String[] GAME_MODE = {"Classic", "Expert", "Master", "Journey"};
    private static final String[] GAME_MODE_ICON = {
        "ic_dif_normal", "ic_dif_expert", "ic_dif_master", "ic_dif_creative",
    };
    private static int[] sWorld = {-1, -1, -1};

    private static void readWorldState() {
        int[] w = nWorldState();
        if (w != null && w.length >= 2) sWorld = new int[] {w[0], w[1], w.length > 5 ? w[5] : -1};
    }

    private static boolean isAction(int id) {
        return POWER_LEVELS[id].length == 0;
    }

    private static void toggleWorldState(Activity act, int id) {
        if (id == P_HARDMODE || id == P_STOP_INFECTION) {
            int slot = worldSlot(id);
            int on = sWorld[slot];
            if (on < 0) { toast(act, tr("EnterWorldFirst")); return; }
            nSetPower(id, on == 1 ? 2 : 1);
            sWorld[slot] = on == 1 ? 0 : 1;
        } else {
            int mode = sWorld[1];
            if (mode < 0) { toast(act, tr("EnterWorldFirst")); return; }
            int next = (mode + 1) % GAME_MODE.length;
            nSetPower(id, next + 1);
            sWorld[1] = next;
        }
    }

    static void toast(Activity act, String msg) {
        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
    }

    private static final long ACTION_FLASH_MS = 1500;
    private static final int[] sPowerLevels = new int[POWER_NAME.length];

    private static final String POWER_PREFS = "bunny_powers";

    private static boolean isSaved(int id) {
        return !isAction(id) && !isWorldState(id);
    }

    private static String prefKey(int id) {
        return (isSlider(id) ? "s" : "p") + id;
    }

    private static void restorePowers(Activity act) {
        android.content.SharedPreferences p = act.getSharedPreferences(POWER_PREFS, Activity.MODE_PRIVATE);
        int n = 0;
        for (int id = 0; id < sPowerLevels.length; id++) {
            if (!isSaved(id)) continue;
            int lv = p.getInt(prefKey(id), 0);
            if (lv < 0 || lv > maxLevel(id)) lv = 0;
            sPowerLevels[id] = lv;
            if (lv > 0) { nSetPower(id, lv); n++; }
        }
        if (n > 0) Log.i("BunnyLoader", "menu: " + n + " poder(es) salvo(s) religado(s)");
    }

    private static void savePowers(Activity act) {
        android.content.SharedPreferences.Editor e =
            act.getSharedPreferences(POWER_PREFS, Activity.MODE_PRIVATE).edit();
        for (int id = 0; id < sPowerLevels.length; id++) {
            if (isSaved(id)) e.putInt(prefKey(id), sPowerLevels[id]);
        }
        e.apply();
    }

    private static final float UNITS_TALL = 560f;
    private static final float MIN_DP = 0.95f;
    private static final float UNITS_WIDE = 760f;
    private static final float TEXT_SCALE = 1.46f;

    private static float sUnit;

    static float unit(Activity a) {
        if (sUnit == 0) {
            DisplayMetrics m = a.getResources().getDisplayMetrics();
            float shortSide = Math.min(m.widthPixels, m.heightPixels);
            float longSide = Math.max(m.widthPixels, m.heightPixels);
            float u = Math.max(shortSide / UNITS_TALL, MIN_DP * m.density);
            sUnit = Math.min(u, longSide / UNITS_WIDE);
        }
        return sUnit;
    }

    static int px(Activity a, float u) {
        return Math.round(u * unit(a));
    }

    private static float widthUnits(Activity a) {
        DisplayMetrics m = a.getResources().getDisplayMetrics();
        return Math.max(m.widthPixels, m.heightPixels) / unit(a);
    }

    private static float contentUnits(Activity a) {
        return widthUnits(a) - SIDE - RAIL - 60;
    }


    static void applyTextSize(Activity a, TextView t, float size) {
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * TEXT_SCALE * unit(a));
    }

    private static final int[] CORNER_LARGE = {4, 2, 1, 1}, CORNER_SMALL = {2, 1};

    static final class PixelPanel extends Drawable {
        private final int fill, light, dark, outline;
        private final int[] steps, innerSteps;
        private final float b;
        private final Paint paint = new Paint();
        private final Path outer = new Path(), inner = new Path();

        PixelPanel(float artPixel, int fill, int outline, boolean raised, boolean large) {
            this.b = artPixel;
            this.fill = fill;
            this.outline = outline;
            int lit = mix(fill, 0xFFFFFFFF, 0.14f), shade = mix(fill, 0xFF0D0F1A, 0.45f);
            this.light = raised ? lit : shade;
            this.dark = raised ? shade : lit;
            this.steps = large ? CORNER_LARGE : CORNER_SMALL;
            this.innerSteps = erode(steps);
        }

        @Override protected void onBoundsChange(Rect r) {
            stepped(outer, r.left, r.top, r.right, r.bottom, steps);
            stepped(inner, r.left + b, r.top + b, r.right - b, r.bottom - b, innerSteps);
        }

        private void stepped(Path p, float l, float t, float r, float bo, int[] s) {
            p.reset();
            int n = s.length;
            if (n == 0 || r - l < b * s[0] * 2 + b || bo - t < b * n * 2 + b) {
                p.addRect(l, t, r, bo, Path.Direction.CW);
                return;
            }
            float[] xs = new float[n * 2 + 1], ys = new float[n * 2 + 1];
            xs[0] = 0; ys[0] = n * b;
            int k = 1;
            for (int i = n - 1; i >= 0; i--) {
                xs[k] = s[i] * b; ys[k++] = (i + 1) * b;
                xs[k] = s[i] * b; ys[k++] = i * b;
            }
            p.moveTo(l + xs[0], t + ys[0]);
            for (int i = 0; i < k; i++) p.lineTo(l + xs[i], t + ys[i]);
            for (int i = k - 1; i >= 0; i--) p.lineTo(r - xs[i], t + ys[i]);
            for (int i = 0; i < k; i++) p.lineTo(r - xs[i], bo - ys[i]);
            for (int i = k - 1; i >= 0; i--) p.lineTo(l + xs[i], bo - ys[i]);
            p.close();
        }

        @Override public void draw(Canvas c) {
            Rect r = getBounds();
            paint.setColor(outline);
            c.drawPath(outer, paint);
            int saved = c.save();
            c.clipPath(inner);
            paint.setColor(fill);
            c.drawRect(r, paint);
            paint.setColor(light);
            c.drawRect(r.left + b, r.top + b, r.right - b, r.top + 2 * b, paint);
            c.drawRect(r.left + b, r.top + b, r.left + 2 * b, r.bottom - b, paint);
            paint.setColor(dark);
            c.drawRect(r.left + b, r.bottom - 2 * b, r.right - b, r.bottom - b, paint);
            c.drawRect(r.right - 2 * b, r.top + b, r.right - b, r.bottom - b, paint);
            c.restoreToCount(saved);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static int[] erode(int[] s) {
        int n = s.length;
        int[] ind = new int[n + 2];
        System.arraycopy(s, 0, ind, 0, n);
        int[] out = new int[n];
        int len = 0;
        for (int y = 1; y <= n; y++) {
            int v = Math.max(ind[y] + 1, Math.max(ind[y - 1], ind[y + 1])) - 1;
            out[y - 1] = v;
            if (v > 0) len = y;
        }
        return Arrays.copyOf(out, len);
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
        int g = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
        int bl = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static Drawable pixel(Activity a, int fill, boolean raised, boolean large, int outline) {
        return new PixelPanel(Math.max(1, px(a, 2)), fill, outline, raised, large);
    }

    static Drawable pixel(Activity a, int fill, boolean raised, boolean large) {
        return pixel(a, fill, raised, large, OUTLINE);
    }

    static Drawable well(Activity a, boolean large) {
        return pixel(a, WELL, false, large);
    }

    static Drawable gold(Activity a, boolean large) {
        return pixel(a, GOLD, true, large, GOLD_OUTLINE);
    }

    static Drawable selected(Activity a, boolean large) {
        return pixel(a, SELECTED, false, large, SELECTED_OUTLINE);
    }

    static Drawable panelBig(Activity a, int fill, int stroke) {
        return pixel(a, fill, fill != PANEL_DARK, true, stroke);
    }

    static Drawable panel(Activity a, int fill, int stroke) {
        return pixel(a, fill, fill != PANEL_DARK, false, stroke);
    }

    static View seam(Activity a, boolean vertical) {
        View v = new View(a);
        v.setBackgroundColor(OUTLINE);
        int t = Math.max(1, px(a, 2));
        v.setLayoutParams(vertical
            ? new LinearLayout.LayoutParams(t, LinearLayout.LayoutParams.MATCH_PARENT)
            : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, t));
        return v;
    }

    private static final class OutlinedText extends TextView {
        private final float strokeWidth;

        OutlinedText(Activity a) {
            super(a);
            strokeWidth = px(a, 2);
            int inset = (int) Math.ceil(strokeWidth / 2f) + 1;
            setPadding(inset, inset, inset, inset);
            setIncludeFontPadding(true);
        }

        @Override public void setText(CharSequence text, BufferType type) {
            SpannableStringBuilder styled = null;
            if (text != null) {
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if ((ch >= '\u2190' && ch <= '\u21FF') || ch == '\u2212' || (ch >= '\u0400' && ch <= '\u052F')
                            || (ch >= '\u0E00' && ch <= '\u0E7F')
                            || (ch >= '\u3000' && ch <= '\u9FFF') || (ch >= '\uFF00' && ch <= '\uFFEF')) {
                        if (styled == null) styled = new SpannableStringBuilder(text);
                        styled.setSpan(new TypefaceSpan("sans-serif"), i, i + 1,
                                       Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
            }
            super.setText(styled != null ? styled : text, type);
        }

        @Override protected void onDraw(Canvas c) {
            final Layout layout = getLayout();
            if (layout == null || getLineCount() != 1) { super.onDraw(c); return; }
            final TextPaint pt = getPaint();
            final int color = getCurrentTextColor();
            int saved = c.save();
            c.translate(getCompoundPaddingLeft(), getBaseline() - layout.getLineBaseline(0));
            try {
                pt.setStyle(Paint.Style.STROKE);
                pt.setStrokeWidth(strokeWidth);
                pt.setStrokeJoin(Paint.Join.ROUND);
                pt.setColor(0xFF000000);
                layout.draw(c);
                pt.setStyle(Paint.Style.FILL);
                pt.setColor(color);
                layout.draw(c);
            } finally {
                pt.setStyle(Paint.Style.FILL);
                pt.setColor(color);
                c.restoreToCount(saved);
            }
        }
    }

    static TextView text(Activity a, String s, float size, int color) {
        TextView t = new OutlinedText(a);
        t.setText(s);
        applyTextSize(a, t, size);
        t.setTextColor(color);
        t.setTypeface(font(a));
        return t;
    }

    private static Typeface sFont;

    static Typeface font(Activity a) {
        if ("vi".equals(MenuLocalization.language())) return Typeface.DEFAULT;
        if (sFont == null) {
            try {
                sFont = Typeface.createFromAsset(a.getAssets(), "fonte/bunny.ttf");
            } catch (Throwable t) {
                sFont = Typeface.DEFAULT;
            }
        }
        return sFont;
    }

    private static final HashMap<String, Bitmap> sRes = new HashMap<String, Bitmap>();

    static Bitmap sprite(Activity a, String name) {
        if (sRes.containsKey(name)) return sRes.get(name);
        Bitmap b = null;
        try {
            Resources r = a.getResources();
            int id = r.getIdentifier(name, "drawable", a.getPackageName());
            if (id != 0) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inScaled = false;
                b = BitmapFactory.decodeResource(r, id, o);
            }
        } catch (Throwable t) {
            b = null;
        }
        sRes.put(name, b);
        return b;
    }

    private static final int CACHE_SPRITES = 192;
    private static final Map<String, Bitmap> sCache =
        new LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
                return size() > CACHE_SPRITES;
            }
        };

    private static String spriteKey(int kind, int id) {
        return SPR_DIR[kind] + id;
    }

    private static int framesOf(int id) {
        Catalog c = sCatalog;
        if (c == null || c.npcFrames == null || id < 0 || id >= c.npcFrames.length) return 1;
        return c.npcFrames[id] < 1 ? 1 : c.npcFrames[id];
    }

    private static Bitmap decode(Activity a, String key) {
        final boolean npc = key.startsWith("npc/");
        final int kind = npc ? SPR_NPC : key.startsWith("buff/") ? SPR_BUFF : SPR_ITEM;
        Bitmap bmp = null;
        try {
            int id = Integer.parseInt(key.substring(SPR_DIR[kind].length()));
            String file = modTexture(kind, id);
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            String vanilla = file != null ? vanillaSpriteKey(file) : null;
            if (vanilla != null) {
                bmp = openSprite(a, vanilla, o);
            } else if (file != null) {
                bmp = BitmapFactory.decodeFile(file, o);
            } else {
                bmp = openSprite(a, key, o);
            }
            if (bmp != null && kind == SPR_ITEM) sItemOfBitmap.put(bmp, id);
            if (bmp != null && npc) {
                int q = framesOf(Integer.parseInt(key.substring(4)));
                int frameH = bmp.getHeight() / q;
                if (q > 1 && frameH > 0) {
                    Bitmap frame = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), frameH);
                    if (frame != bmp) bmp.recycle();
                    bmp = frame;
                }
            }
        } catch (Throwable t) {
            bmp = null;
        }
        return bmp;
    }

    private static Bitmap spriteJa(Activity a, int kind, int id) {
        String k = spriteKey(kind, id);
        if (sCache.containsKey(k)) return sCache.get(k);
        Bitmap b = decode(a, k);
        sCache.put(k, b);
        return b;
    }

    private static final LinkedBlockingDeque<String> sQueue = new LinkedBlockingDeque<String>();
    private static final Set<String> sQueued =
        Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final HashMap<String, ArrayList<ImageView>> sWaiting =
        new HashMap<String, ArrayList<ImageView>>();
    private static Thread sDecoder;

    private static void requestSprite(Activity a, ImageView v, int kind, int id) {
        final String k = spriteKey(kind, id);
        v.setTag(k);
        if (sCache.containsKey(k)) { setBitmap(a, v, sCache.get(k)); return; }
        setBitmap(a, v, null);
        ArrayList<ImageView> vs = sWaiting.get(k);
        if (vs == null) { vs = new ArrayList<ImageView>(2); sWaiting.put(k, vs); }
        if (!vs.contains(v)) vs.add(v);
        dropOrphans();
        if (sQueued.add(k)) sQueue.offerLast(k);
        startDecoder(a);
    }

    private static boolean isWanted(String k) {
        ArrayList<ImageView> vs = sWaiting.get(k);
        if (vs == null) return false;
        for (ImageView v : vs) if (k.equals(v.getTag())) return true;
        return false;
    }

    private static void dropOrphans() {
        Iterator<String> it = sQueue.iterator();
        while (it.hasNext()) {
            String k = it.next();
            if (isWanted(k)) continue;
            it.remove();
            sQueued.remove(k);
            sWaiting.remove(k);
        }
    }

    private static void startDecoder(final Activity act) {
        if (sDecoder != null) return;
        sDecoder = new Thread(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                while (true) {
                    final String k;
                    try { k = sQueue.takeLast(); } catch (InterruptedException e) { return; }
                    final Bitmap b = decode(act, k);
                    act.runOnUiThread(new Runnable() {
                        @Override public void run() { deliver(act, k, b); }
                    });
                }
            }
        }, "bunny-sprites");
        sDecoder.setDaemon(true);
        sDecoder.start();
    }

    private static void deliver(Activity a, String k, Bitmap b) {
        sQueued.remove(k);
        sCache.put(k, b);
        ArrayList<ImageView> vs = sWaiting.remove(k);
        if (vs == null) return;
        for (ImageView v : vs) if (k.equals(v.getTag())) setBitmap(a, v, b);
    }

    static ImageView icon(Activity a, Bitmap bmp, float u) {
        ImageView v = new ImageView(a);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        setBitmap(a, v, bmp);
        v.setLayoutParams(new LinearLayout.LayoutParams(px(a, u), px(a, u)));
        return v;
    }

    static void setBitmap(Activity a, ImageView v, Bitmap bmp) {
        if (bmp == null) { v.setImageDrawable(null); return; }
        Integer item = sItemOfBitmap.get(bmp);
        int[] anim = item != null ? itemAnimations() : null;
        int frames = anim != null && item * 2 + 1 < anim.length ? anim[item * 2] : 0;
        if (frames > 1 && bmp.getHeight() >= frames) {
            v.setImageDrawable(new StripDrawable(bmp, frames, anim[item * 2 + 1]));
            return;
        }
        BitmapDrawable d = new BitmapDrawable(a.getResources(), bmp);
        d.getPaint().setFilterBitmap(false);
        v.setImageDrawable(d);
    }

    private static ImageView sectionIcon(Activity a, Section s, float u) {
        if (s.iconFile != null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            Bitmap b = BitmapFactory.decodeFile(s.iconFile, o);
            if (b != null) return icon(a, b, u);
        }
        return icon(a, s.icon != null ? sprite(a, s.icon)
                                       : spriteJa(a, s.iconKind, s.iconItem), u);
    }

    static final class StripDrawable extends Drawable implements Runnable {
        private final Bitmap strip;
        private final int frames, frameMs;
        private final boolean pingPong;
        private final Paint paint = new Paint();
        private final Rect src = new Rect();
        private int frame;
        private boolean running;

        StripDrawable(Bitmap strip, int frames, int step) {
            this.strip = strip;
            this.frames = frames;
            this.frameMs = Math.abs(step) * 1000 / 60;
            this.pingPong = step < 0;
            paint.setFilterBitmap(false);
        }

        @Override public int getIntrinsicWidth() { return strip.getWidth(); }
        @Override public int getIntrinsicHeight() { return strip.getHeight() / frames; }

        @Override public void draw(Canvas c) {
            int h = strip.getHeight() / frames;
            int shown = frame < frames ? frame : 2 * frames - 2 - frame;
            src.set(0, shown * h, strip.getWidth(), shown * h + h);
            c.drawBitmap(strip, src, getBounds(), paint);
            if (frameMs > 0 && !running && isVisible()) {
                running = true;
                scheduleSelf(this, SystemClock.uptimeMillis() + frameMs);
            }
        }

        @Override public void run() {
            frame = (frame + 1) % (pingPong ? 2 * frames - 2 : frames);
            invalidateSelf();
            if (running) scheduleSelf(this, SystemClock.uptimeMillis() + frameMs);
        }

        @Override public boolean setVisible(boolean visible, boolean restart) {
            boolean changed = super.setVisible(visible, restart);
            if (!visible) {
                running = false;
                unscheduleSelf(this);
            } else {
                invalidateSelf();
            }
            return changed;
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class LoadingStrip extends View {
        private static final int VIEW_SIZE = 52, FRAME_MS = 125;
        private final Bitmap strip;
        private final Paint paint = new Paint();
        private final Rect src = new Rect(), dst = new Rect();
        private int frame;

        LoadingStrip(Activity a) {
            super(a);
            strip = sprite(a, "spr_loading");
            paint.setFilterBitmap(false);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            Activity a = (Activity) getContext();
            setMeasuredDimension(px(a, VIEW_SIZE), px(a, VIEW_SIZE));
        }

        @Override protected void onDraw(Canvas c) {
            if (strip == null) return;
            int size = strip.getWidth();
            int y = frame * size;
            src.set(0, y, size, y + size);
            dst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(strip, src, dst, paint);
            frame = (frame + 1) % (strip.getHeight() / size);
            postInvalidateDelayed(FRAME_MS);
        }
    }

    private static View loadingView(Activity act, String message) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.addView(new LoadingStrip(act));
        TextView t = text(act, message, 11, INK_DIM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, px(act, 8), 0, 0);
        box.addView(t);
        return box;
    }

    static boolean sMenuOn = true, sEditorOn = true, sRestartOn = true;

    private static void readDevSettings(Activity act) {
        try {
            SharedPreferences p = act.getSharedPreferences("settings", Activity.MODE_PRIVATE);
            sMenuOn = p.getBoolean("devModMenu", true);
            sEditorOn = p.getBoolean("devEditor", true);
            sRestartOn = p.getBoolean("devRestart", true);
        } catch (Throwable t) { }
    }

    public static void install(final Activity act) {
        sActivity = act;
        MenuLocalization.initialize(act);
        readDevSettings(act);
        if (sMenuOn) {
            try { restorePowers(act); } catch (Throwable t) { }
        }
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try { buildToggle(act); } catch (Throwable t) { }
            }
        });
    }

    private static final float BUTTON_SIZE = 40;
    private static final String PREFS = "bunny_menu";
    private static final int WORLD_POLL_MS = 400;

    private static void buildToggle(final Activity act) {
        if (!sMenuOn) return;
        ImageView b = icon(act, sprite(act, "ic_bunny_menu"), BUTTON_SIZE);
        b.setPadding(px(act, 4), px(act, 4), px(act, 4), px(act, 4));
        b.setBackground(panel(act, PANEL, OUTLINE));
        b.setContentDescription(tr("ModMenu"));
        b.setOnTouchListener(new DragHandler(act));
        b.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            px(act, BUTTON_SIZE), px(act, BUTTON_SIZE));
        lp.gravity = Gravity.TOP | Gravity.START;
        restorePosition(act, lp);
        act.addContentView(b, lp);
        watchWorld(act, b);
    }

    private static int clamp(float v, int min, int max) {
        if (max < min) max = min;
        return Math.round(v < min ? min : v > max ? max : v);
    }

    private static void restorePosition(Activity act, FrameLayout.LayoutParams lp) {
        DisplayMetrics m = act.getResources().getDisplayMetrics();
        int x = (m.widthPixels - lp.width) / 2, y = px(act, 6);
        try {
            SharedPreferences p = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);
            x = p.getInt("x", x);
            y = p.getInt("y", y);
        } catch (Throwable t) { }
        lp.leftMargin = clamp(x, 0, m.widthPixels - lp.width);
        lp.topMargin = clamp(y, 0, m.heightPixels - lp.height);
    }

    private static final class DragHandler implements View.OnTouchListener {
        private final Activity act;
        private final int touchSlop;
        private float x0, y0;
        private int m0x, m0y;
        private boolean dragging;

        DragHandler(Activity a) {
            act = a;
            touchSlop = ViewConfiguration.get(a).getScaledTouchSlop();
        }

        @Override public boolean onTouch(View v, MotionEvent e) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    m0x = lp.leftMargin;
                    m0y = lp.topMargin;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                    if (!dragging && Math.abs(dx) < touchSlop && Math.abs(dy) < touchSlop) return true;
                    dragging = true;
                    View parent = (View) v.getParent();
                    lp.leftMargin = clamp(m0x + dx, 0, parent.getWidth() - v.getWidth());
                    lp.topMargin = clamp(m0y + dy, 0, parent.getHeight() - v.getHeight());
                    v.setLayoutParams(lp);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (dragging) savePosition(act, lp);
                    else toggleMenu(act);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) savePosition(act, lp);
                    return true;
                default:
                    return false;
            }
        }
    }

    private static void savePosition(Activity act, FrameLayout.LayoutParams lp) {
        try {
            act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit()
                .putInt("x", lp.leftMargin).putInt("y", lp.topMargin).apply();
        } catch (Throwable t) { }
    }

    private static void watchWorld(final Activity act, final View b) {
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            @Override public void run() {
                if (act.isFinishing() || act.isDestroyed()) return;
                boolean inWorld;
                try { inWorld = nInWorld(); } catch (Throwable t) { inWorld = true; }
                try { if (inWorld && nCheatsBlocked()) inWorld = false; } catch (Throwable t) { }
                int vis = inWorld ? View.VISIBLE : View.GONE;
                if (b.getVisibility() != vis) b.setVisibility(vis);
                if (!inWorld && sOverlay != null && sOverlay.getVisibility() == View.VISIBLE) {
                    sOverlay.setVisibility(View.GONE);
                }
                h.postDelayed(this, WORLD_POLL_MS);
            }
        });
    }

    private static LinearLayout sMenuBody;
    private static DevTools.KeyboardWatcher sMenuKeyboard;
    private static int sMenuSoftInput = -1;

    static void menuKeyboard(final Activity act, boolean on) {
        if (on) {
            if (sMenuKeyboard != null) return;
            sMenuSoftInput = act.getWindow().getAttributes().softInputMode;
            act.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                | (sMenuSoftInput & android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE));
            sMenuKeyboard = new DevTools.KeyboardWatcher(act, new DevTools.KeyboardListener() {
                @Override public void onKeyboard(int height) { fitMenuAbove(act, height); }
            });
        } else {
            if (sMenuKeyboard == null) return;
            sMenuKeyboard.close();
            sMenuKeyboard = null;
            fitMenuAbove(act, 0);
            if (sMenuSoftInput >= 0) act.getWindow().setSoftInputMode(sMenuSoftInput);
        }
    }

    private static void fitMenuAbove(Activity act, int keyboard) {
        if (sMenuBody == null) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) sMenuBody.getLayoutParams();
        lp.topMargin = px(act, keyboard > 0 ? 6 : 14);
        lp.bottomMargin = keyboard > 0 ? keyboard + px(act, 6) : px(act, 14);
        sMenuBody.setLayoutParams(lp);
    }

    private static void toggleMenu(Activity act) {
        if (sOverlay != null && sOverlay.getVisibility() != View.VISIBLE
                && !sCatalogLoading && isStale()) {
            closeSlider();
            ViewGroup parent = (ViewGroup) sOverlay.getParent();
            if (parent != null) parent.removeView(sOverlay);
            sOverlay = null;
            sCatalog = null;
        }
        if (sOverlay != null) {
            closeSlider();
            sOverlay.setVisibility(
                sOverlay.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            if (sOverlay.getVisibility() == View.VISIBLE && sRailPaint != null) sRailPaint.run();
            return;
        }
        sOverlay = buildMenu(act);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        act.addContentView(sOverlay, lp);
    }

    private static final float SIDE = 58;

    private static View buildMenu(final Activity act) {
        loadModItems();
        final Section[] all = sections();
        withCatalog(act, null);

        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(SCRIM);
        noAutofill(root);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { }
        });

        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setBackground(panelBig(act, PANEL, OUTLINE));
        int edge = px(act, 4);
        body.setPadding(edge, edge, edge, edge);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        blp.setMargins(px(act, 14), px(act, 14), px(act, 14), px(act, 14));
        body.setLayoutParams(blp);
        root.addView(body);
        sMenuBody = body;

        final LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(px(act, 8), px(act, 6), px(act, 8), px(act, 6));

        LinearLayout aside = new LinearLayout(act);
        aside.setOrientation(LinearLayout.VERTICAL);
        aside.setGravity(Gravity.CENTER_HORIZONTAL);
        aside.setPadding(0, px(act, 6), 0, px(act, 4));
        ImageView logo = icon(act, sprite(act, "ic_bunny_menu"), 28);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(px(act, 28), px(act, 28));
        llp.bottomMargin = px(act, 4);
        aside.addView(logo, llp);

        final ScrollView asideScroll = new ScrollView(act);
        asideScroll.setVerticalScrollBarEnabled(false);
        final LinearLayout asideList = new LinearLayout(act);
        asideList.setOrientation(LinearLayout.VERTICAL);
        asideList.setGravity(Gravity.CENTER_HORIZONTAL);
        asideScroll.addView(asideList);
        aside.addView(asideScroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f));

        final View[] buttons = new View[all.length];
        for (int i = 0; i < all.length; i++) {
            final int index = i;
            FrameLayout b = new FrameLayout(act);
            b.setContentDescription(all[i].title);
            ImageView ic = sectionIcon(act, all[i], 26);
            b.addView(ic, new FrameLayout.LayoutParams(px(act, 26), px(act, 26), Gravity.CENTER));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    select(act, content, all, buttons, index);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(act, 44), px(act, 44));
            lp.topMargin = px(act, 4);
            asideList.addView(b, lp);
            buttons[i] = b;
        }
        aside.addView(DevTools.menuButtons(act));

        body.addView(aside, new LinearLayout.LayoutParams(px(act, SIDE), LinearLayout.LayoutParams.MATCH_PARENT));
        body.addView(seam(act, true));
        body.addView(content, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        body.addView(seam(act, true));
        body.addView(rail(act), new LinearLayout.LayoutParams(px(act, RAIL), LinearLayout.LayoutParams.MATCH_PARENT));

        select(act, content, all, buttons, 0);
        return root;
    }

    private static final float RAIL = 48;

    private static final String[] TIME_ICON = {
        "ic_hora_amanhecer", "ic_hora_meiodia", "ic_hora_anoitecer", "ic_hora_meianoite",
    };
    private static final String[] TIME_NAME = {"Dawn", "Noon", "Dusk", "Midnight"};
    private static int sTimeIndex = -1;
    private static Runnable sRailPaint;
    private static TextView sActiveLabel;

    static Drawable actionBackground(Activity a, boolean on) {
        return pixel(a, on ? GRASS : BUTTON, true, false);
    }

    private static ImageView railButton(Activity act, LinearLayout col, Bitmap bmp, String name) {
        ImageView b = icon(act, bmp, 44);
        b.setContentDescription(name);
        b.setPadding(px(act, 7), px(act, 7), px(act, 7), px(act, 7));
        b.setBackground(actionBackground(act, false));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(act, 44), px(act, 44));
        lp.topMargin = px(act, 6);
        col.addView(b, lp);
        return b;
    }

    private static Bitmap powerIcon(Activity act, int id) {
        String res = powerRes(id);
        return res != null ? sprite(act, res) : spriteJa(act, SPR_ITEM, POWER_ICON[id]);
    }

    private static View rail(final Activity act) {
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, px(act, 4), 0, 0);

        ImageView close = icon(act, sprite(act, "ic_fechar"), 40);
        close.setContentDescription(tr("Close"));
        close.setPadding(px(act, 4), px(act, 4), px(act, 4), px(act, 4));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeSlider();
                if (sOverlay != null) sOverlay.setVisibility(View.GONE);
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(px(act, 40), px(act, 40));
        clp.bottomMargin = px(act, 4);
        col.addView(close, clp);

        final ImageView time = railButton(act, col,
            sprite(act, TIME_ICON[sTimeIndex < 0 ? 0 : sTimeIndex]), tr("TimeOfDay"));
        time.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!nInWorld()) { toast(act, tr("EnterWorldFirst")); return; }
                showSlider(act, time, timeSlider(act, time));
            }
        });

        final int[] ids = {P_RAIN, P_WIND, P_NO_SPAWNS, P_TIME_STOP};
        final ImageView[] views = new ImageView[ids.length];
        for (int k = 0; k < ids.length; k++) {
            final int id = ids[k];
            final ImageView b = railButton(act, col, powerIcon(act, id), tr(POWER_NAME[id]));
            views[k] = b;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (isSlider(id)) {
                        if (!nInWorld()) { toast(act, tr("EnterWorldFirst")); return; }
                        showSlider(act, b, powerSlider(act, id));
                        return;
                    }
                    setRailPower(id, sPowerLevels[id] > 0 ? 0 : 1);
                    savePowers(act);
                }
            });
        }
        sRailPaint = new Runnable() {
            @Override public void run() {
                int[] world = nWorldState();
                if (world != null && world.length > 2 && world[2] >= 0) {
                    int index = timeIndexOf(world[2]);
                    if (index != sTimeIndex) {
                        sTimeIndex = index;
                        setBitmap(act, time, sprite(act, TIME_ICON[index]));
                    }
                }
                for (int k = 0; k < views.length; k++) {
                    views[k].setBackground(actionBackground(act, sPowerLevels[ids[k]] > 0));
                }
            }
        };
        sRailPaint.run();
        return col;
    }

    private static void setRailPower(int id, int level) {
        sPowerLevels[id] = level;
        nSetPower(id, level);
        if (sRailPaint != null) sRailPaint.run();
        if (sActiveLabel != null) updateActiveCount(sActiveLabel);
    }

    private static final int CLOCK_REQUEST = 100;
    private static final long SLIDER_SEND_MS = 120;
    private static long sSliderSent;
    private static View sSliderLayer;

    private static boolean sendNow(boolean done) {
        long now = SystemClock.uptimeMillis();
        if (!done && now - sSliderSent < SLIDER_SEND_MS) return false;
        sSliderSent = now;
        return true;
    }

    private abstract static class SliderSpec {
        String title;
        Bitmap icon;
        int max = 100;
        int initial;
        int[] colors;
        float[] stops;
        int[] ticks = {};
        String[] captions = {};

        abstract String label(int v);
        abstract void apply(int v, boolean done);
        Bitmap handleIcon(int v) { return null; }
        void addButtons(Activity act, LinearLayout row, GradientRange bar) { }
    }

    private static final class GradientRange extends View {
        interface Listener { void changed(int value, boolean done); }

        private final SliderSpec spec;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect src = new Rect();
        private final Rect dst = new Rect();
        private final float border, groove, handleW, handleH;
        private LinearGradient shader;
        private float shaderX0 = -1, shaderX1 = -1;
        private int value;
        Listener listener;

        GradientRange(Activity a, SliderSpec spec) {
            super(a);
            this.spec = spec;
            this.value = Math.max(0, Math.min(spec.max, spec.initial));
            this.border = px(a, 2);
            this.groove = px(a, 14);
            boolean icon = spec.handleIcon(value) != null;
            this.handleW = px(a, icon ? 26 : 14);
            this.handleH = px(a, icon ? 30 : 26);
            paint.setFilterBitmap(false);
        }

        int value() { return value; }

        void set(int v) {
            value = Math.max(0, Math.min(spec.max, v));
            invalidate();
            if (listener != null) listener.changed(value, true);
        }

        private float left() { return handleW / 2f; }
        private float right() { return getWidth() - handleW / 2f; }
        private float xOf(int v) { return left() + (right() - left()) * v / (float) spec.max; }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            Activity a = (Activity) getContext();
            setMeasuredDimension(resolveSize(px(a, 330), wSpec),
                                 resolveSize((int) (handleH + px(a, 4)), hSpec));
        }

        @Override protected void onDraw(Canvas c) {
            final float mid = getHeight() / 2f;
            final float x0 = left(), x1 = right();
            final float top = mid - groove / 2f, base = mid + groove / 2f;

            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(OUTLINE);
            c.drawRect(x0 - border, top - border, x1 + border, base + border, paint);
            if (shader == null || shaderX0 != x0 || shaderX1 != x1) {
                shader = new LinearGradient(x0, 0, x1, 0, spec.colors, spec.stops, Shader.TileMode.CLAMP);
                shaderX0 = x0;
                shaderX1 = x1;
            }
            paint.setShader(shader);
            c.drawRect(x0, top, x1, base, paint);
            paint.setShader(null);
            paint.setColor(0x30FFFFFF);
            c.drawRect(x0, top, x1, mid, paint);
            paint.setColor(0x30131625);
            c.drawRect(x0, base - border, x1, base, paint);

            paint.setColor(0x80131625);
            for (int t : spec.ticks) {
                float x = xOf(t);
                c.drawRect(x - border / 2f, top, x + border / 2f, base, paint);
            }

            final float cx = xOf(value);
            final float ax = cx - handleW / 2f, ay = mid - handleH / 2f;
            paint.setColor(OUTLINE);
            c.drawRect(ax, ay, ax + handleW, ay + handleH, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawRect(ax + border, ay + border, ax + handleW - border, ay + handleH - border, paint);
            paint.setColor(0xFFB9C0D4);
            c.drawRect(ax + border, mid + handleH / 6f, ax + handleW - border, ay + handleH - border, paint);

            Bitmap bmp = spec.handleIcon(value);
            if (bmp != null) {
                float side = handleW - border * 4;
                src.set(0, 0, bmp.getWidth(), bmp.getHeight());
                dst.set((int) (cx - side / 2f), (int) (mid - side / 2f),
                        (int) (cx + side / 2f), (int) (mid + side / 2f));
                c.drawBitmap(bmp, src, dst, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    float t = (e.getX() - left()) / Math.max(1f, right() - left());
                    if (t < 0) t = 0; else if (t > 1) t = 1;
                    int next = e.getActionMasked() == MotionEvent.ACTION_CANCEL
                        ? value : Math.round(t * spec.max);
                    boolean done = e.getActionMasked() == MotionEvent.ACTION_UP ||
                                   e.getActionMasked() == MotionEvent.ACTION_CANCEL;
                    if (next != value || done || e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                        value = next;
                        invalidate();
                        if (listener != null) listener.changed(value, done);
                    }
                    getParent().requestDisallowInterceptTouchEvent(!done);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
                    return true;
                }
                default:
                    return super.onTouchEvent(e);
            }
        }
    }

    private static void closeSlider() {
        if (sSliderLayer == null) return;
        if (sSliderLayer.getParent() instanceof ViewGroup) {
            ((ViewGroup) sSliderLayer.getParent()).removeView(sSliderLayer);
        }
        sSliderLayer = null;
    }

    private static void showSlider(final Activity act, View anchor, final SliderSpec spec) {
        if (!(sOverlay instanceof FrameLayout)) return;
        final FrameLayout root = (FrameLayout) sOverlay;
        closeSlider();
        sSliderSent = 0;

        FrameLayout layer = new FrameLayout(act);
        layer.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSlider(); }
        });

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(panelBig(act, PANEL, OUTLINE));
        box.setPadding(px(act, 12), px(act, 10), px(act, 12), px(act, 10));
        box.setClickable(true);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(icon(act, spec.icon, 26));
        TextView title = text(act, spec.title, 15, INK);
        title.setPadding(px(act, 8), 0, 0, 0);
        head.addView(title, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(head, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        final TextView value = text(act, "", 13, INK);
        value.setPadding(0, px(act, 6), 0, 0);
        box.addView(value);

        final GradientRange bar = new GradientRange(act, spec);
        value.setText(spec.label(bar.value()));
        bar.setContentDescription(spec.title + ": " + spec.label(bar.value()));
        bar.listener = new GradientRange.Listener() {
            @Override public void changed(int v, boolean done) {
                value.setText(spec.label(v));
                bar.setContentDescription(spec.title + ": " + spec.label(v));
                spec.apply(v, done);
            }
        };
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = px(act, 8);
        box.addView(bar, blp);

        if (spec.captions.length > 0) {
            LinearLayout captions = new LinearLayout(act);
            captions.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < spec.captions.length; i++) {
                TextView caption = text(act, spec.captions[i], 10, INK_DIM);
                caption.setGravity(i == 0 ? Gravity.LEFT : i == spec.captions.length - 1
                    ? Gravity.RIGHT : Gravity.CENTER);
                captions.addView(caption, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            }
            box.addView(captions);
        }

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        spec.addButtons(act, row, bar);
        if (row.getChildCount() > 0) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = px(act, 8);
            box.addView(row, rlp);
        }

        int margin = px(act, 8);
        int width = Math.min(px(act, 380), Math.max(1, root.getWidth() - 2 * margin));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width,
            FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT);
        box.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Math.max(1, root.getHeight() - 2 * margin),
                                                    View.MeasureSpec.AT_MOST));
        int[] at = new int[2], base = new int[2];
        anchor.getLocationInWindow(at);
        root.getLocationInWindow(base);
        int left = at[0] - base[0] - box.getMeasuredWidth() - margin;
        int top = at[1] - base[1] + anchor.getHeight() / 2 - box.getMeasuredHeight() / 2;
        lp.leftMargin = Math.max(margin, Math.min(left, root.getWidth() - width - margin));
        lp.topMargin = Math.max(margin, Math.min(top, root.getHeight() - box.getMeasuredHeight() - margin));
        layer.addView(box, lp);

        root.addView(layer, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        sSliderLayer = layer;
    }

    private static TextView sliderButton(Activity act, String label, boolean on) {
        TextView b = text(act, label, 12, INK);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(act, 10), px(act, 5), px(act, 10), px(act, 5));
        b.setBackground(actionBackground(act, on));
        return b;
    }

    private static void addToRow(Activity act, LinearLayout row, View b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = px(act, 6);
        row.addView(b, lp);
    }

    private static final int[] TIME_PRESET = {270, 720, 1170, 0};

    private static int timeIndexOf(int minute) {
        if (minute >= 270 && minute < 600) return 0;
        if (minute >= 600 && minute < 1020) return 1;
        if (minute >= 1020 && minute < 1290) return 2;
        return 3;
    }

    private static String periodOf(int minute) {
        if (minute < 270) return tr("EarlyMorning");
        if (minute < 360) return tr("Dawn");
        if (minute < 690) return tr("Morning");
        if (minute < 750) return tr("Noon");
        if (minute < 1110) return tr("Afternoon");
        if (minute < 1230) return tr("Dusk");
        return tr("Night");
    }

    private static SliderSpec timeSlider(final Activity act, final ImageView button) {
        final Bitmap sun = sprite(act, "ic_hora_meiodia");
        final Bitmap moon = sprite(act, "ic_hora_meianoite");
        SliderSpec spec = new SliderSpec() {
            @Override String label(int v) {
                return String.format(Locale.ROOT, "%02d:%02d", v / 60, v % 60) + "  " + periodOf(v);
            }
            @Override void apply(int v, boolean done) {
                if (sendNow(done)) nSetTimeOfDay(CLOCK_REQUEST + v);
                int index = timeIndexOf(v);
                if (index != sTimeIndex) {
                    sTimeIndex = index;
                    setBitmap(act, button, sprite(act, TIME_ICON[index]));
                }
            }
            @Override Bitmap handleIcon(int v) {
                return v >= 270 && v < 1170 ? sun : moon;
            }
            @Override void addButtons(Activity a, LinearLayout row, final GradientRange bar) {
                for (int i = 0; i < TIME_PRESET.length; i++) {
                    final int minute = TIME_PRESET[i];
                    ImageView b = icon(a, sprite(a, TIME_ICON[i]), 30);
                    b.setContentDescription(tr(TIME_NAME[i]));
                    b.setPadding(px(a, 4), px(a, 4), px(a, 4), px(a, 4));
                    b.setBackground(actionBackground(a, false));
                    b.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { bar.set(minute); }
                    });
                    addToRow(a, row, b);
                }
            }
        };
        spec.title = tr("TimeOfDay");
        spec.icon = sun;
        spec.max = 1439;
        int[] w = nWorldState();
        spec.initial = w != null && w.length > 2 && w[2] >= 0 ? w[2] : 720;
        spec.colors = new int[] {
            0xFF0E1236, 0xFF1E2A5E, 0xFFE9875A, 0xFFF6C177, 0xFF7EC8F2, 0xFF9ADCFF,
            0xFF7EB8E6, 0xFFE06C4C, 0xFF5B3B85, 0xFF1E2350, 0xFF0E1236,
        };
        int[] at = {0, 240, 270, 360, 480, 720, 1020, 1170, 1230, 1320, 1439};
        spec.stops = new float[at.length];
        for (int i = 0; i < at.length; i++) spec.stops[i] = at[i] / 1439f;
        spec.ticks = new int[] {270, 720, 1170};
        spec.captions = new String[] {"00:00", "12:00", "23:59"};
        return spec;
    }

    private static float spawnMultiplier(int v) {
        float t = v / 100f;
        if (t <= 0f) return 0f;
        return t < 0.5f ? 0.1f + (t / 0.5f) * 0.9f : 1f + ((t - 0.5f) / 0.5f) * 9f;
    }

    private static String decimal(float x) {
        String s = String.format(Locale.ROOT, "%.1f", x);
        if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
        return s.replace('.', ',');
    }

    private static String sliderLabel(int id, int v) {
        if (id == P_RAIN) {
            if (v == 0) return tr("NoRain");
            String name = v < 25 ? tr("Drizzle") : v < 50 ? tr("Rain") : v < 75 ? tr("HeavyRain") : tr("Storm");
            return name + "  " + v + "%";
        }
        if (id == P_WIND) {
            int d = v - 50;
            int mph = Math.round(Math.abs(d) * 0.8f);
            if (Math.abs(d) <= 2) return tr("Calm");
            String name = Math.abs(d) < 25 ? tr("Breeze") : tr("Gale");
            return (d < 0 ? "←  " : "→  ") + name + "  " + mph + " mph";
        }
        if (v == 0) return tr("NoEnemies");
        return "x" + decimal(spawnMultiplier(v)) + (v == 50 ? "  " + tr("SpawnRateNormal") : "");
    }

    private static SliderSpec powerSlider(final Activity act, final int id) {
        final TextView[] auto = new TextView[1];
        SliderSpec spec = new SliderSpec() {
            @Override String label(int v) { return sliderLabel(id, v); }
            @Override void apply(int v, boolean done) {
                if (sendNow(done) || sPowerLevels[id] == 0) setRailPower(id, v + 1);
                if (auto[0] != null) auto[0].setBackground(actionBackground(act, false));
                if (done) savePowers(act);
            }
            @Override void addButtons(final Activity a, LinearLayout row, final GradientRange bar) {
                final TextView b = sliderButton(a, id == P_NO_SPAWNS ? tr("SpeedNormal") : tr("Automatic"),
                                                sPowerLevels[id] == 0);
                auto[0] = b;
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        setRailPower(id, 0);
                        savePowers(a);
                        b.setBackground(actionBackground(a, true));
                    }
                });
                addToRow(a, row, b);
                if (id != P_NO_SPAWNS) return;

                final TextView clear = sliderButton(a, tr(POWER_NAME[P_CLEAR_ENEMIES]), false);
                clear.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (!nInWorld()) { toast(a, tr("EnterWorldFirst")); return; }
                        nSetPower(P_CLEAR_ENEMIES, 1);
                        clear.setBackground(actionBackground(a, true));
                        clear.postDelayed(new Runnable() {
                            @Override public void run() { clear.setBackground(actionBackground(a, false)); }
                        }, ACTION_FLASH_MS);
                    }
                });
                addToRow(a, row, clear);
            }
        };
        spec.title = tr(POWER_NAME[id]);
        spec.icon = powerIcon(act, id);
        int[] w = nWorldState();
        boolean on = sPowerLevels[id] > 0;
        if (id == P_RAIN) {
            spec.colors = new int[] {0xFFA8DDFF, 0xFF8DB6E0, 0xFF6F84B5, 0xFF4C5583, 0xFF262A45};
            spec.stops = new float[] {0f, 0.25f, 0.5f, 0.75f, 1f};
            spec.ticks = new int[] {25, 50, 75};
            spec.captions = new String[] {tr("WeatherClear"), tr("Rain"), tr("Storm")};
            spec.initial = on ? sPowerLevels[id] - 1 : (w != null && w.length > 3 && w[3] >= 0 ? w[3] : 0);
        } else if (id == P_WIND) {
            spec.colors = new int[] {0xFF1FA59A, 0xFF8FD9CF, 0xFFEEF4FF, 0xFF8FD9CF, 0xFF1FA59A};
            spec.stops = new float[] {0f, 0.25f, 0.5f, 0.75f, 1f};
            spec.ticks = new int[] {50};
            spec.captions = new String[] {"← 40 mph", tr("Calm"), "40 mph →"};
            spec.initial = on ? sPowerLevels[id] - 1 : (w != null && w.length > 4 && w[4] >= 0 ? w[4] : 50);
        } else {
            spec.colors = new int[] {0xFF22A851, 0xFFF2D04B, 0xFFD9342B};
            spec.stops = new float[] {0f, 0.5f, 1f};
            spec.ticks = new int[] {50};
            spec.captions = new String[] {tr("None"), "x1", "x10"};
            spec.initial = on ? sPowerLevels[id] - 1 : 50;
        }
        return spec;
    }

    static void noAutofill(View v) {
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        }
    }

    private static final int[] QTY_ITEM = {1, 10, 99, 9999};
    private static final int[] QTY_NPC = {1, 5, 10, 50};
    private static final int[] QTY_BUFF = {1, 5, 15, 60};
    private static final int[] sQtyChoice = {-1, -1, -1};

    private static String qtyText(Section s, int n) {
        return s.buff() ? n + " min" : "x" + n;
    }

    private static int[] qtyOptions(Section s) {
        return s.npc() ? QTY_NPC : s.buff() ? QTY_BUFF : QTY_ITEM;
    }

    private static int qtyDefault(Section s) {
        int chosen = sQtyChoice[s.spriteKind()];
        if (chosen > 0) return chosen;
        if (s.npc()) return 1;
        if (s.buff()) return 5;
        return s.defaultQty > 1 ? 9999 : 1;
    }

    private static int sCurrentSection = -1;
    private static final int SEARCH_DELAY_MS = 150;
    private static final long GIVEN_FLASH_MS = 1200;

    private static void select(final Activity act, final LinearLayout content,
                               final Section[] all, final View[] buttons, final int index) {
        sCurrentSection = index;
        for (int i = 0; i < buttons.length; i++) {
            buttons[i].setBackground(i == index ? gold(act, true) : well(act, true));
        }
        final Section s = all[index];
        content.removeAllViews();
        if (s.kind == Section.POWER) { showPowers(act, content, s); return; }
        if (s.modsRoot) { showMods(act, content, s, index); return; }
        showBrowser(act, content, s, index);
    }

    private static ArrayList<Section> visibleChildren(Section parent) {
        ArrayList<Section> shown = new ArrayList<Section>();
        if (parent.children == null) return shown;
        for (Section f : parent.children) {
            if (f.kind == Section.FOLDERS) {
                if (!parent.fromCatalog || f.children.length == 0) { shown.add(f); continue; }
                Section first = f.children[0];
                first.load();
                if (first.total() > 0) shown.add(f);
                continue;
            }
            f.load();
            if (!parent.fromCatalog || f.subClass < 0 || f.total() > 0) shown.add(f);
        }
        return shown;
    }

    private static TextView crumbText(Activity act, String s, boolean dim) {
        TextView t = text(act, s, dim ? 12 : 15, dim ? INK_DIM : INK);
        t.setSingleLine(true);
        t.setPadding(px(act, 6), 0, 0, 0);
        return t;
    }

    private static LinearLayout crumbs(Activity act, Section icon, String... parts) {
        LinearLayout t = new LinearLayout(act);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.addView(sectionIcon(act, icon, 24));
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] == null) continue;
            if (i > 0) t.addView(crumbText(act, "›", true));
            t.addView(crumbText(act, parts[i], false));
        }
        return t;
    }

    private static TextView chip(Activity act, String label, boolean on) {
        TextView b = text(act, label, 12, INK);
        b.setSingleLine(true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(act, 10), px(act, 4), px(act, 10), px(act, 4));
        b.setBackground(on ? gold(act, false) : well(act, false));
        return b;
    }

    private static void addSpaced(Activity act, LinearLayout row, View v, int w, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.rightMargin = px(act, 3);
        row.addView(v, lp);
    }

    private static View iconTab(Activity act, Section s, boolean on) {
        FrameLayout b = new FrameLayout(act);
        b.setContentDescription(s.title);
        b.setBackground(on ? gold(act, false) : well(act, false));
        b.addView(sectionIcon(act, s, 22), new FrameLayout.LayoutParams(px(act, 22), px(act, 22), Gravity.CENTER));
        return b;
    }

    private static View loadingPage(Activity act, LinearLayout content, Section s, Runnable redraw) {
        content.addView(crumbs(act, s, s.title), new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, px(act, 34)));
        View v = loadingView(act, tr("ReadingGameCatalog"));
        content.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        withCatalog(act, redraw);
        return v;
    }

    private static void showBrowser(final Activity act, final LinearLayout content,
                                    final Section group, final int index) {
        content.removeAllViews();
        final Runnable redraw = new Runnable() {
            @Override public void run() {
                if (sCurrentSection == index) showBrowser(act, content, group, index);
            }
        };
        if (sCatalog == null) { loadingPage(act, content, group, redraw); return; }

        final ArrayList<Section> level1 = visibleChildren(group);
        if (level1.isEmpty()) {
            content.addView(crumbs(act, group, group.title));
            return;
        }
        if (group.tab >= level1.size()) group.tab = 0;
        final Section cur = level1.get(group.tab);
        Section leaf = cur;
        ArrayList<Section> level2 = null;
        if (cur.kind == Section.FOLDERS) {
            level2 = visibleChildren(cur);
            if (cur.tab >= level2.size()) cur.tab = 0;
            leaf = level2.isEmpty() ? null : level2.get(cur.tab);
        }

        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout first = new LinearLayout(act);
        first.setOrientation(LinearLayout.HORIZONTAL);
        first.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < level1.size(); i++) {
            final int k = i;
            Section c = level1.get(i);
            View b = group.iconTabs ? iconTab(act, c, i == group.tab) : chip(act, c.title, i == group.tab);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { group.tab = k; showBrowser(act, content, group, index); }
            });
            if (group.iconTabs) addSpaced(act, first, b, px(act, 34), px(act, 32));
            else addSpaced(act, first, b, LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 30));
        }
        HorizontalScrollView firstScroll = new HorizontalScrollView(act);
        firstScroll.setHorizontalScrollBarEnabled(false);
        firstScroll.addView(first);
        if (level2 != null && level2.size() > 1) {
            tabs.addView(firstScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            View sep = seam(act, true);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Math.max(1, px(act, 2)), px(act, 24));
            sp.leftMargin = px(act, 4);
            sp.rightMargin = px(act, 7);
            tabs.addView(sep, sp);
            LinearLayout second = new LinearLayout(act);
            second.setOrientation(LinearLayout.HORIZONTAL);
            second.setGravity(Gravity.CENTER_VERTICAL);
            for (int i = 0; i < level2.size(); i++) {
                final int k = i;
                TextView b = chip(act, level2.get(i).title, i == cur.tab);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { cur.tab = k; showBrowser(act, content, group, index); }
                });
                addSpaced(act, second, b, LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 28));
            }
            HorizontalScrollView secondScroll = new HorizontalScrollView(act);
            secondScroll.setHorizontalScrollBarEnabled(false);
            secondScroll.addView(second);
            tabs.addView(secondScroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        } else {
            tabs.addView(firstScroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }

        if (leaf == null) {
            content.addView(crumbs(act, group, group.title, cur.title));
            content.addView(tabs);
            return;
        }
        showGrid(act, content, leaf, crumbs(act, group, group.title, cur.title), tabs);
    }

    private static void showMods(final Activity act, final LinearLayout content,
                                 final Section mods, final int index) {
        content.removeAllViews();
        if (mods.tab >= mods.children.length) mods.tab = 0;
        final Section mod = mods.children[mods.tab];

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        content.addView(row, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, px(act, 6), 0);
        for (int i = 0; i < mods.children.length; i++) {
            final int k = i;
            Section m = mods.children[i];
            LinearLayout b = new LinearLayout(act);
            b.setOrientation(LinearLayout.HORIZONTAL);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(px(act, 7), px(act, 5), px(act, 7), px(act, 5));
            b.setBackground(i == mods.tab ? gold(act, true) : well(act, true));
            b.addView(sectionIcon(act, m, 26));
            TextView name = text(act, m.title, 12, INK);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setPadding(px(act, 7), 0, 0, 0);
            b.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mods.tab = k; showMods(act, content, mods, index); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(act, 42));
            lp.bottomMargin = px(act, 4);
            list.addView(b, lp);
        }
        ScrollView listScroll = new ScrollView(act);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.addView(list);
        row.addView(listScroll, new LinearLayout.LayoutParams(px(act, 200), LinearLayout.LayoutParams.MATCH_PARENT));
        row.addView(seam(act, true));

        final LinearLayout inner = new LinearLayout(act);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(px(act, 8), 0, 0, 0);
        row.addView(inner, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        showModFolders(act, inner, mod, index);
    }

    private static void showModFolders(final Activity act, final LinearLayout inner,
                                       final Section mod, final int index) {
        inner.removeAllViews();
        final Runnable redraw = new Runnable() {
            @Override public void run() {
                if (sCurrentSection == index) showModFolders(act, inner, mod, index);
            }
        };
        if (sCatalog == null) { loadingPage(act, inner, mod, redraw); return; }
        if (mod.tab >= mod.children.length) mod.tab = 0;
        Section leaf = mod.children[mod.tab];
        LinearLayout tabs = new LinearLayout(act);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < mod.children.length; i++) {
            final int k = i;
            Section f = mod.children[i];
            LinearLayout b = new LinearLayout(act);
            b.setOrientation(LinearLayout.HORIZONTAL);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(px(act, 8), 0, px(act, 10), 0);
            b.setBackground(i == mod.tab ? gold(act, false) : well(act, false));
            b.addView(sectionIcon(act, f, 20));
            TextView name = text(act, f.title, 12, INK);
            name.setSingleLine(true);
            name.setPadding(px(act, 5), 0, 0, 0);
            b.addView(name);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { mod.tab = k; showModFolders(act, inner, mod, index); }
            });
            addSpaced(act, tabs, b, LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 30));
        }
        HorizontalScrollView scroll = new HorizontalScrollView(act);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(tabs);
        showGrid(act, inner, leaf, null, scroll);
    }

    private static final class CellViews {
        ImageView sprite;
        TextView given;
        int state = -1;
    }

    private static void showGrid(final Activity act, final LinearLayout content, final Section s,
                                 View title, View tabs) {
        s.filtered = null;
        s.load();

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (title != null) header.addView(title, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout searchBox = new LinearLayout(act);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(well(act, false));
        searchBox.setPadding(px(act, 8), 0, px(act, 6), 0);
        searchBox.addView(icon(act, sprite(act, "ic_lupa"), 14));
        final EditText searchField = new EditText(act);
        searchField.setSingleLine(true);
        searchField.setBackground(null);
        searchField.setTextColor(INK);
        searchField.setHintTextColor(INK_DIM);
        searchField.setHint(tr("SearchNameOrId"));
        searchField.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_FILTER
            | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        noAutofill(searchField);
        applyTextSize(act, searchField, 11);
        searchField.setTypeface(font(act));
        searchField.setPadding(px(act, 6), px(act, 2), 0, px(act, 2));
        searchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
            | android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchField.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean focus) { menuKeyboard(act, focus); }
        });
        searchBox.addView(searchField, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, px(act, 32), 1f);
        bp.leftMargin = title != null ? px(act, 10) : 0;
        bp.rightMargin = px(act, 8);
        header.addView(searchBox, bp);

        final Runnable[] applyMode = { null };
        final View[] modeButtons = new View[2];
        for (int m = 0; m < 2; m++) {
            final boolean list = m == 1;
            FrameLayout b = new FrameLayout(act);
            b.setContentDescription(tr(list ? "ViewList" : "ViewIcons"));
            b.setBackground(list == listMode(act) ? gold(act, false) : well(act, false));
            ImageView ic = new ImageView(act);
            setBitmap(act, ic, modeIcon(list));
            b.addView(ic, new FrameLayout.LayoutParams(px(act, 18), px(act, 18), Gravity.CENTER));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (list == listMode(act)) return;
                    setListMode(act, list);
                    modeButtons[0].setBackground(list ? well(act, false) : gold(act, false));
                    modeButtons[1].setBackground(list ? gold(act, false) : well(act, false));
                    if (applyMode[0] != null) applyMode[0].run();
                }
            });
            modeButtons[m] = b;
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(px(act, 32), px(act, 32));
            mp.rightMargin = px(act, m == 1 ? 8 : 3);
            header.addView(b, mp);
        }

        final int[] qty = { qtyDefault(s) };
        final int[] options = qtyOptions(s);
        final TextView[] qtyButtons = new TextView[options.length];
        for (int i = 0; i < options.length; i++) {
            final int n = options[i];
            final TextView b = text(act, qtyText(s, n), 12, INK);
            b.setSingleLine(true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(px(act, 7), 0, px(act, 7), 0);
            b.setMinWidth(px(act, 38));
            b.setBackground(actionBackground(act, n == qty[0]));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    qty[0] = n;
                    sQtyChoice[s.spriteKind()] = n;
                    for (int k = 0; k < options.length; k++) {
                        qtyButtons[k].setBackground(actionBackground(act, options[k] == n));
                    }
                }
            });
            qtyButtons[i] = b;
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 32));
            qp.leftMargin = px(act, 3);
            header.addView(b, qp);
        }
        content.addView(header, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (tabs != null) {
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tp.topMargin = px(act, 6);
            content.addView(tabs, tp);
        }

        final LinearLayout strip = new LinearLayout(act);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackground(well(act, false));
        strip.setPadding(px(act, 10), 0, px(act, 10), 0);
        final ImageView stripSprite = icon(act, null, 24);
        strip.addView(stripSprite);
        final TextView stripName = text(act, "", 14, INK);
        stripName.setSingleLine(true);
        stripName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stripName.setPadding(px(act, 8), 0, 0, 0);
        strip.addView(stripName, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView stripId = text(act, "", 11, INK_DIM);
        stripId.setPadding(px(act, 8), 0, px(act, 12), 0);
        strip.addView(stripId);
        final TextView countLabel = text(act, "", 11, INK_DIM);
        strip.addView(countLabel);

        final int[] selectedId = { -1 };
        final int[] givenId = { -1 };
        final Runnable showSelected = new Runnable() {
            @Override public void run() {
                int id = selectedId[0];
                if (id < 0) {
                    setBitmap(act, stripSprite, null);
                    stripName.setText("");
                    stripId.setText("");
                    return;
                }
                int k = -1;
                for (int i = 0; i < s.total(); i++) if (s.ids[i] == id) { k = i; break; }
                String raw = k >= 0 ? s.nameAt(k) : null;
                stripName.setText(raw == null || raw.length() == 0 ? ("#" + id) : raw);
                stripId.setText((s.npc() ? "NPC " : s.buff() ? "buff " : "id ") + id);
                requestSprite(act, stripSprite, s.spriteKind(), id);
            }
        };
        final Runnable showCount = new Runnable() {
            @Override public void run() {
                int n = s.filtered == null ? s.total() : s.count();
                countLabel.setText(s.filtered == null ? contents(s) : tr("CountOfTotal", n, s.total()));
            }
        };
        showCount.run();

        if (s.total() == 0) {
            TextView empty = text(act, s.npc() ? tr("NoNPCsHere") : s.buff() ? tr("NoBuffsHere")
                : tr("ItemClassesMissing"), 12, INK_DIM);
            empty.setGravity(Gravity.CENTER);
            content.addView(empty, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            return;
        }

        final FrameLayout holder = new FrameLayout(act);
        final android.widget.AbsListView[] view = { null };
        final int cell = px(act, 46);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return s.count(); }
            @Override public Object getItem(int i) { return null; }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View recycled, ViewGroup parent) {
                if (parent instanceof ListView) return row(act, s, s.indexAt(i), recycled, selectedId[0], givenId[0], qty[0]);
                return cell(act, s, s.indexAt(i), recycled, cell, selectedId[0], givenId[0], qty[0]);
            }
        };
        final android.widget.AdapterView.OnItemClickListener give = new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> p, View v, int position, long l) {
                final int id = s.ids[s.indexAt(position)];
                int n = qty[0] < 1 ? 1 : qty[0];
                if (s.buff()) nOnBuff(id, n * 60);
                else if (s.npc()) nOnSpawn(id, n);
                else nOnGive(id, n);
                selectedId[0] = id;
                givenId[0] = id;
                showSelected.run();
                adapter.notifyDataSetChanged();
                holder.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (givenId[0] != id) return;
                        givenId[0] = -1;
                        adapter.notifyDataSetChanged();
                    }
                }, GIVEN_FLASH_MS);
            }
        };
        applyMode[0] = new Runnable() {
            @Override public void run() {
                int first = view[0] == null ? 0 : view[0].getFirstVisiblePosition();
                android.widget.AbsListView v;
                if (listMode(act)) {
                    ListView l = new ListView(act);
                    l.setDivider(new android.graphics.drawable.ColorDrawable(0));
                    l.setDividerHeight(px(act, 3));
                    v = l;
                } else {
                    GridView g = new GridView(act);
                    g.setColumnWidth(cell);
                    g.setNumColumns(GridView.AUTO_FIT);
                    g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
                    g.setHorizontalSpacing(px(act, 4));
                    g.setVerticalSpacing(px(act, 4));
                    v = g;
                }
                v.setSelector(new android.graphics.drawable.ColorDrawable(0));
                v.setCacheColorHint(0);
                v.setVerticalScrollBarEnabled(false);
                v.setAdapter(adapter);
                v.setOnItemClickListener(give);
                holder.removeAllViews();
                holder.addView(v, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                v.setSelection(first);
                view[0] = v;
            }
        };
        applyMode[0].run();
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        gp.topMargin = px(act, 6);
        gp.bottomMargin = px(act, 6);
        content.addView(holder, gp);
        content.addView(strip, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, px(act, 36)));

        final Runnable[] pending = { null };
        searchField.addTextChangedListener(new TextWatcher() {
            @Override public void onTextChanged(CharSequence t, int a1, int b1, int c1) {
                if (pending[0] != null) holder.removeCallbacks(pending[0]);
                final String term = t.toString();
                pending[0] = new Runnable() {
                    @Override public void run() {
                        s.applyFilter(term);
                        showCount.run();
                        adapter.notifyDataSetChanged();
                        if (view[0] != null) view[0].setSelection(0);
                    }
                };
                holder.postDelayed(pending[0], SEARCH_DELAY_MS);
            }
            @Override public void beforeTextChanged(CharSequence t, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(Editable e) { }
        });
    }

    private static Boolean sListMode;

    private static boolean listMode(Activity act) {
        if (sListMode == null) {
            boolean v = false;
            try { v = act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).getBoolean("listMode", false); }
            catch (Throwable t) { }
            sListMode = v;
        }
        return sListMode;
    }

    private static void setListMode(Activity act, boolean on) {
        sListMode = on;
        try { act.getSharedPreferences(PREFS, Activity.MODE_PRIVATE).edit().putBoolean("listMode", on).apply(); }
        catch (Throwable t) { }
    }

    private static final Bitmap[] sModeIcons = new Bitmap[2];

    private static Bitmap modeIcon(boolean list) {
        int k = list ? 1 : 0;
        if (sModeIcons[k] != null) return sModeIcons[k];
        int size = 11;
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int ink = 0xFFFFFFFF, edge = 0xFF000000;
        for (int y = 1; y < size - 1; y++) {
            for (int x = 1; x < size - 1; x++) {
                int ix = x - 1, iy = y - 1;
                boolean on = list ? (iy % 3 != 2 && ix != 2) : (ix % 5 != 4 && iy % 5 != 4);
                if (on) b.setPixel(x, y, ink);
            }
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (b.getPixel(x, y) != 0) continue;
                boolean near = (x > 0 && b.getPixel(x - 1, y) == ink) || (x < size - 1 && b.getPixel(x + 1, y) == ink)
                    || (y > 0 && b.getPixel(x, y - 1) == ink) || (y < size - 1 && b.getPixel(x, y + 1) == ink);
                if (near) b.setPixel(x, y, edge);
            }
        }
        sModeIcons[k] = b;
        return b;
    }

    private static final class RowViews {
        ImageView sprite, action;
        TextView name, detail, given;
        int state = -1;
    }

    private static void scrollLongName(final TextView label) {
        if (label.getTag() instanceof Runnable) label.removeCallbacks((Runnable) label.getTag());
        label.scrollTo(0, 0);
        Runnable tick = new Runnable() {
            private int position;
            private int wait = 45;

            @Override public void run() {
                if (label.getLayout() == null || label.getWidth() == 0) {
                    label.postDelayed(this, 100);
                    return;
                }
                int overflow = (int) label.getLayout().getLineWidth(0) - label.getWidth();
                if (overflow <= 0) return;
                if (wait > 0) {
                    wait--;
                } else if (position < overflow) {
                    position = Math.min(overflow, position + 2);
                    label.scrollTo(position, 0);
                    if (position == overflow) wait = 45;
                } else {
                    position = 0;
                    label.scrollTo(0, 0);
                    wait = 45;
                }
                label.postDelayed(this, 33);
            }
        };
        label.setTag(tick);
        label.postDelayed(tick, 100);
    }

    private static View row(Activity act, Section s, int i, View recycled,
                            int selectedId, int givenId, int qty) {
        LinearLayout r;
        RowViews L;
        if (recycled instanceof LinearLayout && recycled.getTag() instanceof RowViews) {
            r = (LinearLayout) recycled;
            L = (RowViews) recycled.getTag();
        } else {
            L = new RowViews();
            r = new LinearLayout(act);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(px(act, 8), px(act, 5), px(act, 6), px(act, 5));
            L.sprite = icon(act, null, 30);
            r.addView(L.sprite);
            LinearLayout labels = new LinearLayout(act);
            labels.setOrientation(LinearLayout.HORIZONTAL);
            labels.setGravity(Gravity.BOTTOM);
            labels.setPadding(px(act, 10), 0, 0, 0);
            L.name = text(act, "", 14, INK);
            L.name.setSingleLine(true);
            L.name.setHorizontallyScrolling(true);
            L.detail = text(act, "", 10, INK_DIM);
            L.detail.setPadding(px(act, 8), 0, 0, px(act, 2));
            L.given = text(act, "", 11, GRASS_LIT);
            L.given.setPadding(px(act, 10), 0, 0, px(act, 1));
            labels.addView(L.name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            labels.addView(L.detail);
            labels.addView(L.given);
            r.addView(labels, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            L.action = new ImageView(act);
            L.action.setScaleType(ImageView.ScaleType.FIT_CENTER);
            L.action.setPadding(px(act, 8), px(act, 6), px(act, 8), px(act, 6));
            L.action.setBackground(actionBackground(act, false));
            r.addView(L.action, new LinearLayout.LayoutParams(px(act, 46), px(act, 34)));
            r.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                android.widget.AbsListView.LayoutParams.MATCH_PARENT,
                android.widget.AbsListView.LayoutParams.WRAP_CONTENT));
            r.setTag(L);
        }
        final int id = s.ids[i];
        String raw = s.nameAt(i);
        L.name.setText(raw == null || raw.length() == 0 ? ("#" + id) : raw);
        scrollLongName(L.name);
        L.detail.setText(s.npc() ? ("NPC " + id) : s.buff() ? ("buff " + id) : ("id " + id));
        int state = id == selectedId ? 1 : 0;
        if (L.state != state) {
            r.setBackground(state == 1 ? selected(act, false) : well(act, false));
            L.state = state;
        }
        L.given.setText(id == givenId ? qtyText(s, qty).replace(" min", "m").replace("x", "+") : "");
        setBitmap(act, L.action, sprite(act, s.npc() ? "ic_invocar" : "ic_pegar"));
        requestSprite(act, L.sprite, s.spriteKind(), id);
        return r;
    }

    private static String contents(Section f) {
        int n = f.total();
        return tr(f.npc() ? (n == 1 ? "NpcCountOne" : "NpcCountOther")
                  : f.buff() ? (n == 1 ? "BuffCountOne" : "BuffCountOther")
                  : (n == 1 ? "ItemCountOne" : "ItemCountOther"), n);
    }

    private static View cell(Activity act, Section s, int i, View recycled, int size,
                             int selectedId, int givenId, int qty) {
        FrameLayout c;
        CellViews L;
        if (recycled instanceof FrameLayout && recycled.getTag() instanceof CellViews) {
            c = (FrameLayout) recycled;
            L = (CellViews) recycled.getTag();
        } else {
            c = new FrameLayout(act);
            c.setLayoutParams(new android.widget.AbsListView.LayoutParams(
                android.widget.AbsListView.LayoutParams.MATCH_PARENT, size));
            L = new CellViews();
            L.sprite = new ImageView(act);
            L.sprite.setScaleType(ImageView.ScaleType.FIT_CENTER);
            c.addView(L.sprite, new FrameLayout.LayoutParams(px(act, 32), px(act, 32), Gravity.CENTER));
            L.given = text(act, "", 10, GRASS_LIT);
            L.given.setSingleLine(true);
            FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.RIGHT);
            gl.rightMargin = px(act, 3);
            c.addView(L.given, gl);
            c.setTag(L);
        }
        final int id = s.ids[i];
        String raw = s.nameAt(i);
        c.setContentDescription(raw == null || raw.length() == 0 ? ("#" + id) : raw);
        int state = id == selectedId ? 1 : 0;
        if (L.state != state) {
            c.setBackground(state == 1 ? selected(act, true) : well(act, true));
            L.state = state;
        }
        if (id == givenId) {
            L.given.setText(qtyText(s, qty).replace(" min", "m").replace("x", "+"));
            L.given.setVisibility(View.VISIBLE);
        } else {
            L.given.setVisibility(View.GONE);
        }
        requestSprite(act, L.sprite, s.spriteKind(), id);
        return c;
    }

    private static int sPowerTab, sPowerSel = -1;
    private static final int[] GROUP_ICON = {58, 1315, 1844};

    private static int powerColumns(Activity a) {
        int n = (int) (contentUnits(a) / 132);
        return n < 3 ? 3 : n > 8 ? 8 : n;
    }

    private static void showPowers(final Activity act, final LinearLayout content, final Section s) {
        content.removeAllViews();
        readWorldState();
        if (sPowerTab >= s.powerGroups.length) sPowerTab = 0;
        final int g = s.powerGroups[sPowerTab];
        final int[] group = POWER_GROUPS[g];
        if (sPowerSel < 0 || Arrays.binarySearch(sortedCopy(group), sPowerSel) < 0) sPowerSel = group[0];

        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < s.powerGroups.length; i++) {
            final int k = i;
            int gi = s.powerGroups[i];
            LinearLayout b = new LinearLayout(act);
            b.setOrientation(LinearLayout.HORIZONTAL);
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(px(act, 9), 0, px(act, 11), 0);
            b.setBackground(i == sPowerTab ? gold(act, false) : well(act, false));
            b.addView(icon(act, spriteJa(act, SPR_ITEM, GROUP_ICON[gi]), 20));
            TextView t = text(act, tr(POWER_GROUP_NAME[gi]), 13, INK);
            t.setSingleLine(true);
            t.setPadding(px(act, 6), 0, 0, 0);
            b.addView(t);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { sPowerTab = k; sPowerSel = -1; showPowers(act, content, s); }
            });
            addSpaced(act, header, b, LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 32));
        }
        header.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1f));

        final View[] cards = new View[POWER_NAME.length];
        final LinearLayout offButton = new LinearLayout(act);
        offButton.setOrientation(LinearLayout.HORIZONTAL);
        offButton.setGravity(Gravity.CENTER_VERTICAL);
        offButton.setBackground(actionBackground(act, false));
        offButton.setPadding(px(act, 7), 0, px(act, 10), 0);
        final TextView activeLabel = text(act, "", 10, INK);
        activeLabel.setGravity(Gravity.CENTER);
        activeLabel.setMinWidth(px(act, 18));
        activeLabel.setBackground(pixel(act, GRASS, true, false));
        offButton.addView(activeLabel, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 18)));
        TextView offText = text(act, tr("TurnOffAll"), 12, INK);
        offText.setPadding(px(act, 6), 0, 0, 0);
        offButton.addView(offText);
        offButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                for (int i = 0; i < sPowerLevels.length; i++) {
                    if (sPowerLevels[i] == 0) continue;
                    sPowerLevels[i] = 0;
                    nSetPower(i, 0);
                    if (cards[i] != null) paintPowerCard(act, cards[i], i);
                }
                if (sRailPaint != null) sRailPaint.run();
                savePowers(act);
                updateActiveCount(activeLabel);
            }
        });
        header.addView(offButton, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, px(act, 32)));
        sActiveLabel = activeLabel;
        content.addView(header, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final LinearLayout strip = new LinearLayout(act);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setBackground(well(act, false));
        strip.setPadding(px(act, 10), 0, px(act, 10), 0);
        final ImageView stripIcon = icon(act, null, 22);
        strip.addView(stripIcon);
        final TextView stripName = text(act, "", 14, INK);
        stripName.setSingleLine(true);
        stripName.setPadding(px(act, 8), 0, 0, 0);
        strip.addView(stripName);
        final TextView stripDesc = text(act, "", 12, INK_DIM);
        stripDesc.setSingleLine(true);
        stripDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stripDesc.setPadding(px(act, 10), 0, 0, 0);
        strip.addView(stripDesc, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView stripLevels = text(act, "", 11, INK_DIM);
        stripLevels.setSingleLine(true);
        stripLevels.setPadding(px(act, 10), 0, 0, 0);
        strip.addView(stripLevels);
        final Runnable showSelected = new Runnable() {
            @Override public void run() {
                int id = sPowerSel;
                setBitmap(act, stripIcon, powerIcon(act, id));
                stripName.setText(tr(POWER_NAME[id]));
                boolean off = isWorldState(id) && sWorld[worldSlot(id)] < 0;
                stripDesc.setText(off ? tr("EnterWorld") : tr(POWER_DESC[id]));
                StringBuilder lv = new StringBuilder();
                if (POWER_LEVELS[id].length > 1) {
                    for (int k = 0; k < POWER_LEVELS[id].length; k++) {
                        if (k > 0) lv.append("  ·  ");
                        lv.append(tr(POWER_LEVELS[id][k]));
                    }
                }
                stripLevels.setText(lv.toString());
            }
        };

        final int columns = powerColumns(act);
        LinearLayout grid = new LinearLayout(act);
        grid.setOrientation(LinearLayout.VERTICAL);
        LinearLayout queue = null;
        for (int k = 0; k < group.length; k++) {
            if (k % columns == 0) {
                queue = new LinearLayout(act);
                queue.setOrientation(LinearLayout.HORIZONTAL);
                grid.addView(queue, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, px(act, 70)));
            }
            final int id = group[k];
            final View c = powerCard(act, id);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    int previous = sPowerSel;
                    sPowerSel = id;
                    if (previous >= 0 && previous != id && cards[previous] != null) {
                        paintPowerCard(act, cards[previous], previous);
                    }
                    if (isAction(id)) {
                        nSetPower(id, 1);
                        flashActionCard(act, c, id);
                    } else if (isWorldState(id)) {
                        toggleWorldState(act, id);
                        paintPowerCard(act, c, id);
                    } else {
                        sPowerLevels[id] = (sPowerLevels[id] + 1) % (POWER_LEVELS[id].length + 1);
                        nSetPower(id, sPowerLevels[id]);
                        paintPowerCard(act, c, id);
                        savePowers(act);
                        updateActiveCount(activeLabel);
                    }
                    showSelected.run();
                }
            });
            cards[id] = c;
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            cp.setMargins(px(act, 2), px(act, 2), px(act, 2), px(act, 2));
            queue.addView(c, cp);
        }
        int remainder = (columns - group.length % columns) % columns;
        for (int i = 0; i < remainder; i++) {
            View filler = powerCard(act, group[0]);
            filler.setVisibility(View.INVISIBLE);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
            fp.setMargins(px(act, 2), px(act, 2), px(act, 2), px(act, 2));
            queue.addView(filler, fp);
        }

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(grid);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        sp.topMargin = px(act, 6);
        sp.bottomMargin = px(act, 6);
        content.addView(scroll, sp);
        content.addView(strip, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, px(act, 36)));
        showSelected.run();
        updateActiveCount(activeLabel);
    }

    private static int[] sortedCopy(int[] v) {
        int[] c = Arrays.copyOf(v, v.length);
        Arrays.sort(c);
        return c;
    }

    private static final class PowerCardViews {
        TextView nameLabel, levelLabel;
        ImageView icon;
    }

    private static View powerCard(Activity act, int id) {
        PowerCardViews k = new PowerCardViews();
        FrameLayout c = new FrameLayout(act);
        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setPadding(px(act, 4), px(act, 4), px(act, 4), px(act, 4));
        k.icon = icon(act, powerIcon(act, id), 28);
        col.addView(k.icon);
        k.nameLabel = text(act, tr(POWER_NAME[id]), 11, INK);
        k.nameLabel.setSingleLine(true);
        k.nameLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        k.nameLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        np.topMargin = px(act, 3);
        col.addView(k.nameLabel, np);
        c.addView(col, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        k.levelLabel = text(act, "", 9, GRASS_LIT);
        k.levelLabel.setSingleLine(true);
        k.levelLabel.setPadding(px(act, 4), 0, px(act, 4), 0);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.RIGHT);
        lp.topMargin = px(act, 4);
        lp.rightMargin = px(act, 4);
        c.addView(k.levelLabel, lp);
        c.setTag(k);
        paintPowerCard(act, c, id);
        return c;
    }

    private static void setBadge(Activity act, TextView t, String label, boolean bright) {
        t.setText(label);
        t.setTextColor(bright ? 0xFFFFF36B : GRASS_LIT);
        t.setBackground(label.length() == 0 ? null : pixel(act, OUTLINE, true, false));
    }

    private static Drawable cardBackground(Activity act, int id, boolean on) {
        if (on) return pixel(act, GRASS, true, true);
        return id == sPowerSel ? selected(act, true) : well(act, true);
    }

    private static void paintPowerCard(Activity act, View c, int id) {
        PowerCardViews k = (PowerCardViews) c.getTag();
        if (isWorldState(id)) { paintWorldCard(act, c, k, id); return; }
        int n = sPowerLevels[id];
        boolean on = n > 0;
        c.setBackground(cardBackground(act, id, on));
        setBadge(act, k.levelLabel, on && POWER_LEVELS[id].length > 1 ? tr(POWER_LEVELS[id][n - 1]) : "", on);
    }

    private static void paintWorldCard(Activity act, View c, PowerCardViews k, int id) {
        int v = sWorld[worldSlot(id)];
        boolean on = v > 0;
        if (id == P_DIFFICULTY) {
            int m = v < 0 ? 0 : Math.min(v, GAME_MODE_ICON.length - 1);
            setBitmap(act, k.icon, sprite(act, GAME_MODE_ICON[m]));
        }
        c.setBackground(cardBackground(act, id, on));
        String label = v < 0 ? "" : id != P_DIFFICULTY ? (v == 1 ? tr("On") : "")
                                                       : tr(GAME_MODE[Math.min(v, GAME_MODE.length - 1)]);
        setBadge(act, k.levelLabel, label, on);
    }

    private static void flashActionCard(final Activity act, final View c, final int id) {
        PowerCardViews k = (PowerCardViews) c.getTag();
        c.setBackground(cardBackground(act, id, true));
        setBadge(act, k.levelLabel, tr("ActionDone"), true);
        c.postDelayed(new Runnable() {
            @Override public void run() {
                paintPowerCard(act, c, id);
            }
        }, ACTION_FLASH_MS);
    }

    private static void updateActiveCount(TextView t) {
        int n = 0;
        for (int v : sPowerLevels) if (v > 0) n++;
        t.setText(String.valueOf(n));
        View button = (View) t.getParent();
        if (button != null) button.setVisibility(n == 0 ? View.INVISIBLE : View.VISIBLE);
    }

    private static final int ERROR_PANEL = 0xFF2B335A, ERROR_BORDER = 0xFF4E5275,
        ERROR_INNER = 0xFF1A1E39, ERROR_BUTTON = 0xFF323471,
        ERROR_TITLE = 0xFFF9E141, ERROR_TEXT = 0xFFD5DAF2;
    private static Dialog sErrorDialog;
    private static TextView sErrorTitle, sErrorMods, sErrorBody;
    private static ScrollView sErrorScroll;
    private static String sErrorText = "";
    public static void showError(final String text) {
        final Activity act = sActivity;
        if (act == null) return;
        act.runOnUiThread(new Runnable() {
            @Override public void run() {
                try { buildError(act, text); } catch (Throwable t) { }
            }
        });
    }
    private static boolean genericTag(String name) {
        return java.util.Arrays.asList("mod", "Mod", "i", "System", "Microsoft",
            "Terraria", "Mono", "UnityEngine", "log4net").contains(name);
    }
    private static String bracketName(String line) {
        int open = line.indexOf('[');
        while (open >= 0 && open <= 96) {
            int end = line.indexOf(']', open);
            if (end <= open + 1 || end - open > 61) return null;
            String name = line.substring(open + 1, end).trim();
            boolean valid = name.length() > 0 && name.indexOf(':') < 0 && name.indexOf('/') < 0;
            if (valid && !genericTag(name)) return name;
            open = line.indexOf('[', end);
        }
        return null;
    }
    private static String stripTags(String line) {
        String s = line.trim();
        int open = s.indexOf('[');
        if (open > 0 && open <= 24) s = s.substring(open);
        boolean strippedName = false;
        while (s.startsWith("[")) {
            int end = s.indexOf(']');
            if (end <= 1 || end > 61) break;
            String name = s.substring(1, end).trim();
            if (!genericTag(name)) {
                if (strippedName) break;
                strippedName = true;
            }
            s = s.substring(end + 1).trim();
            if (s.startsWith(": ")) s = s.substring(2).trim();
            if (strippedName) break;
        }
        return s;
    }
    private static String namespaceOf(String fullName) {
        int dot = fullName.indexOf('.');
        if (dot <= 0) return null;
        String root = fullName.substring(0, dot);
        return genericTag(root) ? null : root;
    }
    private static String errorModName(String text) {
        if (text == null) return null;
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String name = bracketName(lines[i]);
            if (name != null) return name;
        }
        String s = "";
        for (int i = lines.length - 1; i >= 0 && s.length() == 0; i--) s = lines[i].trim();
        s = stripTags(s);
        if (s.startsWith("mod ")) {
            int colon = s.indexOf(':');
            if (colon > 4 && colon <= 84) {
                String uid = s.substring(4, colon).trim();
                if (uid.length() > 0) return "Mod " + uid;
            }
            return null;
        }
        for (String prefix : new String[] {"buff ", "cloud ", "net: ", "hook "}) {
            if (!s.startsWith(prefix)) continue;
            String rest = s.substring(prefix.length());
            int cut = rest.length();
            int colon = rest.indexOf(':'), space = rest.indexOf(' ');
            if (colon >= 0) cut = Math.min(cut, colon);
            if (space >= 0) cut = Math.min(cut, space);
            return namespaceOf(rest.substring(0, cut));
        }
        int colon = s.indexOf(':');
        if (colon > 0) {
            String head = s.substring(0, colon);
            if (head.indexOf(' ') < 0) return namespaceOf(head);
        }
        return null;
    }
    private static String jsonField(String json, String field) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
            "\"" + field + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(json);
        String value = m.find() ? m.group(1).replace("\\\"", "\"")
            .replace("\\\\", "\\").trim() : "";
        return value.length() > 0 ? value : null;
    }
    // Compile/load errors carry only the package uid ("mod <uid>: ..."), so
    // resolve it against the installed package manifest for a readable name.
    private static String installedModName(Activity act, String uid) {
        try {
            File external = act.getExternalFilesDir(null);
            File base = external != null && external.getParentFile() != null
                ? external.getParentFile() : act.getFilesDir();
            File dir = new File(new File(base, "bunny_packs"), uid);
            for (String manifestName : new String[] {"manifest.json", "mod.json"}) {
                File manifest = new File(dir, manifestName);
                if (!manifest.isFile()) continue;
                byte[] bytes = new byte[(int) Math.min(manifest.length(), 65536)];
                try (InputStream in = new FileInputStream(manifest)) {
                    int read = in.read(bytes);
                    if (read <= 0) continue;
                    String json = new String(bytes, 0, read, "UTF-8");
                    String name = jsonField(json, "name");
                    if (name == null) name = jsonField(json, "id");
                    if (name != null) return name;
                }
            }
        } catch (Throwable t) { }
        return null;
    }
    private static java.util.List<String> errorModNames(Activity act, String text) {
        java.util.List<String> names = new java.util.ArrayList<>();
        if (text == null) return names;
        for (String line : text.split("\n")) {
            String name = bracketName(line);
            if (name != null && !names.contains(name)) names.add(name);
        }
        java.util.regex.Matcher uids = java.util.regex.Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
            .matcher(text);
        while (uids.find()) {
            String name = installedModName(act, uids.group().toLowerCase(java.util.Locale.ROOT));
            if (name != null && !names.contains(name)) names.add(name);
        }
        return names;
    }
    // Short title; long mod names go in the wrapping subtitle below it.
    private static String errorTitle(Activity act, String text) {
        int names = errorModNames(act, text).size();
        if (names > 1) return "Mod errors (" + names + ")";
        if (names == 1 || errorModName(text) != null) return "Mod error";
        if (text != null) for (String line : text.split("\n")) {
            if (line.trim().startsWith("[mod]")) return "Mod error";
        }
        return "Bunny Loader error";
    }
    private static String errorMods(Activity act, String text) {
        java.util.List<String> names = errorModNames(act, text);
        if (!names.isEmpty()) return String.join(", ", names);
        String mod = errorModName(text);
        return mod != null && !mod.startsWith("Mod ") ? mod : "";
    }
    private static String errorBody(Activity act, String text) {
        if (text == null) return "";
        String[] lines = text.split("\n", -1);
        boolean several = errorModNames(act, text).size() > 1;
        for (int i = 0; i < lines.length; i++) {
            if (bracketName(lines[i]) == null) continue;
            StringBuilder body = new StringBuilder();
            for (int j = i; j < lines.length; j++) {
                String name = bracketName(lines[j]);
                String line = name != null
                    ? (several ? name + ": " + stripTags(lines[j]) : stripTags(lines[j]))
                    : lines[j];
                if (body.length() == 0 && line.trim().length() == 0) continue;
                if (body.length() > 0) body.append('\n');
                body.append(line);
            }
            String out = body.toString().trim();
            if (out.length() > 0) return out;
            break;
        }
        lines[0] = stripTags(lines[0]);
        return String.join("\n", lines).trim();
    }
    private static int errorBodyHeight(Activity act, String body) {
        int lines = 1 + body.length() / 58;
        for (int i = 0; i < body.length(); i++) if (body.charAt(i) == '\n') lines++;
        return px(act, Math.max(48, Math.min(150, 30 + lines * 13)));
    }
    private static void updateError(Activity act, String text) {
        String body = errorBody(act, text);
        sErrorTitle.setText(errorTitle(act, text));
        String mods = errorMods(act, text);
        sErrorMods.setText(mods);
        sErrorMods.setVisibility(mods.length() > 0 ? View.VISIBLE : View.GONE);
        sErrorBody.setText(body);
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) sErrorScroll.getLayoutParams();
        params.height = errorBodyHeight(act, body);
        sErrorScroll.setLayoutParams(params);
        sErrorScroll.scrollTo(0, 0);
    }
    private static Button errorButton(Activity act, String label) {
        Button b = new Button(act);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(INK);
        b.setTypeface(font(act));
        b.setMinimumWidth(0);
        b.setMinimumHeight(0);
        applyTextSize(act, b, 14);
        b.setBackground(panel(act, ERROR_BUTTON, OUTLINE));
        b.setPadding(px(act, 10), px(act, 6), px(act, 10), px(act, 6));
        b.setLayoutParams(new LinearLayout.LayoutParams(px(act, 104), px(act, 42)));
        return b;
    }
    private static void buildError(final Activity act, String text) {
        if (act.isFinishing()) return;
        sErrorText = text;
        if (sErrorDialog != null && sErrorDialog.isShowing()) {
            updateError(act, text);
            return;
        }
        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(panelBig(act, ERROR_PANEL, ERROR_BORDER));
        int pad = px(act, 16);
        root.setPadding(pad, pad, pad, pad);
        sErrorTitle = text(act, "", 18, ERROR_TITLE);
        sErrorTitle.setSingleLine(true);
        sErrorTitle.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(sErrorTitle);
        sErrorMods = text(act, "", 14, ERROR_TEXT);
        sErrorMods.setMaxLines(2);
        sErrorMods.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(sErrorMods);
        sErrorScroll = new ScrollView(act);
        sErrorScroll.setBackground(pixel(act, ERROR_INNER, false, false));
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, px(act, 48));
        scrollParams.topMargin = px(act, 10);
        sErrorScroll.setLayoutParams(scrollParams);
        sErrorBody = new TextView(act);
        sErrorBody.setTextColor(ERROR_TEXT);
        sErrorBody.setTypeface(Typeface.MONOSPACE);
        sErrorBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        int inner = px(act, 10);
        sErrorBody.setPadding(inner, inner, inner, inner);
        sErrorScroll.addView(sErrorBody);
        root.addView(sErrorScroll);
        updateError(act, text);
        LinearLayout buttons = new LinearLayout(act);
        buttons.setGravity(Gravity.END);
        LinearLayout.LayoutParams buttonRow = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        buttonRow.topMargin = px(act, 12);
        buttons.setLayoutParams(buttonRow);
        Button copy = errorButton(act, "Copy");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm =
                    (ClipboardManager) act.getSystemService(Activity.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("bunny", sErrorText));
                Toast.makeText(act, "Log copied", Toast.LENGTH_SHORT).show();
            }
        });
        buttons.addView(copy);
        final Dialog dlg = new Dialog(act);
        Button ok = errorButton(act, "OK");
        ((LinearLayout.LayoutParams) ok.getLayoutParams()).leftMargin = px(act, 10);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        buttons.addView(ok);
        root.addView(buttons);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(root);
        Window window = dlg.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0));
            WindowManager.LayoutParams params = window.getAttributes();
            params.width = (int) (act.getResources().getDisplayMetrics().widthPixels * 0.84f);
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            window.setAttributes(params);
        }
        dlg.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface dialog) {
                if (sErrorDialog != dlg) return;
                sErrorDialog = null;
                sErrorTitle = sErrorMods = sErrorBody = null;
                sErrorScroll = null;
            }
        });
        sErrorDialog = dlg;
        dlg.show();
    }

}
