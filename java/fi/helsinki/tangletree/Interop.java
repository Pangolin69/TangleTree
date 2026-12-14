package fi.helsinki.tangletree;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Exchange with other tree viewers: branch and label colours stored by FigTree in tree files,
 * iTOL annotation files (TREE_COLORS and LABELS), and trees written back out with their colours
 * for FigTree.
 */
final class Interop {
    private Interop() {}

    /** A FigTree colour stored on a node as [&!color=#rrggbb] (FigTree also writes it as a signed integer). */
    static Color figTreeColour(Node n) {
        if (n == null || n.attrs == null) return null;
        String v = n.attrs.get("!color");
        if (v == null) return null;
        try {
            v = v.strip();
            if (v.startsWith("#")) return Color.decode(v);
            return new Color((int) Long.parseLong(v), false);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ iTOL

    /** Reads an iTOL TREE_COLORS or LABELS file into formatting for one tree; returns a summary. */
    static String readItol(Session ses, int tree, String text) {
        Settings s = ses.s;
        Tree t = ses.rooted[tree];
        if (t == null) return "Tree " + Settings.LETTERS.charAt(tree) + " is not loaded.";
        List<String> lines = text.lines().toList();
        if (lines.isEmpty()) return "The file is empty.";
        String kind = lines.get(0).strip().toUpperCase(Locale.ROOT);
        String sep = ",";
        boolean data = false;
        int done = 0, missing = 0, skipped = 0;
        Map<String, Node> leaf = new HashMap<>();
        for (Node l : t.leaves()) leaf.put(l.label, l);
        for (String raw : lines.subList(1, lines.size())) {
            String ln = raw.strip();
            if (ln.isEmpty() || ln.startsWith("#")) continue;
            if (!data) {
                String up = ln.toUpperCase(Locale.ROOT);
                if (up.startsWith("SEPARATOR")) {
                    String w = up.substring(9).strip();
                    sep = w.startsWith("TAB") ? "\t" : w.startsWith("SPACE") ? " " : ",";
                } else if (up.equals("DATA")) data = true;
                continue;
            }
            String[] f = sep.equals(" ") ? ln.split("\\s+") : ln.split(java.util.regex.Pattern.quote(sep), -1);
            if (f.length < 2) continue;
            Node n = find(t, leaf, f[0].strip());
            if (n == null) {
                missing++;
                continue;
            }
            if (kind.startsWith("LABELS")) {
                Taxa.Info in = n.isLeaf() ? ses.infoOf(tree, n) : null;
                if (in == null) {
                    skipped++;
                    continue;
                }
                s.displayOverrides.put(in.key, f[1].strip());
                done++;
            } else if (kind.startsWith("TREE_COLORS")) {
                if (f.length < 3) continue;
                String type = f[1].strip().toLowerCase(Locale.ROOT);
                Color c;
                try {
                    c = parseColour(f[2].strip());
                } catch (RuntimeException e) {
                    skipped++;
                    continue;
                }
                String extra = f.length > 3 ? f[3].strip() : "";
                double factor = 1;
                if (f.length > 4) {
                    try {
                        factor = Double.parseDouble(f[4].strip());
                    } catch (NumberFormatException ignored) {
                        // not a number: keep 1
                    }
                }
                String id = Style.clade(n);
                switch (type) {
                    case "clade", "branch" -> {
                        Style st = s.styles.computeIfAbsent(Style.key(Style.Part.BRANCH, tree, id), z -> new Style());
                        st.colour = c;
                        st.clade = type.equals("clade");
                        if (factor != 1) st.width = s.branchWidthPt * factor;
                        if (extra.equalsIgnoreCase("dashed")) st.dashed = true;
                        done++;
                    }
                    case "label" -> {
                        if (!n.isLeaf()) {
                            skipped++;
                            continue;
                        }
                        Taxa.Info in = ses.infoOf(tree, n);
                        Style st = s.styles.computeIfAbsent(Style.key(Style.Part.TIP, tree, in != null ? in.key : n.label), z -> new Style());
                        st.colour = c;
                        String e = extra.toLowerCase(Locale.ROOT);
                        if (e.contains("bold")) st.bold = true;
                        if (e.contains("italic")) st.italic = true;
                        if (factor != 1) st.size = s.labelPt * factor;
                        done++;
                    }
                    case "range" -> {
                        Settings.Annotation an = new Settings.Annotation();
                        an.tree = tree;
                        an.type = Settings.AnnType.CLADE_LABEL;
                        an.taxa = taxa(ses, tree, n);
                        an.text = extra.isBlank() ? "" : extra;
                        an.colour = c;
                        an.legend = "";
                        s.annotations.add(an);
                        done++;
                    }
                    default -> skipped++;
                }
            } else return "Only iTOL TREE_COLORS and LABELS files can be read (this one starts with " + lines.get(0).strip() + ").";
        }
        return done + " entries applied to tree " + Settings.LETTERS.charAt(tree) + (missing > 0 ? ", " + missing + " not found in the tree" : "")
                + (skipped > 0 ? ", " + skipped + " of a kind TangleTree does not draw" : "") + ".";
    }

    private static Color parseColour(String v) {
        if (v.startsWith("#")) return Color.decode(v.length() == 9 ? v.substring(0, 7) : v);
        String l = v.toLowerCase(Locale.ROOT);
        if (l.startsWith("rgb")) {
            String[] p = l.replaceAll("[^0-9.,]", "").split(",");
            return new Color(Integer.parseInt(p[0].split("\\.")[0]), Integer.parseInt(p[1].split("\\.")[0]), Integer.parseInt(p[2].split("\\.")[0]));
        }
        throw new IllegalArgumentException(v);
    }

    /** A tip by label, or the last common ancestor of two tips written as A|B. */
    private static Node find(Tree t, Map<String, Node> leaf, String id) {
        if (id.contains("|")) {
            List<Node> ns = new ArrayList<>();
            for (String p : id.split("\\|")) {
                Node n = leaf.get(p.strip());
                if (n == null) return null;
                ns.add(n);
            }
            return Tree.mrca(ns);
        }
        return leaf.get(id);
    }

    private static String taxa(Session ses, int tree, Node n) {
        List<String> out = new ArrayList<>();
        for (Node l : n.leaves()) {
            Taxa.Info in = ses.infoOf(tree, l);
            out.add(in != null ? Taxa.plain(in.display) : l.label);
        }
        return String.join("; ", out);
    }

    // ------------------------------------------------------------------ FigTree export

    /** The drawn trees as one NEXUS file that FigTree opens with the branch and label colours of the figure. */
    static String figTreeNexus(Session ses) {
        Settings s = ses.s;
        StringBuilder taxa = new StringBuilder(), trees = new StringBuilder();
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (int i : ses.drawn()) {
            Tree t = ses.work[i].copy();
            Map<Node, Node> back = new IdentityHashMap<>();
            List<Node> a = ses.work[i].root.preorder(), b = t.root.preorder();
            for (int k = 0; k < a.size(); k++) back.put(b.get(k), a.get(k));
            Map<Node, Style> down = new IdentityHashMap<>();
            for (Node c : t.root.preorder()) {
                Node o = back.get(c);
                Style own = s.style(Style.Part.BRANCH, i, Style.clade(o));
                Style up = c.parent == null ? null : down.get(c.parent);
                Style e = own != null ? own.over(up) : up;
                down.put(c, own != null && own.clade ? e : up);
                Color col = e != null ? e.colour : null;
                if (c.isLeaf() && c.wedge == null) {
                    Taxa.Info in = ses.info.get(o);
                    Style ts = s.style(Style.Part.TIP, i, in != null ? in.key : o.label);
                    if (ts != null && ts.colour != null) col = ts.colour;
                    if (col == null && in != null && in.group != null) col = s.group(in.group).colour;
                    c.label = in != null ? Taxa.plain(in.display) : o.label;
                    names.add(c.label);
                }
                if (c.attrs != null) c.attrs.remove("!color");
                if (col != null) c.putAttr("!color", String.format(Locale.ROOT, "#%06x", col.getRGB() & 0xFFFFFF));
            }
            for (Node w : t.leaves())
                if (w.wedge != null && w.wedgeClade != null)
                    for (Node l : w.wedgeClade.leaves()) {
                        Taxa.Info in = ses.info.get(back.getOrDefault(l, l));
                        if (in != null) l.label = Taxa.plain(in.display);
                        names.add(l.label);
                    }
            String title = s.trees[i].title.isBlank() ? "tree_" + Settings.LETTERS.charAt(i) : s.trees[i].title;
            trees.append("\ttree ").append(NewickIO.quote(Taxa.plain(title))).append(" = [&R] ").append(NewickIO.write(t, true, true)).append('\n');
        }
        taxa.append("begin taxa;\n\tdimensions ntax=").append(names.size()).append(";\n\ttaxlabels\n");
        for (String n : names) taxa.append("\t").append(NewickIO.quote(n)).append('\n');
        taxa.append(";\nend;\n\n");
        return "#NEXUS\n[written by TangleTree " + TangleTree.VERSION + "; colours as in the figure]\n\n" + taxa + "begin trees;\n" + trees
                + "end;\n\nbegin figtree;\n\tset appearance.branchColorAttribute=\"User selection\";\n\tset tipLabels.colorAttribute=\"User selection\";\nend;\n";
    }
}
