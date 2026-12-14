package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.Font;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Journal size presets and a check of the figure before export: its printed width, the smallest
 * text and thinnest lines at that width, and colours that readers with red-green colour vision
 * deficiency may not tell apart.
 */
final class Preflight {
    private Preflight() {}

    record Preset(String name, double widthMm, double minTextPt, double minLinePt) {
        @Override public String toString() { return name; }
    }

    /** Widths from the publishers' artwork guides; the minimum sizes are their stated or common lower limits. */
    static final List<Preset> PRESETS = List.of(
            new Preset("Custom", 0, 6, 0.25),
            new Preset("Nature, single column (89 mm)", 89, 5, 0.25),
            new Preset("Nature, 1.5 columns (120 mm)", 120, 5, 0.25),
            new Preset("Nature, double column (183 mm)", 183, 5, 0.25),
            new Preset("Elsevier, single column (90 mm)", 90, 6, 0.25),
            new Preset("Elsevier, double column (190 mm)", 190, 6, 0.25),
            new Preset("Cell Press, single column (85 mm)", 85, 6, 0.25),
            new Preset("Cell Press, 1.5 columns (114 mm)", 114, 6, 0.25),
            new Preset("Cell Press, double column (174 mm)", 174, 6, 0.25),
            new Preset("BMC, single column (85 mm)", 85, 8, 0.5),
            new Preset("BMC, double column (176 mm)", 176, 8, 0.5));

    static Preset preset(String name) {
        for (Preset p : PRESETS) if (p.name.equals(name)) return p;
        return PRESETS.get(0);
    }

    /** Applies a preset's width; the check then uses its limits. */
    static void apply(Settings s, Preset p) {
        s.journalPreset = p.name;
        if (p.widthMm > 0) s.figureWidthMm = p.widthMm;
        s.minTextPt = p.minTextPt;
        s.minLinePt = p.minLinePt;
    }

    /** Records sizes and colours as the figure is drawn. */
    static final class Probe implements Painter {
        final TreeMap<Double, Integer> textSizes = new TreeMap<>(), lineWidths = new TreeMap<>();
        final Map<Double, String> smallText = new LinkedHashMap<>();
        final List<String> smallExamples = new ArrayList<>();
        double minText = Double.POSITIVE_INFINITY;

        private void line(double w) {
            if (w > 0) lineWidths.merge(round(w), 1, Integer::sum);
        }

        @Override public void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash) {
            if (Math.hypot(x2 - x1, y2 - y1) > 0.5) line(w);
        }

        @Override public void shape(Shape s, Color stroke, double w, int cap, Color fill) {
            if (stroke != null) line(w);
        }

        @Override public void circle(double cx, double cy, double r, Color fill, Color stroke, double w) {
            if (stroke != null) line(w);
        }

        @Override public void rect(double x, double y, double w, double h, Color fill) { }

        @Override public void gradientRect(double x, double y, double w, double h, Color c, double a, double b) { }

        @Override public void text(String s, double x, double y, Font f, Color c, int ha) {
            if (s == null || s.isBlank()) return;
            double sz = round(f.getSize2D());
            textSizes.merge(sz, 1, Integer::sum);
            if (smallExamples.size() < 400) smallExamples.add(sz + "\u0000" + s.strip());
        }

