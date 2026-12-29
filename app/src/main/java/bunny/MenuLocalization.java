package bunny;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

public final class MenuLocalization {
    private static volatile TranslationCatalog catalog = new TranslationCatalog(new HashMap<String, Map<String, String>>());
    private static volatile String language = TranslationCatalog.FALLBACK;
    private static String choice = "";
    private static final Map<String, Map<String, String>> tables = new HashMap<>();

    private MenuLocalization() { }

    public static synchronized void initialize(Context context) {
        SharedPreferences prefs = context.getSharedPreferences("bunny_localization", Context.MODE_PRIVATE);
        try { choice = prefs.getString("language", ""); }
        catch (ClassCastException invalidPreference) { choice = ""; }
        loadLanguage(context);
    }

    private static void loadLanguage(Context context) {
        String selected = TranslationCatalog.resolveLanguage(choice, Locale.getDefault());
        int previous = tables.size();
        loadTable(context, TranslationCatalog.FALLBACK);
        loadTable(context, selected);
        if (tables.size() != previous) catalog = new TranslationCatalog(tables);
        language = selected;
    }

    private static void loadTable(Context context, String code) {
        if (tables.containsKey(code)) return;
        String path = "localization/" + TranslationCatalog.culture(code) + ".json";
        try {
            tables.put(code, readTable(context, path));
        } catch (Exception error) {
            Log.e("BunnyLoader", "Could not read " + path, error);
        }
    }

    private static Map<String, String> readTable(Context context, String path) throws Exception {
        StringBuilder json = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open(path), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) json.append(line);
        }
        JSONObject entries = new JSONObject(json.toString());
        Map<String, String> table = new HashMap<>();
        Iterator<String> keys = entries.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            table.put(key, entries.optString(key, ""));
        }
        return table;
    }

    public static String language() { return language; }
    public static synchronized String choice() { return choice; }

    public static synchronized boolean select(Context context, String selected) {
        if (selected == null) selected = "";
        if (!selected.isEmpty()) selected = TranslationCatalog.resolveLanguage(selected, Locale.getDefault());
        if (!context.getSharedPreferences("bunny_localization", Context.MODE_PRIVATE)
                .edit().putString("language", selected).commit()) return false;
        choice = selected;
        loadLanguage(context);
        return true;
    }

    public static String text(String key, Object... args) {
        return catalog.text(language, key, args);
    }
}
