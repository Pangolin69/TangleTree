package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.BasicStroke;
import java.awt.Font;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lays out and draws a two- or three-way tanglegram into a display list (all lengths in points). */
final class Renderer {
    static final double MM = 72.0 / 25.4;
    static final Color GREY = new Color(0x8C8C8C);
    static final Color HPD = new Color(106, 143, 200, 115);
    static final Color MARK = new Color(255, 214, 10, 150);

    record Hit(int tree, Node node, double x, double y, Rectangle2D label) {}

    /** An element of the figure that can be clicked and formatted. */
    record Pick(Style.Part part, int tree, Node node, String id, Shape area, String what, Object ref) {}

    /** Resolved text formatting. */
    record TS(String family, double size, Color colour, Boolean bold, Boolean italic, boolean hidden) {}

    record Run(String text, int style) {}

    record Col(String name, boolean heat, double min, double max, double width) {}

    /** Geometry of one drawn tree. */
    static final class View {
        int idx;
        Tree tree;
        Settings.TreeSettings ts;
        List<Node> tips;
        int dir;            // +1: root left, tips right; -1: mirrored
        double rootX, tipX;
        double labelW, dataW, blockW;
        double colLeft = Double.NaN, colRight = Double.NaN;
        boolean through, data;
        double rows;        // height in rows (triangles take more than one)
        double ageRoot = Double.NaN, unitsPerPt = Double.NaN, maxDepth;
        final Map<Node, Double> X = new IdentityHashMap<>(), Y = new IdentityHashMap<>();
        final Map<Node, double[]> span = new IdentityHashMap<>();   // tip top and bottom y
        final Map<Node, Double> baseX = new IdentityHashMap<>();    // base of a triangle
        final Map<Node, Double> age = new IdentityHashMap<>();
        final Map<String, List<Node>> byKey = new HashMap<>();
        final Map<Node, Double> labelStart = new IdentityHashMap<>(), labelEnd = new IdentityHashMap<>();
    }

    final Settings s;
    final Session ses;
    final Painter.DisplayList dl = new Painter.DisplayList();
    final List<Hit> hits = new ArrayList<>();
    final List<Pick> picks = new ArrayList<>();
    private double legendLeft;
    final List<View> views = new ArrayList<>();
    final Map<Integer, View> viewOf = new HashMap<>();
    private final Node selected;
    private final Set<String> emphasis;
    private final List<Col> cols = new ArrayList<>();

    Renderer(Session ses, Node selected) {
        this(ses, selected, Set.of());
    }

    Renderer(Session ses, Node selected, Set<String> emphasis) {
        this.ses = ses;
        this.s = ses.s;
        this.selected = selected;
        this.emphasis = emphasis == null ? Set.of() : emphasis;
    }

    /** Annotations from the project plus those made from ILS test tables. */
    List<Settings.Annotation> allAnnotations() {
        List<Settings.Annotation> all = new ArrayList<>(s.annotations);
        all.addAll(ses.ilsAnnotations);
        return all;
    }

    // ------------------------------------------------------------------ text helpers

    private Font font(int style, double size) {
        return Painter.Fonts.font(s.fontFamily, style, size);
    }

    private Font font(String family, int style, double size) {
        return Painter.Fonts.font(family == null || family.isBlank() ? s.fontFamily : family, style, size);
    }

    TS ts(Style st, double size, Color colour) {
        if (st == null) return new TS(null, size, colour, null, null, false);
        return new TS(st.font, Double.isNaN(st.size) ? size : st.size, st.colour != null ? st.colour : colour, st.bold, st.italic, st.hidden);
    }

    List<Run> apply(List<Run> rs, TS t) {
        if (t.bold() == null && t.italic() == null) return rs;
        List<Run> out = new ArrayList<>();
        for (Run r : rs) {
            int st = r.style();
            if (t.bold() != null) st = t.bold() ? st | Font.BOLD : st & ~Font.BOLD;
            if (t.italic() != null) st = t.italic() ? st | Font.ITALIC : st & ~Font.ITALIC;
            out.add(new Run(r.text(), st));
        }
        return out;
    }

    double width(List<Run> rs, TS t) {
        if (t.hidden()) return 0;
        double w = 0;
        for (Run r : apply(rs, t)) w += Painter.Fonts.width(r.text(), font(t.family(), r.style(), t.size()));
        return w;
    }

    /** Draws formatted rich text with its baseline at y and returns its bounds (null when hidden). */
    Rectangle2D draw(List<Run> rs0, double x, double y, TS t, int ha) {
        if (t.hidden()) return null;
        List<Run> rs = apply(rs0, t);
        double w = width(rs, t);
        double cx = x - w * (ha + 1) / 2.0, x0 = cx;
        Font f0 = font(t.family(), Font.PLAIN, t.size());
        for (Run r : rs) {
            Font f = font(t.family(), r.style(), t.size());
            dl.text(r.text(), cx, y, f, t.colour(), -1);
            cx += Painter.Fonts.width(r.text(), f);
        }
        double asc = Painter.Fonts.ascent(f0), desc = Painter.Fonts.descent(f0);
        return new Rectangle2D.Double(x0, y - asc, Math.max(w, 2), asc + desc);
    }

    Style st(Style.Part p, int tree, String id) {
        return s.style(p, tree, id);
    }

    private String tipId(Node l) {
        Taxa.Info i = info(l);
        return i != null ? i.key : String.valueOf(l.label);
    }

    TS tipTS(View v, Node l) {
        Color ft = v.ts.figTreeColours ? Interop.figTreeColour(l) : null;
        if (ft == null && s.greyUnmatched && unmatched.contains(l)) ft = s.unmatchedColour;
        return ts(st(Style.Part.TIP, v.idx, tipId(l)), s.labelPt, ft != null ? ft : s.labelColour);
    }

    /** Tips (identity) that have no partner in any neighbouring drawn tree. */
    final Set<Node> unmatched = Collections.newSetFromMap(new IdentityHashMap<>());

    private void findUnmatched() {
        unmatched.clear();
        if (views.size() < 2) return;
        for (int k = 0; k < views.size(); k++) {
            View v = views.get(k);
            for (Node l : v.tips) {
                boolean any = false;
                for (int d = -1; d <= 1 && !any; d += 2) {
                    int j = k + d;
                    if (j < 0 || j >= views.size()) continue;
                    for (String key : keys(l))
                        if (views.get(j).byKey.containsKey(key)) { any = true; break; }
                }
                if (!any) unmatched.add(l);
            }
        }
    }

    /** Text boxes, panel letters and arrows placed by hand. */
    private void freeItems() {
        for (Settings.Free f : s.free) {
            Style st = st(Style.Part.FREE, -1, f.id);
            if (f.kind == Settings.Free.Kind.TEXT) {
                TS t = ts(st, s.annotationPt + 1, s.inkColour);
                Rectangle2D b = draw(runs(f.text.isEmpty() ? " " : f.text, Font.PLAIN), f.x, f.y, t, -1);
                pick(Style.Part.FREE, -1, null, f.id, b != null ? b : new Rectangle2D.Double(f.x, f.y - 6, 8, 8), "Text: " + Taxa.plain(f.text), f);
            } else {
                Color c = st != null && st.colour != null ? st.colour : s.inkColour;
                double w = st != null && !Double.isNaN(st.width) ? st.width : 0.9;
                double len = Math.hypot(f.x2 - f.x, f.y2 - f.y);
                if (st == null || !st.hidden) {
                    if (len > 0.1) {
                        double ux = (f.x2 - f.x) / len, uy = (f.y2 - f.y) / len, head = Math.max(4, w * 4.5);
                        double bx = f.x2 - ux * head, by = f.y2 - uy * head;
                        dl.line(f.x, f.y, bx, by, c, w, Painter.CAP_BUTT, st != null && Boolean.TRUE.equals(st.dashed) ? DASH : null);
                        Path2D.Double tri = new Path2D.Double();
                        tri.moveTo(f.x2, f.y2);
                        tri.lineTo(bx - uy * head * 0.42, by + ux * head * 0.42);
                        tri.lineTo(bx + uy * head * 0.42, by - ux * head * 0.42);
                        tri.closePath();
                        dl.shape(tri, null, 0, Painter.CAP_BUTT, c);
                    }
                }
                pick(Style.Part.FREE, -1, null, f.id, around(f.x, f.y, f.x2, f.y2, Math.max(5, w + 3)), "Arrow", f);
            }
        }
    }

    static String annId(Settings.Annotation an) {
        return an.type.name() + ":" + an.taxa;
    }

    private static String annWhat(Settings.Annotation an) {
        if (an.type == Settings.AnnType.CLADE_SHADE) return "Clade shading" + (an.legend.isBlank() ? "" : ": " + Taxa.plain(an.legend));
        return (an.type == Settings.AnnType.CLADE_LABEL ? "Clade label" : an.text.isBlank() ? "Branch highlight" : "Branch label")
                + (an.text.isBlank() ? "" : ": " + Taxa.plain(an.text));
    }

    private void pick(Style.Part part, int tree, Node node, String id, Shape area, String what, Object ref) {
        if (area != null) picks.add(new Pick(part, tree, node, id, area, what, ref));
    }

