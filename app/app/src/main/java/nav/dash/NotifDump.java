package nav.dash;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses `dumpsys notification --noredact` (run by the Shizuku helper as shell). This is how Dash Nav reads
 * Google Maps' turn-by-turn notification and the caller's name WITHOUT notification access: sideloaded apps
 * that ask for notification access are blocked by Google Play Protect in some countries.
 * Pure Java, so it's unit-tested on a JVM against real captured output.
 */
final class NotifDump {
    private NotifDump() {}
    static final String MAPS = "com.google.android.apps.maps";

    static final class Result {
        boolean nav; String title = "", text = "", sub = "", big = ""; int progress = -1, max = -1;
        String caller = "";   // title of a call notification (incoming or ongoing), "" if none
    }

    private static final Pattern PKG = Pattern.compile("pkg=(\\S+)");
    private static final Pattern CHANNEL = Pattern.compile("channel=(\\S+)");
    private static final Pattern CATEGORY = Pattern.compile("category=(\\S+)");
    private static final Pattern EXTRA = Pattern.compile("^\\s*android\\.(title|text|subText|bigText|progress|progressMax)=(?:null|\\S+ \\((.*)\\))\\s*$");
    /** A value that runs over several lines: OsmAnd's bigText puts the route summary on a second line. */
    private static final Pattern OPEN = Pattern.compile("^\\s*android\\.(title|text|subText|bigText)=\\S+ \\((.*)$");

    static Result parse(String dump) { return parse(dump, MAPS); }

    /** As {@link #parse(String)}, reading the navigation notification of the map app {@code navPkg}. */
    static Result parse(String dump, String navPkg) {
        Result r = new Result();
        String[] blocks = dump.split("(?m)^(?=\\s*NotificationRecord\\()");
        for (String b : blocks) {
            int nl = b.indexOf('\n');
            String head = nl < 0 ? b : b.substring(0, nl);
            if (!head.contains("NotificationRecord(")) continue;
            String pkg = find(PKG, head), ch = find(CHANNEL, head), cat = find(CATEGORY, head);
            boolean isNav = navPkg.equals(pkg) && (ch.startsWith("1_foreground") || "navigation".equals(cat));
            boolean isCall = "call".equals(cat);
            if (!isNav && !isCall) continue;
            String title = "", text = "", sub = "", big = ""; int prog = -1, max = -1;
            String[] lines = b.split("\n");
            for (int i = 1; i < lines.length; i++) {
                String line = lines[i];
                if (line.matches("^ {0,2}\\S.*")) break;        // next dumpsys section: this record ended
                String key, v;
                Matcher m = EXTRA.matcher(line);
                if (m.matches()) { key = m.group(1); v = m.group(2) == null ? "" : m.group(2); }
                else {
                    Matcher o = OPEN.matcher(line);
                    if (!o.matches()) continue;
                    StringBuilder sb = new StringBuilder(o.group(2));
                    while (++i < lines.length) {
                        String c = lines[i];
                        if (c.endsWith(")")) { sb.append('\n').append(c, 0, c.length() - 1); break; }
                        sb.append('\n').append(c);
                    }
                    key = o.group(1); v = sb.toString();
                }
                v = NavText.spaces(v).trim();
                switch (key) {
                    case "title": title = v; break;
                    case "text": text = v; break;
                    case "subText": sub = v; break;
                    case "bigText": big = v; break;
                    case "progress": prog = toInt(v); break;
                    case "progressMax": max = toInt(v); break;
                }
            }
            if (isNav && !r.nav && !(title.isEmpty() && text.isEmpty())) {
                r.nav = true; r.title = title; r.text = text; r.sub = sub; r.big = big; r.progress = prog; r.max = max;
            }
            if (isCall && r.caller.isEmpty()) r.caller = callerName(title, text);
        }
        return r;
    }

    private static final Pattern GENERIC = Pattern.compile(
            "(?i)^((incoming|ongoing|outgoing|current|missed|wi-?fi|hd|volte)\\s+)*((voice|video|whatsapp|audio)\\s+)?call(ing)?\\b.*|^(calling|dialing|ringing|on hold|connecting)\\b.*|^$");
    /** A dialer may put "Incoming call" in the title and the name/number in the text, or the other way round. */
    static String callerName(String title, String text) {
        String t = title == null ? "" : title.trim(), x = text == null ? "" : text.trim();
        if (!GENERIC.matcher(t).matches()) return t;
        if (!GENERIC.matcher(x).matches()) return x;
        return "";
    }

    private static String find(Pattern p, String s) { Matcher m = p.matcher(s); return m.find() ? m.group(1) : ""; }
    private static int toInt(String s) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return -1; } }
}
