package bunny;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Error log -> mods + body for the in-game panel. Only installed mods count, no line is dropped.
public final class ErrorReport {
    private static final String CSHARP = "[mod] ";
    private static final Pattern LOGGER = Pattern.compile("\\[([^\\[\\]]+)\\] (.*)");
    private static final Pattern LOADING = Pattern.compile("mod ([0-9a-f-]{36}):? (.*)");
    private static final Pattern CONTENT = Pattern.compile("(?<![\\w./\\\\-])([\\w.-]+)/\\w");
    private static final Pattern PACK_FOLDER = Pattern.compile("/bunny_packs/([0-9a-f-]{36})/");
    private static final Pattern FRAME = Pattern.compile("\\s+at (\\w+)\\.");

    private final Map<String, String> installed;
    private final List<String> mods = new ArrayList<>();
    private final String body;
    private boolean fromMod;

    // installed: uid and id -> display name
    public ErrorReport(String log, Map<String, String> installed) {
        this.installed = installed;
        String[] lines = log.split("\n", -1);
        findMods(lines);
        body = clean(lines);
    }

    public List<String> mods() { return mods; }
    public boolean fromMod() { return fromMod; }
    public String body() { return body; }

    private void findMods(String[] lines) {
        boolean searchTrace = false;
        for (String line : lines) {
            if (line.isEmpty()) continue;
            if (Character.isWhitespace(line.charAt(0))) {
                // no name in the header: first stack frame of a mod
                if (searchTrace && add(first(FRAME, line))) searchTrace = false;
                continue;
            }
            boolean csharp = line.startsWith(CSHARP);
            String entry = csharp ? line.substring(CSHARP.length()) : line;
            boolean named = csharp && addOwner(LOGGER, entry) || addOwner(LOADING, entry);
            if (!named) named = add(first(CONTENT, entry)) || add(first(PACK_FOLDER, entry));
            if (csharp) searchTrace = !named;
            else if (named) searchTrace = false;
        }
    }

    // a mod wrote it even when its name is unknown
    private boolean addOwner(Pattern header, String entry) {
        Matcher m = header.matcher(entry);
        if (!m.matches()) return false;
        fromMod = true;
        return add(m.group(1));
    }

    private boolean add(String key) {
        String name = key == null ? null : installed.get(key);
        if (name == null) return false;
        fromMod = true;
        if (!mods.contains(name)) mods.add(name);
        return true;
    }

    private static String first(Pattern pattern, String line) {
        Matcher m = pattern.matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private String clean(String[] lines) {
        StringBuilder out = new StringBuilder();
        for (String line : lines) {
            boolean csharp = line.startsWith(CSHARP);
            String entry = csharp ? line.substring(CSHARP.length()) : line;
            if (csharp) entry = withoutOwner(LOGGER, entry);
            out.append(withoutOwner(LOADING, entry)).append('\n');
        }
        return out.toString().trim();
    }

    // one mod: the subtitle already names it; several: "Name: error"
    private String withoutOwner(Pattern header, String entry) {
        Matcher m = header.matcher(entry);
        String name = m.matches() ? installed.get(m.group(1)) : null;
        if (name == null) return entry;
        return mods.size() > 1 ? name + ": " + m.group(2) : m.group(2);
    }
}