    private static Shape around(double x1, double y1, double x2, double y2, double tol) {
        java.awt.geom.Line2D.Double ln = new java.awt.geom.Line2D.Double(x1, y1, x2, y2);
        return new BasicStroke((float) tol, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(ln);
    }

    private static Shape disc(double x, double y, double r) {
        return new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
    }

    static final float[] DASH = {3f, 2f};

    private static final Pattern BINOMIAL = Pattern.compile("^([A-Z][a-z]*\\.?\\s+[a-z][a-z-]+)(.*)$");

    /** Split *italic* and **bold** markup into runs; optionally italicise a leading binomial. */
    List<Run> runs(String text, int base) {
        if (text == null) text = "";
        if (s.autoItalic && !text.contains("*")) {
            Matcher m = BINOMIAL.matcher(text);
            if (m.matches()) text = "*" + m.group(1) + "*" + m.group(2);
        }
        List<Run> out = new ArrayList<>();
        boolean it = false, bd = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '*') {
                if (cur.length() > 0) out.add(new Run(cur.toString(), style(base, it, bd)));
                cur.setLength(0);
                if (i + 1 < text.length() && text.charAt(i + 1) == '*') {
                    bd = !bd;
                    i++;
                } else it = !it;
            } else cur.append(c);
        }
        if (cur.length() > 0) out.add(new Run(cur.toString(), style(base, it, bd)));
        return out;
    }

    private static int style(int base, boolean it, boolean bd) {
        int st = base;
        if (it) st ^= Font.ITALIC;
        if (bd) st |= Font.BOLD;
        return st;
    }

    double width(List<Run> rs, double size) {
        double w = 0;
        for (Run r : rs) w += Painter.Fonts.width(r.text(), font(r.style(), size));
        return w;
    }

    /** Draw rich text with its baseline at y. */
    void rich(List<Run> rs, double x, double y, double size, Color c, int ha) {
        double w = width(rs, size);
        double cx = x - w * (ha + 1) / 2.0;
        for (Run r : rs) {
            Font f = font(r.style(), size);
            dl.text(r.text(), cx, y, f, c, -1);
            cx += Painter.Fonts.width(r.text(), f);
        }
    }

    private int labelStyle(Node leaf) {
        return (highlighted(leaf) ? Font.BOLD : Font.PLAIN) | (s.italicLabels ? Font.ITALIC : 0);
    }

    private List<Run> label(Node leaf) {
        return runs(display(leaf), labelStyle(leaf));
    }

    private Taxa.Info info(Node leaf) {
        return ses.info.get(leaf);
    }

    private String display(Node leaf) {
        Taxa.Info i = info(leaf);
        return i != null ? i.display : String.valueOf(leaf.label);
    }

    private boolean highlighted(Node leaf) {
        Taxa.Info i = info(leaf);
        return i != null && i.highlighted;
    }

    private Set<String> keys(Node leaf) {
        Taxa.Info i = info(leaf);
        return i != null ? i.match : Set.of();
    }

    private boolean emphasised(Node leaf) {
        if (emphasis.isEmpty()) return false;
        for (String k : keys(leaf)) if (emphasis.contains(k)) return true;
        return false;
    }

    private Color groupColour(Node leaf) {
        Taxa.Info i = info(leaf);
        Settings.GroupStyle g = i == null ? null : s.group(i.group);
        return g == null ? GREY : g.colour;
    }

    /** Tips under a clade shading, which replaces their group band. */
    private final Set<Node> cladeShaded = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

    private Color shadeColour(Node leaf) {
        if (cladeShaded.contains(leaf)) return null;
        Taxa.Info i = info(leaf);
        Settings.GroupStyle g = i == null ? null : s.group(i.group);
        return g == null ? null : g.shade;
    }

    static Color alpha(Color c, double a) {
        int al = (int) Math.round(Math.max(0, Math.min(1, a)) * c.getAlpha());
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), al);
    }

    private static Color mix(Color a, Color b, double t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }

    // ------------------------------------------------------------------ data columns

    private void parseColumns() {
        cols.clear();
        if (s.dataColumns == null || s.dataColumns.isBlank()) return;
        Font hf = font(Font.BOLD, Math.max(4, s.annotationPt - 0.5));
        Font vf = font(Font.PLAIN, s.labelPt);
        for (String part : s.dataColumns.split("[;,]")) {
            String p = part.strip();
            if (p.isEmpty()) continue;
            boolean heat = false;
            String name = p;
            int c = p.lastIndexOf(':');
            if (c > 0) {
                heat = p.substring(c + 1).strip().equalsIgnoreCase("heat");
                name = p.substring(0, c).strip();
            }
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            double w = Painter.Fonts.width(name, hf);
            for (Taxa.Info in : ses.allTaxa.values()) {
                String v = in.data.get(name);
                if (v == null) continue;
                if (heat) {
                    try {
                        double d = Double.parseDouble(v);
                        min = Math.min(min, d);
                        max = Math.max(max, d);
                    } catch (NumberFormatException ignored) {
                        // not numeric
                    }
                } else w = Math.max(w, Painter.Fonts.width(v, vf));
            }
            if (heat) w = Math.max(w, s.rowHeightMm * MM * 0.9);
            cols.add(new Col(name, heat, min, max, w));
        }
    }

    private double dataWidth() {
        if (cols.isEmpty()) return 0;
        double w = 0;
        for (Col c : cols) w += c.width() + 4;
        return w + 2;
    }

    // ------------------------------------------------------------------ render

    Painter.DisplayList render() {
        parseColumns();
        for (int i : ses.drawn()) {
            View v = new View();
            v.idx = i;
            v.tree = ses.work[i];
            v.ts = s.trees[i];
            v.tips = v.tree.leaves();
            v.data = v.ts.showData && !cols.isEmpty();
            for (Node l : v.tips) {
                for (String k : keys(l)) v.byKey.computeIfAbsent(k, x -> new ArrayList<>()).add(l);
                v.labelW = Math.max(v.labelW, width(label(l), tipTS(v, l)));
                v.rows += l.wedge != null ? Math.max(1, v.ts.wedgeRows) : 1;
            }
            v.dataW = v.data ? dataWidth() : 0;
            v.blockW = v.labelW + v.dataW;
            views.add(v);
            viewOf.put(i, v);
        }
        if (views.isEmpty()) return dl;
        int nt = views.size();
        double row = s.rowHeightMm * MM, margin = s.marginMm * MM;
        double gapTL = s.tipLabelGapMm * MM, pad = 4.3, through = 14; // room between a middle tree's root and the next connectors
        double nRows = 0;
        for (View v : views) nRows = Math.max(nRows, v.rows);

        // ---------------- vertical layout ----------------
        boolean anySub = false, anyData = false, anyAxis = false;
        for (View v : views) {
            anySub |= !ses.subtitle(v.idx).isBlank();
            anyData |= v.data;
            anyAxis |= v.ts.scaleBar && (v.ts.timeTree || (v.ts.phylogram && v.tree.hasBranchLengths()));
        }
        double titleH = s.showTitles ? s.titlePt * 1.35 : 0;
        double subH = s.showTitles && s.showSubtitles && anySub ? s.subtitlePt * 1.5 : 0;
        double top = margin + titleH + subH + (titleH + subH > 0 ? 7 : 0) + (anyData ? s.annotationPt * 1.6 : 0);

        // ---------------- horizontal layout ----------------
        views.get(0).dir = 1;
        if (nt >= 2) views.get(nt - 1).dir = -1;
        for (int k = 1; k + 1 < nt; k++) {
            views.get(k).dir = s.middleFacesLeft ? -1 : 1;
            views.get(k).through = true;
        }
        double[] tw = new double[nt];
        for (int k = 0; k < nt; k++) tw[k] = views.get(k).ts.treeWidthMm * MM;
        double base = tw[0] + gapTL + views.get(0).blockW + pad;
        int nConn = nt - 1;
        for (int k = 1; k < nt; k++) base += pad + views.get(k).blockW + gapTL + tw[k] + (k + 1 < nt ? through : 0);
        double cw = s.connectorWidthMm * MM;
        if (s.figureWidthMm > 0 && nConn > 0) {
            // fit the requested width: connectors first, then the trees themselves (down to three quarters of their width,
            // at least 15 mm, so labels inside a tree keep their room); what still does not fit is scaled down as a whole at export
            double avail = s.figureWidthMm * MM - 2 * Exporter.PAD, minCw = 14;
            double excess = base + nConn * minCw - avail;
            if (excess > 0) {
                double canCut = 0;
                double[] floor = new double[nt];
                for (int k = 0; k < nt; k++) {
                    floor[k] = Math.min(tw[k], Math.max(15 * MM, tw[k] * 0.75));
                    canCut += tw[k] - floor[k];
                }
                double cut = Math.min(excess, canCut);
                if (canCut > 0)
                    for (int k = 0; k < nt; k++) {
                        double d = cut * (tw[k] - floor[k]) / canCut;
                        tw[k] -= d;
                        base -= d;
                    }
            }
            cw = Math.max(minCw, (avail - base) / nConn);
        }

        double x = margin;
        View a = views.get(0);
        a.rootX = x;
        a.tipX = x + tw[0];
        a.colRight = a.tipX + gapTL + a.blockW + pad;
        View prev = a;
        for (int k = 1; k < nt; k++) {
            View b = views.get(k);
            boolean last = k == nt - 1;
            x = prev.colRight + cw;
            b.colLeft = x;
            if (b.dir == -1) {
                b.tipX = x + pad + b.blockW + gapTL;
                b.rootX = b.tipX + tw[k];
                b.colRight = last ? Double.NaN : b.rootX + through;
            } else {
                b.rootX = x + through;
                b.tipX = b.rootX + tw[k];
                b.colRight = b.tipX + gapTL + b.blockW + pad;
            }
            prev = b;
        }
        for (View v : views) place(v, top, row, nRows);
        findUnmatched();

        // ---------------- annotations resolved per tree ----------------
        Map<View, Map<Node, Color>> cladeColours = new HashMap<>();
        List<Object[]> branchAnn = new ArrayList<>(), labelAnn = new ArrayList<>(), shadeAnn = new ArrayList<>();
        for (Settings.Annotation an : allAnnotations()) {
            View v = viewOf.get(an.tree);
            if (v == null) continue;
            Node nd = findClade(v, an.taxa, an.type == Settings.AnnType.BRANCH);
            if (nd == null) continue;
            switch (an.type) {
                case BRANCH -> branchAnn.add(new Object[]{v, nd, an});
                case CLADE_LABEL -> labelAnn.add(new Object[]{v, nd, an});
                case CLADE_SHADE -> shadeAnn.add(new Object[]{v, nd, an});
                case CLADE_COLOUR -> {
                    Map<Node, Color> m = cladeColours.computeIfAbsent(v, k -> new IdentityHashMap<>());
                    for (Node d : nd.preorder()) m.put(d, an.colour);
                }
            }
        }

        // ---------------- 1. shading and search marks ----------------
        dl.begin("Shading");
        // each tip takes the shading of the smallest shaded clade that holds it (the later one on a tie)
        Map<Node, Object[]> shadeOwner = new IdentityHashMap<>();
        for (Object[] o : shadeAnn) {
            Node nd = (Node) o[1];
            for (Node l : nd.isLeaf() ? List.of(nd) : nd.leaves()) {
                Object[] cur = shadeOwner.get(l);
                if (cur == null || ((Node) cur[1]).leafCount() >= nd.leafCount()) shadeOwner.put(l, o);
            }
        }
        cladeShaded.clear();
        cladeShaded.addAll(shadeOwner.keySet());
        if (s.shading) for (View v : views) shade(v, top, row);
        for (Object[] o : shadeAnn) cladeShade((View) o[0], (Node) o[1], (Settings.Annotation) o[2], o, shadeOwner);
        for (View v : views)
            for (Node l : v.tips)
                if (emphasised(l)) {
                    double[] sp = v.span.get(l);
                    double xa = v.dir == 1 ? v.tipX - 3 : v.tipX - gapTL - v.blockW - 3;
                    dl.rect(xa, sp[0] + 0.6, v.blockW + gapTL + 6, sp[1] - sp[0] - 1.2, MARK);
                }

        dl.end();
        // ---------------- 2. leaders, axes and age bars ----------------
        dl.begin("Leaders and axes");
        Color leadC = s.leaderColour;
        double lw = s.leaderWidthPt;
        float[] dash = s.leaderDotted ? new float[]{(float) lw, (float) (1.5 * lw)} : null;
        double lead = 2.2;
        for (View v : views) {
            for (Node l : v.tips) {
                double y = v.Y.get(l);
                if (s.leaders) {
                    if (v.dir == 1 && !Double.isNaN(v.colRight)) {
                        double from = (v.data ? v.tipX + gapTL + v.blockW : v.labelEnd.get(l)) + lead;
                        if (v.colRight > from) dl.line(from, y, v.colRight, y, leadC, lw, Painter.CAP_BUTT, dash);
                    }
                    if (v.dir == -1 && !Double.isNaN(v.colLeft)) {
                        double to = (v.data ? v.tipX - gapTL - v.blockW : v.labelStart.get(l)) - lead;
                        if (to > v.colLeft) dl.line(v.colLeft, y, to, y, leadC, lw, Painter.CAP_BUTT, dash);
                    }
                }
                if (v.through && s.throughLeaders) {
                    double lx = v.X.get(l);
                    if (v.dir == -1) dl.line(lx + 2, y, v.colRight, y, leadC, lw, Painter.CAP_BUTT, dash);
                    else dl.line(v.colLeft, y, lx - 2, y, leadC, lw, Painter.CAP_BUTT, dash);
                }
                double tipEnd = l.wedge != null ? v.baseX.get(l) : v.X.get(l);
                if (Math.abs(tipEnd - v.tipX) > 2 && s.alignLabels)
                    dl.line(tipEnd + v.dir * 2, y, v.tipX - v.dir * 1, y, leadC, lw, Painter.CAP_BUTT, dash);
            }
            if (v.ts.timeTree && v.ts.showHpd) hpd(v);
        }
        double axisY = top + nRows * row + 4;
        for (View v : views) if (v.ts.scaleBar) axis(v, axisY);

        dl.end();
        // ---------------- 3. connectors ----------------
        dl.begin("Connectors");
        List<Runnable> strong = new ArrayList<>();
        boolean linkStyled = any(Style.Part.LINK);
        for (int k = 0; k + 1 < nt; k++) {
            View L = views.get(k), R = views.get(k + 1);
            Set<String> moving = ses.moving[k];
            double x1 = L.colRight, x2 = R.colLeft;
            for (Node l : L.tips) {
                Map<Node, int[]> partners = new LinkedHashMap<>();
                boolean[] moves = new boolean[1];
                for (String key : keys(l)) {
                    List<Node> rs = R.byKey.get(key);
                    if (rs == null) continue;
                    for (Node r : rs) partners.computeIfAbsent(r, z -> new int[2])[0]++;
                    if (moving.contains(key)) moves[0] = true;
                }
                for (Map.Entry<Node, int[]> e : partners.entrySet()) {
                    Node r = e.getKey();
                    int w = e.getValue()[0];
                    boolean mv = false;
                    for (String key : keys(r)) if (moving.contains(key) && keys(l).contains(key)) mv = true;
                    double y1 = L.Y.get(l), y2 = R.Y.get(r);
                    boolean hl = (highlighted(l) && l.wedge == null) || (highlighted(r) && r.wedge == null);
                    boolean em = emphasised(l) || emphasised(r);
                    Color linkC = linkColour(k, l, r);
                    Color base0 = linkC != null ? linkC : switch (s.connectorColourMode) {
                        case GROUP, PACO, PARAFIT -> groupColour(l);
                        case SINGLE -> s.connectorColour;
                        case MOVING -> mv ? groupColour(l) : s.staticColour;
                    };
                    double al = hl || em ? s.highlightAlpha : s.connectorAlpha;
                    if (s.connectorColourMode == Settings.ColourMode.MOVING && !mv && !hl) al = Math.min(1, s.connectorAlpha + 0.2);
                    if (s.dimStraight && !hl && Math.abs(y1 - y2) < 0.01) al *= 0.45;
                    if (!emphasis.isEmpty() && !em) al *= 0.3;
                    double width = (hl || em ? s.highlightWidthPt : s.connectorWidthPt) * (1 + s.bundleScale * (Math.sqrt(w) - 1));
                    String lid = Style.clade(l) + ">" + Style.clade(r);
                    Style ls = linkStyled ? st(Style.Part.LINK, L.idx, lid) : null;
                    if (ls != null && ls.colour != null) base0 = ls.colour;
                    if (ls != null && !Double.isNaN(ls.width)) width = ls.width;
                    Color c = alpha(base0, al);
                    Path2D p = connector(x1, y1, x2, y2);
                    pick(Style.Part.LINK, L.idx, l, lid, new BasicStroke((float) Math.max(width, 3.5)).createStrokedShape(p),
                            "Connector " + Taxa.plain(display(l)) + " \u2192 " + Taxa.plain(display(r)), r);
                    if (ls != null && ls.hidden) continue;
                    float[] dsh = ls != null && Boolean.TRUE.equals(ls.dashed) ? DASH : null;
                    final double fw = width;
                    Runnable draw = () -> {
                        if (dsh == null) dl.shape(p, c, fw, Painter.CAP_ROUND, null);
                        else dl.shape(new BasicStroke((float) fw, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, dsh, 0f).createStrokedShape(p), null, 0, Painter.CAP_BUTT, c);
                    };
                    if (hl || em || (s.connectorColourMode == Settings.ColourMode.MOVING && mv)) strong.add(draw);
                    else draw.run();
                }
            }
        }
        strong.forEach(Runnable::run);

        dl.end();
        // ---------------- 4. branches and triangles ----------------
        dl.begin("Branches");
        for (View v : views) branches(v, cladeColours.getOrDefault(v, Map.of()));

        dl.end();
        // ---------------- 5. conflict colours and branch highlights ----------------
        dl.begin("Highlights");
        if (s.conflictMap) {
            for (View v : views)
                for (Node nd : v.tree.root.preorder()) {
                    Compare.Kind kd = ses.conflicts.get(nd);
                    if (kd == null || nd.parent == null) continue;
                    if (kd == Compare.Kind.UNRESOLVED && !s.showUnresolved) continue;
                    Color c = kd == Compare.Kind.HARD ? s.hardColour : kd == Compare.Kind.SOFT ? s.softColour : s.unresolvedColour;
                    dl.line(v.X.get(nd), v.Y.get(nd), v.X.get(nd.parent), v.Y.get(nd), c, s.conflictWidthPt, Painter.CAP_BUTT, null);
                }
        }
        List<Runnable> late = new ArrayList<>(); // side labels go on top of the dots
        for (Object[] o : branchAnn) {
            View v = (View) o[0];
            Node nd = (Node) o[1];
            Settings.Annotation an = (Settings.Annotation) o[2];
            if (nd.parent == null) continue;
            Style as = st(Style.Part.ANNOTATION, v.idx, annId(an));
            if (as != null && as.hidden) continue;
            Color col = as != null && as.colour != null ? as.colour : an.colour;
            double lw0 = as != null && !Double.isNaN(as.width) ? as.width : an.widthPt;
            double x1 = v.X.get(nd), x0 = v.X.get(nd.parent), y = v.Y.get(nd);
            dl.line(x1, y, x0, y, col, lw0, Painter.CAP_BUTT, as != null && Boolean.TRUE.equals(as.dashed) ? DASH : null);
            pick(Style.Part.ANNOTATION, v.idx, nd, annId(an), around(x0, y, x1, y, Math.max(4, lw0 + 1.5)), annWhat(an), an);
            String text = as != null && as.text != null ? as.text : an.text;
            if (text.isBlank()) continue;
            TS t = ts(as, s.annotationPt, col);
            Font annF = font(t.family(), Font.PLAIN, t.size());
            int dirRoot = -v.dir;
            List<Run> rs = runs(text, Font.PLAIN);
            double w = width(rs, t);
            if (Math.abs(x0 - x1) > w + 1.44) {
                double by = y + lw0 / 2 + 1.4 + Painter.Fonts.ascent(annF) * 0.95;
                double cx = (x0 + x1) / 2 + dirRoot * 1.44 + Style.offX(as), cy = by + Style.offY(as);
                if (v.through) { // dotted leaders run through a middle tree: back the text so it stays legible
                    double asc = Painter.Fonts.ascent(annF);
                    late.add(() -> {
                        dl.rect(cx - w / 2 - 0.8, cy - asc * 0.85, w + 1.6, asc * 0.85 + Painter.Fonts.descent(annF) + 0.4, Color.WHITE);
                        pick(Style.Part.ANNOTATION, v.idx, nd, annId(an), draw(rs, cx, cy, t, 0), annWhat(an), an);
                    });
                } else pick(Style.Part.ANNOTATION, v.idx, nd, annId(an), draw(rs, cx, cy, t, 0), annWhat(an), an);
            } else {
                // beside the parent node the text can cross vertical branches: give it a light backing
                double tx = x0 + dirRoot * 2.9 + Style.offX(as), asc = Painter.Fonts.ascent(annF), bl = Painter.Fonts.centreBaseline(annF, y) + Style.offY(as);
                double bx = dirRoot > 0 ? tx - 0.8 : tx - w - 0.8;
                int ha = dirRoot > 0 ? -1 : 1;
                double hgt = asc * 0.85 + Painter.Fonts.descent(annF) + 0.4;
                late.add(() -> {
                    dl.rect(bx, bl - asc * 0.85, w + 1.6, hgt, Color.WHITE);
                    pick(Style.Part.ANNOTATION, v.idx, nd, annId(an), draw(rs, tx, bl, t, ha), annWhat(an), an);
                });
            }
        }

        dl.end();
        // ---------------- 6. dots ----------------
        dl.begin("Nodes and dots");
        Color ink = s.inkColour;
        boolean nodeStyled = any(Style.Part.NODE), supStyled = any(Style.Part.SUPPORT);
        for (View v : views) {
            for (Node nd : v.tree.internalNodes()) {
                double nx = v.X.get(nd), ny = v.Y.get(nd);
                String id = nodeStyled || supStyled ? Style.clade(nd) : null;
                Style ns = nodeStyled ? st(Style.Part.NODE, v.idx, id) : null;
                boolean hasDot = v.ts.supportDisplay == Settings.SupportDisplay.DOTS && nd != v.tree.root && !Double.isNaN(nd.support)
                        && nd.support >= ses.stats[v.idx].weak;
                double r = (ns != null && !Double.isNaN(ns.size) ? ns.size : s.supportDotPt) / 2;
                if (ns != null && ns.colour != null && !hasDot && !ns.hidden) {
                    dl.circle(nx, ny, r, ns.colour, ns.colour, 0.7); // a marked node without a support dot
                } else if (hasDot && (ns == null || !ns.hidden)) {
                    boolean isStrong = nd.support >= ses.stats[v.idx].strong;
                    Color c = ns != null && ns.colour != null ? ns.colour : ink;
                    dl.circle(nx, ny, r, isStrong ? c : Color.WHITE, c, ns != null && !Double.isNaN(ns.width) ? ns.width : 0.7);
                }
                String sup = Double.isNaN(nd.support) ? "" : " (support " + (!ses.stats[v.idx].percent ? String.format(Locale.ROOT, "%.2f", nd.support) : String.valueOf(Math.round(nd.support))) + ")";
                pick(Style.Part.NODE, v.idx, nd, id != null ? id : Style.clade(nd), disc(nx, ny, Math.max(r, 2.6) + 0.8),
                        "Node of " + nd.leafCount() + " tips" + sup, null);
                if (v.ts.supportDisplay == Settings.SupportDisplay.VALUES && nd != v.tree.root && !Double.isNaN(nd.support)) {
                    TS t = ts(supStyled ? st(Style.Part.SUPPORT, v.idx, id) : null, Math.max(4, s.annotationPt - 0.5), s.subtitleColour);
                    Style ss = supStyled ? st(Style.Part.SUPPORT, v.idx, id) : null;
                    String txt = ss != null && ss.text != null ? ss.text
                            : !ses.stats[v.idx].percent ? String.format(Locale.ROOT, "%.2f", nd.support) : String.valueOf(Math.round(nd.support));
                    Rectangle2D b = draw(runs(txt, Font.PLAIN), nx - v.dir * 1.5, ny - 1.6, t, v.dir == 1 ? 1 : -1);
                    pick(Style.Part.SUPPORT, v.idx, nd, Style.clade(nd), b, "Support value " + txt, null);
                }
            }
        }
        if (s.tipDots) {
            boolean dotStyled = any(Style.Part.DOT);
            for (View v : views)
                for (Node l : v.tips) {
                    if (l.wedge != null) continue;
                    Style ds = dotStyled ? st(Style.Part.DOT, v.idx, tipId(l)) : null;
                    double r = (ds != null && !Double.isNaN(ds.size) ? ds.size : s.tipDotPt) / 2;
                    if (ds == null || !ds.hidden) dl.circle(v.X.get(l), v.Y.get(l), r, ds != null && ds.colour != null ? ds.colour : groupColour(l), null, 0);
                    pick(Style.Part.DOT, v.idx, l, tipId(l), disc(v.X.get(l), v.Y.get(l), Math.max(r, 2.2) + 0.6), "Tip dot of " + Taxa.plain(display(l)), info(l));
                }
        }

        eventMarkers();
        late.forEach(Runnable::run);

        dl.end();
        // ---------------- 7. text ----------------
        dl.begin("Text");
        Font probe = font(Font.PLAIN, s.labelPt);
        for (View v : views) {
            for (Node l : v.tips) {
                TS t = tipTS(v, l);
                double y = Painter.Fonts.centreBaseline(font(t.family(), Font.PLAIN, t.size()), v.Y.get(l));
                List<Run> rs = label(l);
                Rectangle2D b = v.dir == 1 ? draw(rs, v.tipX + gapTL, y, t, -1) : draw(rs, v.tipX - gapTL, y, t, 1);
                if (b == null) b = new Rectangle2D.Double(v.labelStart.get(l) - 2, v.Y.get(l) - 2, 4, 4);
                pick(Style.Part.TIP, v.idx, l, tipId(l), b, "Tip label: " + Taxa.plain(display(l)), info(l));
            }
            if (v.data) dataCells(v, top, gapTL);
        }
        for (Object[] o : labelAnn) {
            View v = (View) o[0];
            Node nd = (Node) o[1];
            Settings.Annotation an = (Settings.Annotation) o[2];
            Style as = st(Style.Part.ANNOTATION, v.idx, annId(an));
            TS t = ts(as, s.annotationPt, an.colour);
            Font labF = font(t.family(), Font.BOLD, t.size());
            int dirRoot = -v.dir;
            double bx = v.X.get(nd) + dirRoot * 4.3 + Style.offX(as), by = v.Y.get(nd) - 3.6 - Painter.Fonts.descent(labF) + Style.offY(as);
            String text = as != null && as.text != null ? as.text : an.text;
            Rectangle2D b = draw(runs(text, Font.BOLD), bx, by, t, dirRoot > 0 ? -1 : 1);
            pick(Style.Part.ANNOTATION, v.idx, nd, annId(an), b, annWhat(an), an);
        }
        titles(margin);
        double legendTop = top + nRows * row + 14.4 + (anyAxis ? 20 : 0);
        if (s.showLegend) legend(legendTop, margin);

        // hits and selection
        for (View v : views) {
            for (Node nd : v.tree.root.preorder()) {
                Rectangle2D lab = null;
                if (nd.isLeaf()) {
                    double[] sp = v.span.get(nd);
                    lab = new Rectangle2D.Double(Math.min(v.labelStart.get(nd), v.labelEnd.get(nd)), sp[0],
                            Math.abs(v.labelEnd.get(nd) - v.labelStart.get(nd)), sp[1] - sp[0]);
                }
                hits.add(new Hit(v.idx, nd, v.X.get(nd), v.Y.get(nd), lab));
            }
        }
        if (selected != null) {
            for (View v : views) {
                Double sx = v.X.get(selected);
                if (sx == null) continue;
                dl.circle(sx, v.Y.get(selected), 5, new Color(255, 140, 0, 50), new Color(255, 140, 0), 1.2);
                if (!selected.isLeaf()) {
                    List<Node> lv = selected.leaves();
                    double y0 = v.span.get(lv.get(0))[0], y1 = v.span.get(lv.get(lv.size() - 1))[1];
                    double xa = Math.min(sx, v.tipX), xb = Math.max(sx, v.tipX);
                    dl.rect(xa - 2, y0, xb - xa + 4, y1 - y0, new Color(255, 140, 0, 28));
                }
            }
        }
        dl.end();
        dl.begin("Text boxes and arrows");
        freeItems();
        dl.end();
        return dl;
    }

    // ------------------------------------------------------------------ geometry

    private void place(View v, double top, double row, double nRows) {
        double cum = 0;
        if (v.rows > 0 && v.rows < nRows) {
            if (s.shorterTrees == Settings.VAlign.CENTRE) top += (nRows - v.rows) / 2 * row;
            else if (s.shorterTrees == Settings.VAlign.STRETCH) row *= nRows / v.rows;
        }
        for (Node l : v.tips) {
            double h = l.wedge != null ? Math.max(1, v.ts.wedgeRows) : 1;
            double y0 = top + cum * row, y1 = top + (cum + h) * row;
            v.span.put(l, new double[]{y0, y1});
            v.Y.put(l, (y0 + y1) / 2);
            cum += h;
        }
        List<Node> post = v.tree.root.postorder();
        for (Node nd : post) {
            if (nd.isLeaf()) continue;
            v.Y.put(nd, (v.Y.get(nd.children.get(0)) + v.Y.get(nd.children.get(nd.children.size() - 1))) / 2);
        }
        boolean lengths = v.tree.hasBranchLengths();
        Map<Node, Double> depth = new IdentityHashMap<>();
        double maxD = 0;
        for (Node nd : v.tree.root.preorder()) {
            double dd = nd.parent == null ? 0 : depth.get(nd.parent) + (Double.isNaN(nd.length) ? 0 : Math.max(0, nd.length));
            depth.put(nd, dd);
            maxD = Math.max(maxD, dd + (nd.wedge != null ? nd.wedgeLength : 0));
        }
        v.maxDepth = maxD;
        if (v.ts.timeTree && (lengths || hasHeights(v))) {
            boolean heights = hasHeights(v);
            for (Node nd : v.tree.root.preorder()) {
                double ag = Double.NaN;
                if (heights) {
                    double[] h = NewickIO.numbers(nd.attr(v.ts.heightKey));
                    if (h.length > 0) ag = h[0];
                }
                if (Double.isNaN(ag)) ag = maxD - depth.get(nd) - (nd.wedge != null ? 0 : 0);
                v.age.put(nd, Math.max(0, ag));
            }
            double rootAge = v.age.get(v.tree.root);
            for (Node nd : v.tree.root.preorder()) {
                rootAge = Math.max(rootAge, v.age.get(nd));
                if (v.ts.showHpd) for (double h : NewickIO.numbers(nd.attr(v.ts.hpdKey))) rootAge = Math.max(rootAge, h);
            }
            v.ageRoot = rootAge <= 0 ? 1 : rootAge;
            for (Node nd : v.tree.root.preorder()) {
                v.X.put(nd, ageX(v, v.age.get(nd)));
                if (nd.wedge != null) v.baseX.put(nd, ageX(v, Math.max(0, v.age.get(nd) - nd.wedgeLength)));
            }
            v.unitsPerPt = v.ageRoot / Math.abs(v.tipX - v.rootX);
        } else if (v.ts.phylogram && lengths && maxD > 0) {
            for (Node nd : v.tree.root.preorder()) {
                v.X.put(nd, v.rootX + (v.tipX - v.rootX) * depth.get(nd) / maxD);
                if (nd.wedge != null) v.baseX.put(nd, v.rootX + (v.tipX - v.rootX) * (depth.get(nd) + nd.wedgeLength) / maxD);
            }
            v.unitsPerPt = maxD / Math.abs(v.tipX - v.rootX);
        } else {
            Map<Node, Integer> h = new IdentityHashMap<>();
            for (Node nd : post) {
                int hh = nd.wedge != null ? Math.max(1, nd.wedgeDepth) : 0;
                for (Node c : nd.children) hh = Math.max(hh, h.get(c) + 1);
                h.put(nd, hh);
            }
            double hr = Math.max(1, h.get(v.tree.root));
            for (Node nd : post) {
                v.X.put(nd, v.tipX + (v.rootX - v.tipX) * h.get(nd) / hr);
                if (nd.wedge != null) v.baseX.put(nd, v.tipX);
            }
        }
        double gapTL = s.tipLabelGapMm * MM;
        for (Node l : v.tips) {
            double w = width(label(l), tipTS(v, l));
            double lx = s.alignLabels ? v.tipX : (l.wedge != null ? v.baseX.get(l) : v.X.get(l));
            if (v.dir == 1) {
                v.labelStart.put(l, lx + gapTL);
                v.labelEnd.put(l, lx + gapTL + w);
            } else {
                v.labelEnd.put(l, lx - gapTL);
                v.labelStart.put(l, lx - gapTL - w);
            }
        }
    }

    private static boolean hasHeights(View v) {
        for (Node n : v.tree.root.preorder()) if (NewickIO.numbers(n.attr(v.ts.heightKey)).length > 0) return true;
        return false;
    }

    private static double ageX(View v, double age) {
        return v.tipX + (v.rootX - v.tipX) * age / v.ageRoot;
    }

    private Path2D connector(double x1, double y1, double x2, double y2) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x1, y1);
        double dx = x2 - x1;
        switch (s.connectorStyle) {
            case STRAIGHT -> p.lineTo(x2, y2);
            case ELBOW -> {
                double e = dx * Math.max(0.02, Math.min(0.45, (1 - s.curvature) * 0.3));
                p.lineTo(x1 + e, y1);
                p.lineTo(x2 - e, y2);
                p.lineTo(x2, y2);
            }
            default -> {
                double k = Math.max(0, Math.min(1, s.curvature));
                p.curveTo(x1 + k * dx, y1, x2 - k * dx, y2, x2, y2);
            }
        }
        return p;
    }

    /** Whether any element of this kind has formatting set by clicking. */
    boolean any(Style.Part p) {
        String pre = p.key() + "|";
        for (String k : s.styles.keySet()) if (k.startsWith(pre)) return true;
        return false;
    }

    private void branches(View v, Map<Node, Color> colours) {
        Color ink = s.inkColour;
        double w = s.branchWidthPt;
        boolean styled = any(Style.Part.BRANCH);
        Map<Node, Style> eff = new IdentityHashMap<>(), down = new IdentityHashMap<>();
        Map<Node, String> ids = new IdentityHashMap<>();
        for (Node nd : v.tree.root.preorder()) {
            String id = Style.clade(nd);
            ids.put(nd, id);
            if (!styled) continue;
            Style own = st(Style.Part.BRANCH, v.idx, id);
            Style up = nd.parent == null ? null : down.get(nd.parent);
            Style e = own != null ? own.over(up) : up;
            eff.put(nd, e);
            down.put(nd, own != null && own.clade ? e : up);
        }
        for (Node nd : v.tree.root.preorder()) {
            Style e = eff.get(nd);
            if (nd.wedge != null) {
                double[] sp = v.span.get(nd);
                double ax = v.X.get(nd), bx = v.baseX.get(nd), y = v.Y.get(nd);
                double inset = Math.min(0.25 * (sp[1] - sp[0]), 2.2);
                Path2D.Double tri = new Path2D.Double();
                tri.moveTo(ax, y);
                tri.lineTo(bx, sp[0] + inset);
                tri.lineTo(bx, sp[1] - inset);
                tri.closePath();
                if (e == null || !e.hidden) {
                    Color c = e != null && e.colour != null ? e.colour : colours.getOrDefault(nd, ink);
                    dl.shape(tri, c, (e != null && !Double.isNaN(e.width) ? e.width : w) * 0.8, Painter.CAP_ROUND, alpha(groupColour(nd), 0.35));
                }
                pick(Style.Part.BRANCH, v.idx, nd, ids.get(nd), tri, "Triangle of " + nd.wedge.size() + " tips", null);
                continue;
            }
            if (nd.isLeaf()) continue;
            double nx = v.X.get(nd);
            double y0 = Double.POSITIVE_INFINITY, y1 = Double.NEGATIVE_INFINITY;
            for (Node c : nd.children) {
                double cy = v.Y.get(c);
                y0 = Math.min(y0, cy);
                y1 = Math.max(y1, cy);
            }
            Style dv = down.get(nd);
            Color vc = dv != null && dv.colour != null ? dv.colour : colours.getOrDefault(nd, ink);
            double vw = dv != null && !Double.isNaN(dv.width) ? dv.width : w;
            dl.line(nx, y0, nx, y1, vc, vw, Painter.CAP_SQUARE, dv != null && Boolean.TRUE.equals(dv.dashed) ? DASH : null);
            for (Node c : nd.children) {
                Style ce = eff.get(c);
                double cx = v.X.get(c), cy = v.Y.get(c);
                pick(Style.Part.BRANCH, v.idx, c, ids.get(c), around(nx, cy, cx, cy, Math.max(4, w + 2)),
                        c.isLeaf() ? "Branch to " + Taxa.plain(display(c)) : "Branch to a clade of " + c.leafCount() + " tips", null);
                if (ce != null && ce.hidden) continue;
                Color ft = v.ts.figTreeColours ? Interop.figTreeColour(c) : null;
                Color hc = ce != null && ce.colour != null ? ce.colour : colours.containsKey(c) && colours.containsKey(nd) ? colours.get(c) : ft != null ? ft : ink;
                double hw = ce != null && !Double.isNaN(ce.width) ? ce.width : w;
                dl.line(nx, cy, cx, cy, hc, hw, Painter.CAP_BUTT, ce != null && Boolean.TRUE.equals(ce.dashed) ? DASH : null);
            }
        }
        double stub = s.rootStubMm * MM;
        if (stub > 0) {
            Style e = eff.get(v.tree.root);
            double rx = v.X.get(v.tree.root), ry = v.Y.get(v.tree.root);
            if (e == null || !e.hidden)
                dl.line(rx - v.dir * stub, ry, rx, ry, e != null && e.colour != null ? e.colour : ink,
                        e != null && !Double.isNaN(e.width) ? e.width : w, Painter.CAP_BUTT, null);
            pick(Style.Part.BRANCH, v.idx, v.tree.root, ids.get(v.tree.root), around(rx - v.dir * stub, ry, rx, ry, Math.max(4, w + 2)), "Root branch", null);
        }
    }

    /** Node age intervals, e.g. 95% HPD from TreeAnnotator. */
    private void hpd(View v) {
        double hgt = Math.min(3.2, s.rowHeightMm * MM * 0.45);
        for (Node nd : v.tree.internalNodes()) {
            double[] r = NewickIO.numbers(nd.attr(v.ts.hpdKey));
            if (r.length < 2) continue;
            double xa = ageX(v, r[0]), xb = ageX(v, r[1]);
            dl.rect(Math.min(xa, xb), v.Y.get(nd) - hgt / 2, Math.abs(xb - xa), hgt, HPD);
        }
    }

    /** Scale bar for phylograms, time axis for dated trees. */
    private void axis(View v, double y) {
        if (Double.isNaN(v.unitsPerPt) || v.unitsPerPt <= 0) return;
        Font f = font(Font.PLAIN, Math.max(4, s.annotationPt - 0.5));
        Color ink = s.inkColour;
        if (v.ts.timeTree) {
            double step = nice(v.ageRoot / 5);
            double x0 = ageX(v, 0), x1 = ageX(v, v.ageRoot);
            dl.line(Math.min(x0, x1), y, Math.max(x0, x1), y, ink, 0.6, Painter.CAP_BUTT, null);
            for (double t = 0; t <= v.ageRoot + 1e-9; t += step) {
                double tx = ageX(v, t);
                dl.line(tx, y, tx, y + 2.5, ink, 0.6, Painter.CAP_BUTT, null);
                dl.text(fmtNum(t, step), tx, y + 2.8 + Painter.Fonts.ascent(f), f, ink, 0);
            }
            String unit = v.ts.timeUnit == null ? "" : v.ts.timeUnit.strip();
            if (!unit.isEmpty()) {
                double ux = v.dir == 1 ? Math.max(x0, x1) + 6 : Math.min(x0, x1) - 6;
                dl.text(unit, ux, y + 2.8 + Painter.Fonts.ascent(f), f, ink, v.dir == 1 ? -1 : 1);
            }
        } else {
            double units = nice(v.maxDepth * 0.2);
            double len = units / v.unitsPerPt;
            double xs = v.dir == 1 ? v.rootX : v.rootX - len;
            dl.line(xs, y + 1, xs + len, y + 1, ink, 0.8, Painter.CAP_BUTT, null);
            dl.line(xs, y - 0.8, xs, y + 2.8, ink, 0.6, Painter.CAP_BUTT, null);
            dl.line(xs + len, y - 0.8, xs + len, y + 2.8, ink, 0.6, Painter.CAP_BUTT, null);
            dl.text(fmtNum(units, units), xs + len / 2, y + 3.2 + Painter.Fonts.ascent(f), f, ink, 0);
        }
    }

    static double nice(double x) {
        if (x <= 0 || Double.isNaN(x)) return 1;
        double e = Math.pow(10, Math.floor(Math.log10(x)));
        double f = x / e;
        double n = f < 1.5 ? 1 : f < 3.5 ? 2 : f < 7.5 ? 5 : 10;
        return n * e;
    }

    static String fmtNum(double v, double step) {
        int dec = step >= 1 ? 0 : (int) Math.ceil(-Math.log10(step) - 1e-9);
        return String.format(Locale.ROOT, "%." + Math.max(0, dec) + "f", v);
    }

    private void dataCells(View v, double top, double gapTL) {
        Font hf = font(Font.BOLD, Math.max(4, s.annotationPt - 0.5));
        Font vf = font(Font.PLAIN, s.labelPt);
        double x = v.dir == 1 ? v.tipX + gapTL + v.labelW + 4 : v.tipX - gapTL - v.labelW - 4 - v.dataW + 2;
        double row = s.rowHeightMm * MM;
        for (Col c : cols) {
            dl.text(c.name(), x, top - 2.5, hf, s.subtitleColour, -1);
            for (Node l : v.tips) {
                Taxa.Info in = info(l);
                String val = in == null ? null : in.data.get(c.name());
                if (val == null) continue;
                double y = v.Y.get(l);
                if (c.heat()) {
                    try {
                        double d = Double.parseDouble(val);
                        double t = c.max() > c.min() ? (d - c.min()) / (c.max() - c.min()) : 0.5;
                        double sz = row * 0.72;
                        dl.rect(x, y - sz / 2, sz, sz, mix(s.dataLowColour, s.dataHighColour, t));
                    } catch (NumberFormatException ignored) {
                        dl.text(val, x, Painter.Fonts.centreBaseline(vf, y), vf, s.labelColour, -1);
                    }
                } else dl.text(val, x, Painter.Fonts.centreBaseline(vf, y), vf, s.labelColour, -1);
            }
            x += c.width() + 4;
        }
    }

    private void shade(View v, double top, double row) {
        double into = s.shadeIntoTreeMm * MM;
        double xFrom = v.tipX - v.dir * into;
        double xTo = v.dir == 1 ? v.colRight : v.colLeft;
        if (Double.isNaN(xTo)) xTo = v.dir == 1 ? v.tipX + 4.3 + v.blockW + 4.3 : v.tipX - 4.3 - v.blockW - 4.3;
        int i0 = 0;
        for (int i = 1; i <= v.tips.size(); i++) {
            Color c0 = shadeColour(v.tips.get(i0));
            Color ci = i < v.tips.size() ? shadeColour(v.tips.get(i)) : null;
            if (i < v.tips.size() && same(c0, ci)) continue;
            if (c0 != null) {
                double ya = v.span.get(v.tips.get(i0))[0] + 0.72, yb = v.span.get(v.tips.get(i - 1))[1] - 0.72;
                double xa = Math.min(xFrom, xTo), wdt = Math.abs(xTo - xFrom);
                double aL = xFrom < xTo ? s.shadeAlphaStart : s.shadeAlphaEnd;
                double aR = xFrom < xTo ? s.shadeAlphaEnd : s.shadeAlphaStart;
                dl.gradientRect(xa, ya, wdt, yb - ya, c0, aL, aR);
            }
            i0 = i;
        }
    }

    /** A background band behind one clade, from just behind its node to the connectors, fading like the group shading. */
    private void cladeShade(View v, Node nd, Settings.Annotation an, Object[] self, Map<Node, Object[]> owner) {
        // runs of neighbouring tips of this clade not taken by a smaller shaded clade inside it
        List<double[]> runs = new ArrayList<>();
        double[] cur = null;
        for (Node l : v.tips) {
            double[] sp = v.span.get(l);
            if (sp != null && owner.get(l) == self) {
                if (cur == null) runs.add(cur = new double[]{sp[0], sp[1]});
                else cur[1] = sp[1];
            } else cur = null;
        }
        if (runs.isEmpty()) return;
        Double nx = v.X.get(nd);
        // from just behind the clade's node, or from where the group bands start if that reaches further into the tree
        double xFrom = (nx == null ? v.tipX : nx) - v.dir * 3.0;
        double groupStart = v.tipX - v.dir * s.shadeIntoTreeMm * MM;
        xFrom = v.dir == 1 ? Math.min(xFrom, groupStart) : Math.max(xFrom, groupStart);
        double xTo = v.dir == 1 ? v.colRight : v.colLeft;
        if (Double.isNaN(xTo)) xTo = v.dir == 1 ? v.tipX + 4.3 + v.blockW + 4.3 : v.tipX - 4.3 - v.blockW - 4.3;
        double xa = Math.min(xFrom, xTo), wdt = Math.abs(xTo - xFrom);
        double[] al = an.shadeAlpha(s);
        double aL = xFrom < xTo ? al[0] : al[1];
        double aR = xFrom < xTo ? al[1] : al[0];
        for (double[] r : runs) dl.gradientRect(xa, r[0] + 0.72, wdt, r[1] - r[0] - 1.44, an.colour, aL, aR);
    }

    private static boolean same(Color a, Color b) {
        return a == null ? b == null : a.equals(b);
    }

    Node findClade(View v, String taxa, boolean exactOnly) {
        return findClade(ses, v.tree, taxa, exactOnly);
    }

    /** Find the node for an annotation: the exact clade, else the clade on the other side of the split, else (labels only) the MRCA. */
    static Node findClade(Session ses, Tree tree, String taxa, boolean exactOnly) {
        Set<String> tok = Session.tokens(taxa);
        List<Node> tips = tree.leaves();
        List<Node> hit = new ArrayList<>();
        Set<Node> hs = new HashSet<>();
        for (Node l : tips) {
            if (l.wedge != null) {
                int k = 0;
                for (Node m : l.wedge) if (ses.matches(m, tok)) k++;
                if (k == l.wedge.size()) hit.add(l);
                else if (k > 0) return exactOnly ? null : l;
            } else if (ses.matches(l, tok)) hit.add(l);
        }
        if (hit.isEmpty()) return null;
        hs.addAll(hit);
        if (hit.size() == 1) return hit.get(0);
        Node m = Tree.mrca(hit);
        if (m.leafCount() == hit.size()) return m;
        List<Node> comp = new ArrayList<>();
        for (Node l : tips) if (!hs.contains(l)) comp.add(l);
        if (!comp.isEmpty()) {
            Node mc = comp.size() == 1 ? comp.get(0) : Tree.mrca(comp);
            if (mc != tree.root && mc.leafCount() == comp.size()) return mc;
        }
        return exactOnly ? null : m;
    }

    // ------------------------------------------------------------------ cophylogeny results

    /** The cophylogeny result for drawn pair k, if it was run on the trees now drawn. */
    private Cophylo.Result cophylo(int k) {
        if (k < 0 || k >= ses.cophylo.length) return null;
        Cophylo.Result r = ses.cophylo[k];
        if (r == null || k + 1 >= views.size()) return null;
        int left = views.get(k).idx, right = views.get(k + 1).idx;
        int h = r.hostLeft ? left : right, p = r.hostLeft ? right : left;
        return r.data.hostTree == h && r.data.paraTree == p ? r : null;
    }

    /** Link statistic for a connector: PACo jackknifed residual or ParaFit P value (mean over bundled links). */
    private Double linkStat(int k, Node l, Node r) {
        Cophylo.Result res = cophylo(k);
        if (res == null) return null;
        boolean paco = s.connectorColourMode == Settings.ColourMode.PACO;
        if (paco && res.paco == null) return null;
        if (!paco && (res.parafit == null || res.parafit.error != null)) return null;
        double sum = 0;
        int n = 0;
        for (Node a : l.wedge != null ? l.wedge : List.of(l))
            for (Node b : r.wedge != null ? r.wedge : List.of(r)) {
                Integer i = res.link(a.label, b.label);
                if (i == null) continue;
                sum += paco ? pacoValues(res)[i] : (s.parafitUseF2 ? res.parafit.pf2[i] : res.parafit.pf1[i]);
                n++;
            }
        return n == 0 ? null : sum / n;
    }

    private static double[] pacoValues(Cophylo.Result res) {
        return res.paco.phi != null ? res.paco.phi : res.paco.residual;
    }

    private double[] phiRange(Cophylo.Result res) {
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (double v : pacoValues(res)) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return new double[]{lo, hi};
    }

    private Color linkColour(int k, Node l, Node r) {
        if (s.connectorColourMode != Settings.ColourMode.PACO && s.connectorColourMode != Settings.ColourMode.PARAFIT) return null;
        Double v = linkStat(k, l, r);
        if (v == null) return null;
        if (s.connectorColourMode == Settings.ColourMode.PARAFIT)
            return v <= s.linkAlpha ? s.linkCongruentColour : s.linkIncongruentColour;
        double[] rg = phiRange(cophylo(k));
        double t = rg[1] > rg[0] ? (v - rg[0]) / (rg[1] - rg[0]) : 0;
        return mix(s.linkCongruentColour, s.linkIncongruentColour, Math.max(0, Math.min(1, t)));
    }

    /** Events of the traced reconciliation, drawn on the parasite tree beside their nodes. */
    private void eventMarkers() {
        if (!s.showEvents) return;
        for (int k = 0; k < ses.cophylo.length; k++) {
            Cophylo.Result res = cophylo(k);
            if (res == null || res.recon == null) continue;
            View v = viewOf.get(res.data.paraTree);
            if (v == null) continue;
            Set<String> linked = new HashSet<>(res.data.paras);
            for (Reconcile.Event e : res.recon.events) {
                Node nd = nodeFor(v, e.paraTaxa, linked);
                if (nd == null) continue;
                boolean dot = nd != v.tree.root && v.ts.supportDisplay == Settings.SupportDisplay.DOTS && !Double.isNaN(nd.support) && nd.support >= ses.stats[v.idx].weak;
                double off = nd == v.tree.root ? 0 : (dot ? s.supportDotPt / 2 : 0) + s.eventMarkerPt * 0.75;
                double x = v.X.get(nd) - v.dir * off, y = v.Y.get(nd);
                String eid = e.type.name() + ":" + Style.clade(nd);
                Style es = st(Style.Part.EVENT, v.idx, eid);
                if (es == null || !es.hidden)
                    eventShape(e.type, x, y, es != null && !Double.isNaN(es.size) ? es.size : s.eventMarkerPt, es != null ? es.colour : null);
                pick(Style.Part.EVENT, v.idx, nd, eid, disc(x, y, s.eventMarkerPt * 0.8 + 0.6), cap(e.type.label) + " event", e);
            }
        }
    }

    private Node nodeFor(View v, List<String> taxa, Set<String> linked) {
        Set<String> want = new HashSet<>(taxa);
        List<Node> hit = new ArrayList<>();
        for (Node l : v.tree.leaves()) {
            if (l.wedge != null) {
                for (Node m : l.wedge) if (want.contains(m.label)) return null; // inside a triangle
            } else if (want.contains(l.label)) hit.add(l);
        }
        if (hit.size() != want.size() || hit.size() < 2) return null;
        Node m = Tree.mrca(hit);
        int n = 0;
        for (Node l : m.leaves()) if (l.wedge == null && linked.contains(l.label)) n++;
        return n == want.size() ? m : null;
    }

    private static String cap(String x) {
        return x.isEmpty() ? x : Character.toUpperCase(x.charAt(0)) + x.substring(1);
    }

    private void eventShape(Reconcile.Type t, double x, double y, double size) {
        eventShape(t, x, y, size, null);
    }

    private void eventShape(Reconcile.Type t, double x, double y, double size, Color override) {
        double h = size / 2;
        Path2D p = new Path2D.Double();
        Color c;
        switch (t) {
            case COSPECIATION -> {
                p.moveTo(x, y - h * 1.15);
                p.lineTo(x + h * 1.15, y);
                p.lineTo(x, y + h * 1.15);
                p.lineTo(x - h * 1.15, y);
                c = s.cospeciationColour;
            }
            case DUPLICATION -> {
                p.moveTo(x - h * 0.85, y - h * 0.85);
                p.lineTo(x + h * 0.85, y - h * 0.85);
                p.lineTo(x + h * 0.85, y + h * 0.85);
                p.lineTo(x - h * 0.85, y + h * 0.85);
                c = s.duplicationColour;
            }
            default -> {
                p.moveTo(x, y - h * 1.1);
                p.lineTo(x + h * 1.05, y + h * 0.8);
                p.lineTo(x - h * 1.05, y + h * 0.8);
                c = s.transferColour;
            }
        }
        p.closePath();
        dl.shape(p, Color.WHITE, 0.5, Painter.CAP_ROUND, override != null ? override : c);
    }

    // ------------------------------------------------------------------ titles and legend

    private void titles(double margin) {
        if (!s.showTitles) return;
        Font tf = font(Font.BOLD, s.titlePt);
        double ty = margin + Painter.Fonts.ascent(tf) * 0.85;
        double sy = ty + s.subtitlePt * 1.55;
        int nt = views.size();
        for (int k = 0; k < nt; k++) {
            View v = views.get(k);
            double x;
            int ha;
            if (k == 0) {
                x = v.rootX;
                ha = -1;
            } else if (k == nt - 1) {
                x = v.rootX;
                ha = 1;
            } else {
                double lo = Math.min(v.rootX, v.dir == 1 ? v.tipX : v.tipX - v.blockW), hi = Math.max(v.rootX, v.dir == 1 ? v.tipX + v.blockW : v.tipX);
                x = (lo + hi) / 2;
                ha = 0;
            }
            Style tst = st(Style.Part.TITLE, v.idx, null);
            Rectangle2D b = draw(runs(v.ts.title, Font.BOLD), x + Style.offX(tst), ty + Style.offY(tst), ts(tst, s.titlePt, s.inkColour), ha);
            pick(Style.Part.TITLE, v.idx, null, null, b, "Title of tree " + Settings.LETTERS.charAt(v.idx), null);
            if (s.showSubtitles) {
                Style sst = st(Style.Part.SUBTITLE, v.idx, null);
                String sub = sst != null && sst.text != null ? sst.text : ses.subtitle(v.idx);
                Rectangle2D sb = draw(runs(sub, Font.PLAIN), x + Style.offX(sst), sy + Style.offY(sst), ts(sst, s.subtitlePt, s.subtitleColour), ha);
                pick(Style.Part.SUBTITLE, v.idx, null, null, sb, "Subtitle of tree " + Settings.LETTERS.charAt(v.idx), null);
            }
        }
    }

    private void legend(double y, double margin) {
        Font lf = font(Font.PLAIN, s.legendPt);
        double right = margin;
        for (View v : views) right = Math.max(right, v.rootX);
        double step = s.legendPt * 2.25;
        Set<String> present = new HashSet<>();
        for (View v : views) for (Node l : v.tips) {
            Taxa.Info in = info(l);
            if (in != null && in.group != null) present.add(in.group);
        }
        Style whole = s.styles.get(Style.key(Style.Part.LEGEND, -1, null));
        double[] cur = {margin + Style.offX(whole), y + Style.offY(whole)};
        legendLeft = cur[0];
        right += Style.offX(whole);
        boolean any = false;
        for (Settings.GroupStyle g : s.groups) {
            if (!present.contains(g.name) || !g.inLegend) continue;
            List<Run> rs = runs(s.legendGroupsItalic ? "*" + Taxa.plain(g.legend) + "*" : g.legend, Font.PLAIN);
            item(cur, right, step, rs, () -> dl.line(cur[0], cur[1], cur[0] + 15.8, cur[1], g.colour, 1.6, Painter.CAP_ROUND, null), g);
            any = true;
        }
        if (any) {
            cur[0] = legendLeft;
            cur[1] += step;
        }
        if (s.legendSupport) {
            List<String> st = new ArrayList<>(), wk = new ArrayList<>();
            for (View v : views) {
                Settings.TreeSettings ts = v.ts;
                if (ts.supportDisplay != Settings.SupportDisplay.DOTS || !ses.stats[v.idx].hasSupport) continue;
                Session.Stats ss = ses.stats[v.idx];
                String a = ss.supportName + " ≥ " + Settings.fmtThreshold(ss.strong, ss.strong);
                double below = ss.strong <= 1 ? ss.strong - 0.01 : ss.strong - 1;
                String b = ss.supportName + " " + Settings.fmtThreshold(ss.weak, ss.strong) + " to " + Settings.fmtThreshold(below, ss.strong);
                if (!st.contains(a)) st.add(a);
                if (!wk.contains(b)) wk.add(b);
            }
            if (!st.isEmpty()) {
                dotItem(cur, right, step, lf, s.strongLegend.isBlank() ? String.join(", ", st) : s.strongLegend, s.inkColour);
                dotItem(cur, right, step, lf, s.weakLegend.isBlank() ? String.join(", ", wk) : s.weakLegend, Color.WHITE);
            }
        }
        Map<String, Object[]> seen = new LinkedHashMap<>();
        for (Settings.Annotation an : allAnnotations()) {
            if (an.legend == null || an.legend.isBlank() || an.type == Settings.AnnType.CLADE_LABEL) continue;
            seen.putIfAbsent(an.legend + "\u0000" + an.colour.getRGB(), new Object[]{an.legend, an.colour,
                    an.type == Settings.AnnType.BRANCH ? an.widthPt : an.type == Settings.AnnType.CLADE_SHADE ? -1.0 : 1.6, an.shadeAlpha(s)});
        }
        if (s.conflictMap) {
            Set<Compare.Kind> kinds = new HashSet<>(ses.conflicts.values());
            if (kinds.contains(Compare.Kind.HARD)) seen.put("hard", new Object[]{"conflict supported in both trees", s.hardColour, s.conflictWidthPt});
            if (kinds.contains(Compare.Kind.SOFT)) seen.put("soft", new Object[]{"conflict with weak support", s.softColour, s.conflictWidthPt});
            if (kinds.contains(Compare.Kind.UNRESOLVED) && s.showUnresolved)
                seen.put("unres", new Object[]{"not resolved in the compared tree", s.unresolvedColour, s.conflictWidthPt});
        }
        if (s.connectorColourMode == Settings.ColourMode.MOVING && (!ses.moving[0].isEmpty() || !ses.moving[1].isEmpty())) {
            seen.put("mv1", new Object[]{"taxa that change position", s.inkColour, 1.2});
            seen.put("mv2", new Object[]{"taxa that keep their position", s.staticColour, 1.2});
        }
        for (int k = 0; k < ses.cophylo.length; k++) {
            Cophylo.Result res = cophylo(k);
            if (res == null) continue;
            if (s.connectorColourMode == Settings.ColourMode.PARAFIT && res.parafit != null && res.parafit.error == null) {
                String a = Cophylo.plain(s.linkAlpha), st = s.parafitUseF2 ? "ParaFitLink2" : "ParaFitLink1";
                seen.put("pf1", new Object[]{"link significant in " + st + " (P \u2264 " + a + ")", s.linkCongruentColour, 1.6});
                seen.put("pf2", new Object[]{"link not significant", s.linkIncongruentColour, 1.6});
            }
        }
        for (Object[] o : seen.values()) {
            Color c = (Color) o[1];
            double w = (double) o[2];
            item(cur, right, step, runs((String) o[0], Font.PLAIN), w < 0
                    ? () -> dl.gradientRect(cur[0], cur[1] - 3.2, 15.8, 6.4, c, ((double[]) o[3])[0], ((double[]) o[3])[1] + 0.12)
                    : () -> dl.line(cur[0], cur[1], cur[0] + 15.8, cur[1], c, w, Painter.CAP_BUTT, null));
        }
        for (int k = 0; k < ses.cophylo.length; k++) {
            Cophylo.Result res = cophylo(k);
            if (res == null) continue;
            if (s.connectorColourMode == Settings.ColourMode.PACO && res.paco != null) {
                double[] rg = phiRange(res);
                String txt = "PACo " + (res.paco.phi != null ? "jackknifed " : "") + "residual " + Cophylo.f(rg[0], 2) + " (congruent) to " + Cophylo.f(rg[1], 2);
                item(cur, right, step, runs(txt, Font.PLAIN), () -> {
                    for (int q = 0; q < 8; q++)
                        dl.rect(cur[0] + q * 15.8 / 8, cur[1] - 1.2, 15.8 / 8 + 0.05, 2.4, mix(s.linkCongruentColour, s.linkIncongruentColour, q / 7.0));
                });
            }
            if (s.showEvents && res.recon != null) {
                boolean[] has = new boolean[Reconcile.Type.values().length];
                for (Reconcile.Event e : res.recon.events) has[e.type.ordinal()] = true;
                for (Reconcile.Type t : Reconcile.Type.values()) {
                    if (!has[t.ordinal()]) continue;
                    String txt = t.label + (t == Reconcile.Type.TRANSFER ? "" : "");
                    item(cur, right, step, runs(txt, Font.PLAIN), () -> eventShape(t, cur[0] + 7.9, cur[1], s.eventMarkerPt));
                }
                if (res.recon.losses > 0) {
                    String txt = res.recon.losses + " loss" + (res.recon.losses == 1 ? "" : "es") + " not drawn";
                    item(cur, right, step, runs(txt, Font.PLAIN), () -> {});
                }
            }
        }
        boolean hpdShown = false;
        for (View v : views) {
            if (!v.ts.timeTree || !v.ts.showHpd) continue;
            for (Node nd : v.tree.internalNodes()) if (NewickIO.numbers(nd.attr(v.ts.hpdKey)).length >= 2) hpdShown = true;
        }
        if (hpdShown) item(cur, right, step, runs("95% HPD of node age", Font.PLAIN), () -> dl.rect(cur[0], cur[1] - 1.6, 15.8, 3.2, HPD));
        boolean dataShown = false;
        for (View v : views) dataShown |= v.data;
        if (dataShown) {
            for (Col c : cols) {
                if (!c.heat() || c.min() > c.max()) continue;
                String txt = c.name() + " " + fmtNum(c.min(), 1) + " to " + fmtNum(c.max(), 1);
                item(cur, right, step, runs(txt, Font.PLAIN), () -> {
                    for (int k = 0; k < 8; k++)
                        dl.rect(cur[0] + k * 15.8 / 8, cur[1] - 2.6, 15.8 / 8 + 0.05, 5.2, mix(s.dataLowColour, s.dataHighColour, k / 7.0));
                });
            }
        }
    }

    private void dotItem(double[] cur, double right, double step, Font f, String text0, Color fill) {
        Style ls = st(Style.Part.LEGEND, -1, text0);
        if (ls != null && ls.hidden) return;
        String text = ls != null && ls.text != null ? ls.text : text0;
        TS t = ts(ls, s.legendPt, s.labelColour);
        List<Run> rs = runs(text, Font.PLAIN);
        double w = 8.6 + width(rs, t);
        if (cur[0] + w > right && cur[0] > legendLeft + 1) {
            cur[0] = legendLeft;
            cur[1] += step;
        }
        dl.circle(cur[0] + 2.9, cur[1], s.supportDotPt / 2, fill, s.inkColour, 0.7);
        Rectangle2D b = draw(rs, cur[0] + 8.6, Painter.Fonts.centreBaseline(font(t.family(), Font.PLAIN, t.size()), cur[1]), t, -1);
        if (b != null) b.add(new Rectangle2D.Double(cur[0], cur[1] - 3, 6, 6));
        pick(Style.Part.LEGEND, -1, null, text0, b, "Legend: " + Taxa.plain(text), null);
        cur[0] += w + 15.8;
    }

    private void item(double[] cur, double right, double step, List<Run> text, Runnable swatch) {
        item(cur, right, step, text, swatch, null);
    }

    private void item(double[] cur, double right, double step, List<Run> text0, Runnable swatch, Object ref) {
        StringBuilder plain = new StringBuilder();
        for (Run r : text0) plain.append(r.text());
        String id = plain.toString();
        Style ls = st(Style.Part.LEGEND, -1, id);
        if (ls != null && ls.hidden) return;
        List<Run> text = ls != null && ls.text != null ? runs(ls.text, Font.PLAIN) : text0;
        TS t = ts(ls, s.legendPt, s.labelColour);
        double w = 20.2 + width(text, t);
        if (cur[0] + w > right && cur[0] > legendLeft + 1) {
            cur[0] = legendLeft;
            cur[1] += step;
        }
        swatch.run();
        Rectangle2D b = draw(text, cur[0] + 20.2, Painter.Fonts.centreBaseline(font(t.family(), Font.PLAIN, t.size()), cur[1]), t, -1);
        if (b != null) b.add(new Rectangle2D.Double(cur[0], cur[1] - 3, 16, 6));
        pick(Style.Part.LEGEND, -1, null, id, b, "Legend: " + id, ref);
        cur[0] += w + 14.4;
    }
}
