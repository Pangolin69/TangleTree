package fi.helsinki.tangletree;

import java.awt.Color;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A formatting override for one element of the figure, set by clicking it: colour, font, size,
 * weight, slant, line width, dashes, replacement text, or hiding it. Unset fields fall back to
 * the next more general override (this element in every tree, then every element of the kind in
 * this tree, then in every tree) and finally to the global settings.
 *
 * <p>Keys are {@code part|tree|id}: part is one of {@link Part}, tree is A, B, C or * and id names
 * the element (a taxon key, a clade as its sorted tip labels, two linked tips, legend text) or *.
 */
final class Style {
    Color colour;
    String font;
    double size = Double.NaN;
    Boolean bold, italic, dashed;
    double width = Double.NaN;
    boolean hidden;
    String text;
    /** for branches: apply to every branch below as well */
    boolean clade;
    /** moved by dragging, in points */
    double dx = Double.NaN, dy = Double.NaN;

    enum Part {
        TIP("Tip label"), BRANCH("Branch"), NODE("Node"), SUPPORT("Support value"), LINK("Connector"), ANNOTATION("Clade or branch label"),
        TITLE("Tree title"), SUBTITLE("Subtitle"), LEGEND("Legend item"), EVENT("Reconciliation event"), DOT("Tip dot"),
        FREE("Text or arrow");
        final String label;
        Part(String l) { label = l; }
        String key() { return name().toLowerCase(Locale.ROOT); }
    }

    static String key(Part p, int tree, String id) {
        return p.key() + "|" + (tree < 0 ? "*" : String.valueOf(Settings.LETTERS.charAt(tree))) + "|" + (id == null ? "*" : id);
    }

    static String linkTree(int left, int right) {
        return String.valueOf(Settings.LETTERS.charAt(left)) + Settings.LETTERS.charAt(right);
    }

    /** Clade identifier: the sorted raw labels of its real tips (inside triangles too). */
    static String clade(Node n) {
        List<String> l = new ArrayList<>();
        for (Node x : n.leaves()) {
            if (x.wedge != null) for (Node m : x.wedge) l.add(m.label);
            else l.add(x.label);
        }
        l.sort(null);
        return String.join(";", l);
    }

    boolean isEmpty() {
        return colour == null && font == null && Double.isNaN(size) && bold == null && italic == null && dashed == null
                && Double.isNaN(width) && !hidden && text == null && !clade && Double.isNaN(dx) && Double.isNaN(dy);
    }

    Style copy() {
        return parse(toString());
    }

    /** Fields set here win over those of the other style. */
    Style over(Style o) {
        if (o == null) return this;
        Style r = copy();
        if (r.colour == null) r.colour = o.colour;
        if (r.font == null) r.font = o.font;
        if (Double.isNaN(r.size)) r.size = o.size;
        if (r.bold == null) r.bold = o.bold;
        if (r.italic == null) r.italic = o.italic;
        if (r.dashed == null) r.dashed = o.dashed;
        if (Double.isNaN(r.width)) r.width = o.width;
        r.hidden |= o.hidden;
        if (r.text == null) r.text = o.text;
        if (Double.isNaN(r.dx)) r.dx = o.dx;
        if (Double.isNaN(r.dy)) r.dy = o.dy;
        return r;
    }

    @Override
    public String toString() {
        List<String> p = new ArrayList<>();
        if (colour != null) p.add("colour=" + Settings.hex(colour));
        if (font != null) p.add("font=" + enc(font));
        if (!Double.isNaN(size)) p.add("size=" + size);
        if (bold != null) p.add("bold=" + bold);
        if (italic != null) p.add("italic=" + italic);
        if (dashed != null) p.add("dashed=" + dashed);
        if (!Double.isNaN(width)) p.add("width=" + width);
        if (hidden) p.add("hidden=true");
        if (clade) p.add("clade=true");
        if (!Double.isNaN(dx)) p.add("dx=" + dx);
        if (!Double.isNaN(dy)) p.add("dy=" + dy);
        if (text != null) p.add("text=" + enc(text));
        return String.join(";", p);
    }

    static Style parse(String s) {
        Style st = new Style();
        if (s == null) return st;
        for (String kv : s.split(";")) {
            int e = kv.indexOf('=');
            if (e < 0) continue;
            String k = kv.substring(0, e), v = kv.substring(e + 1);
            try {
                switch (k) {
                    case "colour" -> st.colour = Color.decode(v);
                    case "font" -> st.font = dec(v);
                    case "size" -> st.size = Double.parseDouble(v);
                    case "bold" -> st.bold = Boolean.parseBoolean(v);
                    case "italic" -> st.italic = Boolean.parseBoolean(v);
                    case "dashed" -> st.dashed = Boolean.parseBoolean(v);
                    case "width" -> st.width = Double.parseDouble(v);
                    case "hidden" -> st.hidden = Boolean.parseBoolean(v);
                    case "clade" -> st.clade = Boolean.parseBoolean(v);
                    case "text" -> st.text = dec(v);
                    case "dx" -> st.dx = Double.parseDouble(v);
                    case "dy" -> st.dy = Double.parseDouble(v);
                    default -> { }
                }
            } catch (RuntimeException ignored) {
                // a damaged value is skipped
            }
        }
        return st;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String dec(String s) {
        return URLDecoder.decode(s, StandardCharsets.UTF_8);
    }

    /**
     * The style that applies to an element: the exact key, then the same element in every tree,
     * then the kind in this tree, then the kind everywhere.
     */
    static Style resolve(Map<String, Style> styles, Part p, int tree, String id) {
        if (styles.isEmpty()) return null;
        Style r = null;
        for (String k : new String[]{key(p, tree, id), key(p, -1, id), key(p, tree, null), key(p, -1, null)}) {
            Style s = styles.get(k);
            if (s != null) r = r == null ? s : r.over(s);
        }
        return r;
    }

    double offX() {
        return Double.isNaN(dx) ? 0 : dx;
    }

    double offY() {
        return Double.isNaN(dy) ? 0 : dy;
    }

    static double offX(Style s) {
        return s == null ? 0 : s.offX();
    }

    static double offY(Style s) {
        return s == null ? 0 : s.offY();
    }

    static String treeName(int t) {
        return t < 0 ? "every tree" : "tree " + Settings.LETTERS.charAt(t);
    }
}
