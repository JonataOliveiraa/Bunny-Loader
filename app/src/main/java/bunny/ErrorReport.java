package bunny;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Error log -> body for the in-game panel. Only installed mods get a name, no line is dropped.
public final class ErrorReport {
    private static final String CSHARP = "[mod] ";
    private static final Pattern LOGGER = Pattern.compile("\\[([^\\[\\]]+)\\] (.*)");
    private static final Pattern LOADING = Pattern.compile("mod ([0-9a-f-]{36}):? (.*)");
    private static final Pattern CONTENT = Pattern.compile("(?<![\\w./\\\\-])([\\w.-]+)/\\w");
    private static final Pattern PACK_FOLDER = Pattern.compile("/bunny_packs/([0-9a-f-]{36})/");
    private static final Pattern FRAME = Pattern.compile("^\\s+at (\\w+)\\.");

    private final Map<String, String> installed;
    private final String body;
    private boolean fromMod;

    // installed: uid and id -> display name
    public ErrorReport(String log, Map<String, String> installed) {
        this.installed = installed;
        StringBuilder out = new StringBuilder();
        for (String line : log.split("\n", -1)) {
            boolean csharp = line.startsWith(CSHARP);
            String entry = csharp ? line.substring(CSHARP.length()) : line;
            fromMod |= isFromMod(entry, csharp);
            if (csharp) entry = withName(LOGGER, entry);
            out.append(withName(LOADING, entry)).append('\n');
        }
        body = out.toString().trim();
    }

    public boolean fromMod() { return fromMod; }
    public String body() { return body; }

    // [Name] and mod <uid> are always a mod, even one we can't name
    private boolean isFromMod(String entry, boolean csharp) {
        return csharp && LOGGER.matcher(entry).matches() || LOADING.matcher(entry).matches()
            || isInstalled(CONTENT, entry) || isInstalled(PACK_FOLDER, entry) || isInstalled(FRAME, entry);
    }

    private boolean isInstalled(Pattern pattern, String entry) {
        Matcher m = pattern.matcher(entry);
        return m.find() && installed.containsKey(m.group(1));
    }

    // "[Id] error" or "mod <uid>: error" -> "Name: error"
    private String withName(Pattern header, String entry) {
        Matcher m = header.matcher(entry);
        String name = m.matches() ? installed.get(m.group(1)) : null;
        return name == null ? entry : name + ": " + m.group(2);
    }
}
