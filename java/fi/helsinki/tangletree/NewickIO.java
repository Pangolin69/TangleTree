package fi.helsinki.tangletree;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads Newick and NEXUS tree files and writes Newick. Underscores in names are kept. */
final class NewickIO {
    private NewickIO() {}

    static List<Tree> read(Path p) throws IOException {
        return parseAny(Files.readString(p, StandardCharsets.UTF_8));
    }

    /** A parse error at a character of the text being parsed; parseAny turns it into a line and column. */
    static final class ParseError extends IOException {
        final int index;

        ParseError(String msg, int index) {
            super(msg);
            this.index = index;
        }
    }

    static List<Tree> parseAny(String text) throws IOException {
        String t = text.strip();
        if (t.toUpperCase(Locale.ROOT).startsWith("#NEXUS")) return parseNexus(t);
        int lead = text.indexOf(t.isEmpty() ? "" : t.substring(0, 1));
        List<Tree> out = new ArrayList<>();
        List<int[]> starts = new ArrayList<>();
        List<String> stmts = splitStatements(t, starts);
        for (int k = 0; k < stmts.size(); k++) {
            try {
                out.add(parse(stmts.get(k)));
            } catch (ParseError e) {
                int at = lead + starts.get(k)[0] + e.index;
                throw new IOException((stmts.size() > 1 ? "tree " + (k + 1) + ": " : "") + e.getMessage() + " " + where(text, at));
            }
        }
        if (out.isEmpty()) throw new IOException("no tree found");
        return out;
    }

