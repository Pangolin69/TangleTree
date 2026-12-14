package fi.helsinki.tangletree;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Turns raw tip labels into display names, groups, data values and matching keys.
 * Priority: project overrides, then the mapping table, then the label regex, then the raw label.
 *
 * <p>Each tip has an identity key (for overrides and highlighting) and one or more match keys.
 * Tips in different trees are connected when they share a match key, so one tip can connect to
 * several (accessions against a species tree, a parasite on several hosts, gene copies).
 */
final class Taxa {

    static final class Info {
        String raw;
        String key;
        String display;
        String group;
        boolean highlighted;
        /** Normalised keys used to connect tips across trees. */
        final Set<String> match = new LinkedHashSet<>();
        final Map<String, String> data = new LinkedHashMap<>();
        /** Members when this tip stands for a collapsed group. */
        List<Info> members;
    }

    static final class Row {
        String display;
        String group;
        boolean highlight;
        List<String> match;
        final Map<String, String> data = new LinkedHashMap<>();
    }

    final Map<String, Row> mapping = new HashMap<>();
    final List<String> dataHeaders = new ArrayList<>();
    String warning;
    private final Settings s;
    private Pattern regex;
    private final Map<String, String> repl = new LinkedHashMap<>();

    Taxa(Settings s, String mappingText) {
        this.s = s;
        if (mappingText != null) parseMapping(mappingText);
        if (!s.labelRegex.isBlank()) {
            try {
                regex = Pattern.compile(s.labelRegex);
            } catch (PatternSyntaxException e) {
                warning = "label regex: " + e.getDescription();
            }
        }
        for (String part : s.replacements.split("[;\\n]")) {
            int eq = part.indexOf('=');
            if (eq > 0) repl.put(part.substring(0, eq).strip(), part.substring(eq + 1).strip());
        }
    }