        private static double round(double v) {
            return Math.round(v * 100) / 100.0;
        }
    }

    static final class Report {
        final List<String> problems = new ArrayList<>(), notes = new ArrayList<>();
        double widthMm, printScale = 1;

        String text() {
            StringBuilder b = new StringBuilder();
            if (problems.isEmpty()) b.append("No problems found.\n");
            else for (String p : problems) b.append("• ").append(p).append('\n');
            if (!notes.isEmpty()) {
                b.append('\n');
                for (String n : notes) b.append(n).append('\n');
            }
            return b.toString();
        }
    }

    static Report check(Session ses) {
        Settings s = ses.s;
        Report r = new Report();
        Exporter.Frame f = Exporter.frame(ses);
        Probe pr = new Probe();
        f.dl.replay(pr);
        double layoutMm = f.w / Renderer.MM;
        r.widthMm = layoutMm * f.scale;
        Preset p = preset(s.journalPreset);
        double target = p.widthMm > 0 ? p.widthMm : s.figureWidthMm > 0 ? s.figureWidthMm : r.widthMm;
        double column = r.widthMm > target * 1.005 ? target / r.widthMm : 1;
        r.printScale = f.scale * column;
        r.notes.add(String.format(Locale.ROOT, "Figure: %.0f x %.0f mm%s.", r.widthMm, f.h * f.scale / Renderer.MM,
                p.widthMm > 0 ? ", checked for " + p.name : target > 0 ? String.format(Locale.ROOT, ", checked at %.0f mm wide", target) : ""));
        if (f.scale < 0.995)
            r.notes.add(String.format(Locale.ROOT, "At the current text size the layout needs %.0f mm, so it is scaled to %.0f%% to fit %.0f mm; "
                    + "sizes below are as printed. To keep the text larger, lower the label size, shorten the names, or narrow the connectors (Layout).",
                    layoutMm, f.scale * 100, r.widthMm));
        if (column < 1)
            r.problems.add(String.format(Locale.ROOT, "The figure is %.0f mm wide but the column is %.0f mm, so it will print at %.0f%%. "
                    + "Set the figure width to %.0f mm (Layout, or choose the journal size again).", r.widthMm, target, column * 100, target));
        else if (p.widthMm > 0 && r.widthMm < target * 0.9)
            r.notes.add(String.format(Locale.ROOT, "The figure is narrower than the column (%.0f of %.0f mm); it may be enlarged, which is harmless.", r.widthMm, target));
        // text
        int smallN = 0;
        double minText = Double.POSITIVE_INFINITY;
        for (Map.Entry<Double, Integer> e : pr.textSizes.entrySet()) {
            double printed = e.getKey() * r.printScale;
            minText = Math.min(minText, printed);
            if (printed < s.minTextPt - 1e-6) smallN += e.getValue();
        }
        if (smallN > 0) {
            List<String> ex = new ArrayList<>();
            for (String x : pr.smallExamples) {
                String[] k = x.split("\u0000", 2);
                if (Double.parseDouble(k[0]) * r.printScale < s.minTextPt - 1e-6 && ex.size() < 4 && !ex.contains(k[1])) ex.add(k[1]);
            }
            r.problems.add(String.format(Locale.ROOT, "%d text items print below %s pt (smallest %.1f pt), for example %s.", smallN,
                    Cophylo.plain(s.minTextPt), minText, String.join(", ", ex.stream().map(t -> "“" + t + "”").toList())));
        } else if (minText < Double.POSITIVE_INFINITY)
            r.notes.add(String.format(Locale.ROOT, "Smallest printed text: %.1f pt.", minText));
        // lines
        int thinN = 0;
        double minLine = Double.POSITIVE_INFINITY;
        for (Map.Entry<Double, Integer> e : pr.lineWidths.entrySet()) {
            double printed = e.getKey() * r.printScale;
            minLine = Math.min(minLine, printed);
            if (printed < s.minLinePt - 1e-6) thinN += e.getValue();
        }
        if (thinN > 0)
            r.problems.add(String.format(Locale.ROOT, "%d lines print thinner than %s pt (thinnest %.2f pt); thin leaders and dotted lines may vanish in print.",
                    thinN, Cophylo.plain(s.minLinePt), minLine));
        else if (minLine < Double.POSITIVE_INFINITY) r.notes.add(String.format(Locale.ROOT, "Thinnest printed line: %.2f pt.", minLine));
        // colours that must be told apart
        Map<String, Color> cs = new LinkedHashMap<>();
        java.util.Set<String> present = new java.util.HashSet<>();
        for (Taxa.Info in : ses.info.values()) if (in != null && in.group != null) present.add(in.group);
        for (Settings.GroupStyle g : s.groups) if (present.contains(g.name)) cs.put("group " + Taxa.plain(g.legend), g.colour);
        Map<Integer, List<String>> same = new java.util.LinkedHashMap<>();
        for (Settings.GroupStyle g : s.groups)
            if (present.contains(g.name)) same.computeIfAbsent(g.colour.getRGB(), k -> new ArrayList<>()).add(Taxa.plain(g.legend));
        List<String> shared = new ArrayList<>();
        for (List<String> l : same.values()) if (l.size() > 1) shared.add(String.join(" and ", l));
        if (!shared.isEmpty())
            r.problems.add("Groups with the same colour, which readers cannot tell apart: " + String.join("; ", shared)
                    + ". Give one of each a new colour (Groups tab), or merge groups in the mapping table.");
        if (s.conflictMap) {
            cs.put("supported conflict", s.hardColour);
            cs.put("weak conflict", s.softColour);
        }
        if (!ses.ilsAnnotations.isEmpty()) {
            cs.put("rare under ILS", s.ilsRareColour);
            cs.put("compatible with ILS", s.ilsCompatibleColour);
        }
        if (s.connectorColourMode == Settings.ColourMode.PACO || s.connectorColourMode == Settings.ColourMode.PARAFIT) {
            cs.put("congruent links", s.linkCongruentColour);
            cs.put("other links", s.linkIncongruentColour);
        }
        List<String> clash = new ArrayList<>();
        List<String> names = new ArrayList<>(cs.keySet());
        for (int i = 0; i < names.size(); i++)
            for (int j = i + 1; j < names.size(); j++) {
                Color a = cs.get(names.get(i)), b = cs.get(names.get(j));
                double normal = deltaE(a, b), deu = deltaE(simulate(a, DEUTAN), simulate(b, DEUTAN)), pro = deltaE(simulate(a, PROTAN), simulate(b, PROTAN));
                double worst = Math.min(deu, pro);
                if (normal >= 10 && worst < 10)
                    clash.add(String.format(Locale.ROOT, "%s and %s (difference %.0f, %.0f with %s)", names.get(i), names.get(j), normal, worst,
                            deu < pro ? "deuteranopia" : "protanopia"));
                else if (normal < 10) clash.add(String.format(Locale.ROOT, "%s and %s look alike for everyone (difference %.0f)", names.get(i), names.get(j), normal));
            }
        if (!clash.isEmpty())
            r.problems.add("Colours that may be hard to tell apart: " + String.join("; ", clash)
                    + ". Use colour-blind-safe colours (button below, or --palette okabe-ito on the command line) gives every group an Okabe-Ito colour.");
        else if (cs.size() > 1) r.notes.add("Group and highlight colours stay distinct under simulated deuteranopia and protanopia.");
        if (!s.pdfEmbedFonts) r.notes.add("PDF text is exported as outlines; turn on embedded fonts if the journal wants editable text.");
        else if (FontFiles.find(s.fontFamily, java.awt.Font.PLAIN) == null)
            r.problems.add("No font file for " + s.fontFamily + " was found on this computer, so PDF text cannot be embedded in that font; choose another font in Legend & export.");
        String fam = s.fontFamily.toLowerCase(Locale.ROOT);
        if (p.widthMm > 0 && !(fam.equals("arial") || fam.startsWith("helvetica")))
            r.notes.add("The text is set in " + s.fontFamily + (fam.startsWith("liberation sans") ? ", which has the same letter widths as Arial" : "")
                    + ". If the journal asks for Arial or Helvetica, choose it as the font in Legend & export (it must be installed to be embedded).");
        if (s.dpi < 300) r.problems.add("PNG and TIFF exports are set to " + s.dpi + " dpi; journals usually ask for at least 300 dpi, or 600 dpi for line art.");
        return r;
    }

    /** Colours closer than this (CIE76, in any of normal, deuteranope or protanope vision) are avoided when recolouring. */
    static final double CLASH = 15;

    static double minDifference(Color a, Color b) {
        return Math.min(deltaE(a, b), Math.min(deltaE(simulate(a, DEUTAN), simulate(b, DEUTAN)), deltaE(simulate(a, PROTAN), simulate(b, PROTAN))));
    }

    /** Okabe and Ito (2008) colours, most distinct first; yellow and grey last as they are weak on white. */
    static final Color[] OKABE_ITO = {new Color(0x0072B2), new Color(0xE69F00), new Color(0x009E73), new Color(0xCC79A7),
            new Color(0x56B4E9), new Color(0xD55E00), new Color(0xF0E442), new Color(0x999999)};

    /** Gives every group drawn an Okabe-Ito colour, in legend order. Returns a note on what was done. */
    static String applySafePalette(Session ses) {
        Settings s = ses.s;
        java.util.Set<String> present = new java.util.HashSet<>();
        for (Taxa.Info in : ses.info.values()) if (in != null && in.group != null) present.add(in.group);
        // colours already meaning something else in the figure, which group colours should not resemble
        List<Color> reserved = new ArrayList<>();
        if (!ses.ilsAnnotations.isEmpty()) {
            reserved.add(s.ilsRareColour);
            reserved.add(s.ilsCompatibleColour);
        }
        if (s.conflictMap) {
            reserved.add(s.hardColour);
            reserved.add(s.softColour);
        }
        if (s.connectorColourMode == Settings.ColourMode.PACO || s.connectorColourMode == Settings.ColourMode.PARAFIT) {
            reserved.add(s.linkCongruentColour);
            reserved.add(s.linkIncongruentColour);
        }
        List<Color> usable = new ArrayList<>();
        for (Color c : OKABE_ITO) {
            boolean ok = true;
            for (Color r : reserved) if (minDifference(c, r) < CLASH) ok = false;
            if (ok) usable.add(c);
        }
        if (usable.isEmpty()) usable.addAll(List.of(OKABE_ITO));
        int k = 0;
        for (Settings.GroupStyle g : s.groups) {
            if (!present.contains(g.name)) continue;
            Color c = usable.get(k % usable.size());
            g.colour = c;
            g.shade = c;
            k++;
        }
        if (k == 0) return "There are no groups to recolour.";
        return k + (k == 1 ? " group was" : " groups were") + " given Okabe-Ito colours"
                + (usable.size() < OKABE_ITO.length ? ", leaving out those close to the colours of other marks" : "")
                + (k > usable.size() ? "; there are only " + usable.size() + " such colours, so some groups share one" : "") + ".";
    }

    // ------------------------------------------------------------------ colour vision

    /** Viénot, Brettel and Mollon (1999) matrices in linear RGB. */
    static final double[][] PROTAN = {{0.11238, 0.88762, 0.0}, {0.11238, 0.88762, 0.0}, {0.00401, -0.00401, 1.0}};
    static final double[][] DEUTAN = {{0.29275, 0.70725, 0.0}, {0.29275, 0.70725, 0.0}, {-0.02234, 0.02234, 1.0}};

    static double[] simulate(Color c, double[][] m) {
        double[] l = {lin(c.getRed()), lin(c.getGreen()), lin(c.getBlue())};
        double[] o = new double[3];
        for (int i = 0; i < 3; i++) o[i] = Math.max(0, Math.min(1, m[i][0] * l[0] + m[i][1] * l[1] + m[i][2] * l[2]));
        return o;
    }

    static double deltaE(Color a, Color b) {
        return deltaE(new double[]{lin(a.getRed()), lin(a.getGreen()), lin(a.getBlue())}, new double[]{lin(b.getRed()), lin(b.getGreen()), lin(b.getBlue())});
    }

    /** CIE76 colour difference between two linear-RGB colours. */
    static double deltaE(double[] a, double[] b) {
        double[] la = lab(a), lb = lab(b);
        return Math.sqrt(sq(la[0] - lb[0]) + sq(la[1] - lb[1]) + sq(la[2] - lb[2]));
    }

    private static double sq(double v) {
        return v * v;
    }

    private static double lin(int v) {
        double c = v / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double[] lab(double[] rgb) {
        double x = 0.4124 * rgb[0] + 0.3576 * rgb[1] + 0.1805 * rgb[2];
        double y = 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
        double z = 0.0193 * rgb[0] + 0.1192 * rgb[1] + 0.9505 * rgb[2];
        double fx = f(x / 0.95047), fy = f(y), fz = f(z / 1.08883);
        return new double[]{116 * fy - 16, 500 * (fx - fy), 200 * (fy - fz)};
    }

    private static double f(double t) {
        return t > 0.008856 ? Math.cbrt(t) : 7.787 * t + 16.0 / 116;
    }
}