    /** "at line 3, column 17, near '...(A,B))...'", for an index into text. */
    static String where(String text, int at) {
        at = Math.max(0, Math.min(at, Math.max(0, text.length() - 1)));
        int line = 1, col = 1;
        for (int i = 0; i < at; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                col = 1;
            } else col++;
        }
        int a = Math.max(0, at - 18), b = Math.min(text.length(), at + 18);
        String near = text.substring(a, b).replaceAll("\\s+", " ");
        return "at line " + line + ", column " + col + ", near '" + (a > 0 ? "…" : "") + near + (b < text.length() ? "…" : "") + "'";
    }

    /** Split on ';' outside quotes and comments. */
    private static List<String> splitStatements(String t) {
        return splitStatements(t, new ArrayList<>());
    }

    /** As above; starts receives, for each statement, the index of its first non-blank character in t. */
    private static List<String> splitStatements(String t, List<int[]> starts) {
        List<String> out = new ArrayList<>();
        int begin = 0;
        StringBuilder cur = new StringBuilder();
        boolean q = false;
        int depth = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            cur.append(c);
            if (q) {
                if (c == '\'') q = false;
            } else if (depth > 0) {
                if (c == ']') depth--;
            } else if (c == '\'') q = true;
            else if (c == '[') depth++;
            else if (c == ';') {
                String raw = cur.toString(), s = raw.strip();
                if (s.length() > 1) {
                    out.add(s);
                    starts.add(new int[]{begin + raw.indexOf(s.charAt(0))});
                }
                cur.setLength(0);
                begin = i + 1;
            }
        }
        String raw = cur.toString(), s = raw.strip();
        if (!s.isEmpty() && s.contains("(")) {
            out.add(s + ";");
            starts.add(new int[]{begin + raw.indexOf(s.charAt(0))});
        }
        return out;
    }

    private static List<Tree> parseNexus(String t) throws IOException {
        String up = t.toUpperCase(Locale.ROOT);
        int b = up.indexOf("BEGIN TREES");
        if (b < 0) throw new IOException("NEXUS file has no TREES block");
        int e = up.indexOf("END;", b);
        if (e < 0) e = up.indexOf("ENDBLOCK;", b);
        String block = t.substring(b, e < 0 ? t.length() : e);
        Map<String, String> translate = new HashMap<>();
        List<Tree> out = new ArrayList<>();
        for (String stmt : splitStatements(block.substring(block.indexOf(';') + 1))) {
            String s = stmt.strip();
            // comments such as [species trees] may stand before a command
            while (s.startsWith("[") && s.indexOf(']') > 0) s = s.substring(s.indexOf(']') + 1).strip();
            String su = s.toUpperCase(Locale.ROOT);
            if (su.startsWith("TRANSLATE")) {
                String body = s.substring(9, s.length() - 1);
                for (String pair : body.split(",")) {
                    String[] kv = pair.strip().split("\\s+", 2);
                    if (kv.length == 2) translate.put(kv[0], unquote(kv[1].strip()));
                }
            } else if (su.startsWith("TREE ") || su.startsWith("UTREE ")) {
                int eq = s.indexOf('=');
                if (eq < 0) continue;
                String name = s.substring(s.indexOf(' ') + 1, eq).strip().replaceFirst("^\\*", "").strip();
                Tree tr = parse(s.substring(eq + 1));
                tr.name = unquote(name);
                if (!translate.isEmpty()) {
                    for (Node l : tr.leaves()) {
                        String v = translate.get(l.label);
                        if (v != null) l.label = v;
                    }
                }
                out.add(tr);
            }
        }
        if (out.isEmpty()) throw new IOException("NEXUS TREES block contains no tree");
        return out;
    }

    private static String unquote(String s) {
        if (s.length() >= 2 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length() - 1).replace("''", "'");
        return s;
    }

    private static final String DELIM = "(),:;[";
    private static String pendingComment;

    /** Parse "&key=value,key={a,b}" (BEAST) or "&&NHX:key=value:key=value". */
    static void parseAttrs(String body, Node n) {
        String b = body.startsWith("&&NHX") ? body.substring(5) : body.substring(1);
        char sep = body.startsWith("&&NHX") ? ':' : ',';
        int depth = 0;
        boolean q = false;
        StringBuilder cur = new StringBuilder();
        List<String> parts = new ArrayList<>();
        for (char c : b.toCharArray()) {
            if (c == '"') q = !q;
            if (!q && c == '{') depth++;
            if (!q && c == '}') depth--;
            if (!q && depth == 0 && c == sep) {
                parts.add(cur.toString());
                cur.setLength(0);
            } else cur.append(c);
        }
        parts.add(cur.toString());
        for (String part : parts) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String k = part.substring(0, eq).strip(), v = part.substring(eq + 1).strip();
            if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) v = v.substring(1, v.length() - 1);
            n.putAttr(k, v);
        }
    }

    /** Numbers in an attribute value such as "0.97" or "{1.2,3.4}". */
    static double[] numbers(String v) {
        if (v == null) return new double[0];
        String t = v.replace("{", "").replace("}", "");
        List<Double> out = new ArrayList<>();
        for (String x : t.split(",")) {
            try {
                out.add(Double.parseDouble(x.strip()));
            } catch (NumberFormatException ignored) {
                // skip non-numeric
            }
        }
        double[] a = new double[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** Parse one Newick string. */
    static Tree parse(String s) throws IOException {
        Node root = null, cur = null, last = null;
        boolean expectNode = true;
        pendingComment = null;
        java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>(); // where each unclosed '(' is
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '[') { // comment; [&...] and [&&NHX:...] carry node annotations
                int j = s.indexOf(']', i);
                String body = s.substring(i + 1, j < 0 ? n : j);
                i = j < 0 ? n : j + 1;
                if (body.startsWith("&")) {
                    Node target = expectNode ? null : last;
                    if (target == null && expectNode && cur != null) {
                        // comment before a tip name, e.g. BEAST writes it after the name; attach to next tip
                        pendingComment = body;
                    } else if (target != null) parseAttrs(body, target);
                }
                continue;
            }
            if (c == '(') {
                Node nd = new Node();
                if (cur != null) cur.add(nd);
                else if (root == null) root = nd;
                else throw new ParseError("a '(' after the tree has already closed", i);
                open.push(i);
                cur = nd;
                expectNode = true;
                i++;
            } else if (c == ',' || c == ')') {
                if (cur == null) throw new ParseError(c == ')' ? "a ')' with no matching '('" : "a ',' outside the tree's parentheses", i);
                if (c == ')' && !open.isEmpty()) open.pop();
                if (expectNode) { // empty leaf
                    Node leaf = new Node();
                    cur.add(leaf);
                }
                if (c == ',') {
                    expectNode = true;
                } else {
                    last = cur;
                    cur = cur.parent;
                    expectNode = false;
                }
                i++;
            } else if (c == ':') {
                if (expectNode) {
                    last = new Node();
                    if (cur == null) root = last;
                    else cur.add(last);
                    expectNode = false;
                }
                int j = i + 1;
                while (j < n && DELIM.indexOf(s.charAt(j)) < 0) j++;
                String num = s.substring(i + 1, j).strip();
                try {
                    if (last != null) last.length = Double.parseDouble(num);
                } catch (NumberFormatException ex) {
                    throw new ParseError("the branch length '" + num + "' is not a number", i + 1);
                }
                i = j;
            } else if (c == ';') {
                break;
            } else { // label
                String lab;
                if (c == '\'' || c == '"') {
                    StringBuilder sb = new StringBuilder();
                    int j = i + 1;
                    while (j < n) {
                        char d = s.charAt(j);
                        if (d == c) {
                            if (j + 1 < n && s.charAt(j + 1) == c) {
                                sb.append(c);
                                j += 2;
                                continue;
                            }
                            break;
                        }
                        sb.append(d);
                        j++;
                    }
                    lab = sb.toString();
                    i = j + 1;
                } else {
                    int j = i;
                    while (j < n && DELIM.indexOf(s.charAt(j)) < 0) j++;
                    lab = s.substring(i, j).strip();
                    i = j;
                }
                if (expectNode) {
                    Node leaf = new Node();
                    leaf.label = lab;
                    if (pendingComment != null) {
                        parseAttrs(pendingComment, leaf);
                        pendingComment = null;
                    }
                    if (cur == null) {
                        if (root != null) throw new ParseError("text after the tree has closed: '" + lab + "' (is a ';' missing between two trees?)", i - 1);
                        root = leaf;
                    } else cur.add(leaf);
                    last = leaf;
                    expectNode = false;
                } else if (last != null) {
                    last.label = last.label == null ? lab : last.label + " " + lab;
                }
            }
        }
        if (root == null) throw new ParseError("the tree is empty", 0);
        if (cur != null) throw new ParseError(open.size() + (open.size() == 1 ? " '(' is" : " '(' are") + " never closed; the innermost one opens", open.isEmpty() ? 0 : open.peek());
        Tree t = new Tree(root);
        t.suppressUnifurcations();
        return t;
    }

    static String write(Tree t, boolean lengths) {
        return write(t, lengths, false);
    }

    static String write(Tree t, boolean lengths, boolean attrs) {
        StringBuilder sb = new StringBuilder();
        write(t.root, sb, lengths, attrs);
        return sb.append(';').toString();
    }

    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9_.\\-/|+*&%$#@!?=<>~]+");

    private static void write(Node n, StringBuilder sb, boolean lengths, boolean attrs) {
        if (n.wedge != null && n.wedgeClade != null) { // a collapsed group is written out in full
            Node c = n.wedgeClade;
            sb.append('(');
            for (int i = 0; i < c.children.size(); i++) {
                if (i > 0) sb.append(',');
                write(c.children.get(i), sb, lengths, attrs);
            }
            sb.append(')');
            if (c.label != null && !c.label.isEmpty()) sb.append(quote(c.label));
        } else if (!n.isLeaf()) {
            sb.append('(');
            for (int i = 0; i < n.children.size(); i++) {
                if (i > 0) sb.append(',');
                write(n.children.get(i), sb, lengths, attrs);
            }
            sb.append(')');
        }
        if (n.label != null && !n.label.isEmpty() && n.wedge == null) sb.append(quote(n.label));
        if (attrs && n.attrs != null && !n.attrs.isEmpty()) {
            sb.append("[&");
            boolean first = true;
            for (java.util.Map.Entry<String, String> e : n.attrs.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(e.getKey()).append('=').append(e.getValue());
            }
            sb.append(']');
        }
        if (lengths && !Double.isNaN(n.length) && n.parent != null) sb.append(':').append(fmt(n.length));
    }

    static String quote(String s) {
        Matcher m = SAFE.matcher(s);
        if (m.matches()) return s;
        return "'" + s.replace("'", "''") + "'";
    }

    private static String fmt(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
        String s = String.format(Locale.ROOT, "%.8g", d);
        if (s.contains("e") || s.contains("E")) return s;
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s + "0" : s;
    }
}