    static String readMapping(String path) throws IOException {
        if (path == null || path.isBlank()) return null;
        if (path.startsWith("demo:")) return Demo.resource(path.substring(5));
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    static String separator(String header) {
        return header.contains("\t") ? "\t" : header.contains(";") ? ";" : ",";
    }

    /**
     * Header row required. Recognised columns: label, display, group, highlight and match
     * (match keys separated by ';' or '|'). Every other column is a data column.
     */
    private void parseMapping(String text) {
        List<String> lines = text.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        if (lines.isEmpty()) return;
        String head = lines.get(0);
        String sep = separator(head);
        String[] h = head.split(sep, -1);
        int cl = -1, cd = -1, cg = -1, ch = -1, cm = -1;
        List<Integer> dataCols = new ArrayList<>();
        for (int i = 0; i < h.length; i++) {
            String k = h[i].strip().toLowerCase(Locale.ROOT);
            if (cl < 0 && (k.equals("label") || k.equals("taxon") || k.equals("tip") || k.equals("raw"))) cl = i;
            else if (cd < 0 && (k.equals("display") || k.equals("name") || k.equals("display_name"))) cd = i;
            else if (cg < 0 && (k.equals("group") || k.equals("species") || k.equals("clade") || k.equals("taxon_group"))) cg = i;
            else if (ch < 0 && (k.equals("highlight") || k.equals("bold"))) ch = i;
            else if (cm < 0 && (k.equals("match") || k.equals("match_key") || k.equals("key") || k.equals("associate") || k.equals("host"))) cm = i;
            else if (!k.isEmpty()) {
                dataCols.add(i);
                dataHeaders.add(h[i].strip());
            }
        }
        if (cl < 0) {
            warning = "mapping file needs a 'label' column";
            return;
        }
        // a separator inside match values must not be the column separator
        String matchSep = sep.equals(";") ? "\\|" : "[;|]";
        for (int r = 1; r < lines.size(); r++) {
            String[] f = lines.get(r).split(sep, -1);
            if (f.length <= cl) continue;
            Row row = new Row();
            row.display = cd >= 0 && cd < f.length && !f[cd].isBlank() ? f[cd].strip() : null;
            row.group = cg >= 0 && cg < f.length && !f[cg].isBlank() ? f[cg].strip() : null;
            if (ch >= 0 && ch < f.length) {
                String v = f[ch].strip().toLowerCase(Locale.ROOT);
                row.highlight = v.equals("1") || v.equals("yes") || v.equals("true") || v.equals("x") || v.equals("y");
            }
            if (cm >= 0 && cm < f.length && !f[cm].isBlank()) {
                row.match = new ArrayList<>();
                for (String m : f[cm].split(matchSep)) if (!m.isBlank()) row.match.add(m.strip());
            }
            for (int k = 0; k < dataCols.size(); k++) {
                int c = dataCols.get(k);
                if (c < f.length && !f[c].isBlank()) row.data.put(dataHeaders.get(k), f[c].strip());
            }
            mapping.put(f[cl].strip(), row);
        }
    }

    Info resolve(String raw) {
        return resolve(raw, true);
    }

    Info resolve(String raw, boolean overrides) {
        if (raw == null) raw = "";
        Info in = new Info();
        in.raw = raw;
        Row row = mapping.get(raw);
        String display = null, group = null;
        if (regex != null) {
            Matcher m = regex.matcher(raw);
            if (m.matches()) {
                try {
                    if (!s.displayTemplate.isBlank()) display = clean(m.replaceFirst(s.displayTemplate));
                    if (!s.groupTemplate.isBlank()) group = m.replaceFirst(s.groupTemplate).strip();
                } catch (RuntimeException e) {
                    warning = "regex template: " + e.getMessage();
                }
            }
        }
        if (row != null && row.display != null) display = row.display;
        if (row != null && row.group != null) group = row.group;
        if (display == null) display = s.italicBinomials ? italicNames(clean(raw)) : clean(raw);
        in.key = s.matchBy == Settings.MatchBy.RAW_LABEL ? raw : plain(display);
        in.display = overrides ? s.displayOverrides.getOrDefault(in.key, display) : display;
        String go = overrides ? s.groupOverrides.get(in.key) : null;
        in.group = go != null ? (go.isBlank() ? null : go) : group;
        in.highlighted = s.highlights.contains(in.key) || (row != null && row.highlight);
        if (row != null && row.match != null) for (String m : row.match) in.match.add(norm(m));
        else in.match.add(norm(in.key));
        if (row != null) in.data.putAll(row.data);
        return in;
    }

    /** Display name before any project override (used to tell whether an edit is an override). */
    String baseDisplay(String raw) {
        return resolve(raw, false).display;
    }

    private String clean(String d) {
        String out = s.underscoresToSpaces ? d.replace('_', ' ') : d;
        for (Map.Entry<String, String> e : repl.entrySet()) out = out.replace(e.getKey(), e.getValue());
        return out.strip();
    }

    private static final java.util.Set<String> NOT_EPITHETS = java.util.Set.of("sp", "spp", "cf", "aff", "var", "subsp", "ssp", "f",
            "nov", "indet", "sect", "ser", "subg", "nr", "gr", "agg", "hybrid", "x");
    private static final Pattern BINOMIAL = Pattern.compile("^([A-Z][a-z]{2,}(?= )|[A-Z]\\.) ?([a-z][a-z-]{2,})(?=\\s|$)(.*)$");
    private static final Pattern INFRA = Pattern.compile("(\\s(?:subsp|ssp|var|f)\\.?\\s)([a-z][a-z-]{2,})(?=\\s|$)");

    /**
     * Italicises a Latin binomial at the start of a name, e.g. "Solanum commersonii PI243503" becomes
     * "*Solanum commersonii* PI243503", and infraspecific epithets after subsp., var. or f.; other words,
     * collector names and numbers stay upright. Names that already carry markup are left alone.
     */
    static String italicNames(String d) {
        if (d == null || d.contains("*")) return d;
        Matcher m = BINOMIAL.matcher(d);
        if (!m.matches() || NOT_EPITHETS.contains(m.group(2))) {
            // a genus followed by sp. or cf. keeps an italic genus only
            Matcher g = Pattern.compile("^([A-Z][a-z]{2,})(\\s(?:sp|spp|cf|aff)\\.?(?:\\s|$).*)$").matcher(d);
            return g.matches() ? "*" + g.group(1) + "*" + g.group(2) : d;
        }
        String rest = INFRA.matcher(m.group(3)).replaceAll("$1*$2*");
        return "*" + m.group(1) + " " + m.group(2) + "*" + rest; // an abbreviated genus ("S. nigrum") counts too
    }

    /** Text without *italic* and **bold** markup. */
    static String plain(String s) {
        return s == null ? "" : s.replace("**", "").replace("*", "");
    }

    /** Matching key: markup removed, underscores as spaces, case and spacing ignored. */
    static String norm(String s) {
        return plain(s).replace('_', ' ').strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * Association table: each row lists tips (raw labels or display names) that should be
     * connected; returns, per row, the names on it.
     */
    static List<List<String>> readAssociations(String text) {
        List<List<String>> out = new ArrayList<>();
        if (text == null) return out;
        List<String> lines = text.lines().filter(l -> !l.isBlank() && !l.startsWith("#")).toList();
        if (lines.isEmpty()) return out;
        String sep = separator(lines.get(0));
        for (String l : lines) {
            List<String> names = new ArrayList<>();
            for (String f : l.split(sep)) if (!f.isBlank()) names.add(f.strip());
            if (names.size() >= 2) out.add(names);
        }
        return out;
    }
}
