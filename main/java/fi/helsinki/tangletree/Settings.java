package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/** Every user-editable option. Public fields are saved to project files by reflection. */
final class Settings {

    enum ConnectorStyle {
        CURVE("S-curve"), STRAIGHT("Straight"), ELBOW("Angled");
        final String label;
        ConnectorStyle(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum VAlign {
        TOP("Aligned at the top"), CENTRE("Centred"), STRETCH("Stretched to the tallest tree");
        final String label;
        VAlign(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum ColourMode {
        GROUP("By group"), MOVING("Taxa that move, by group"), SINGLE("Single colour"),
        PACO("PACo link residuals"), PARAFIT("ParaFit link tests");
        final String label;
        ColourMode(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum SupportDisplay {
        DOTS("Dots (filled / open)"), VALUES("Values"), NONE("None");
        final String label;
        SupportDisplay(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum UntangleMethod {
        MINIMISE("Minimise crossings, all trees free"), REFERENCE("Match a reference tree"),
        LADDERIZE("Ladderize only"), AS_INPUT("Keep order as in files");
        final String label;
        UntangleMethod(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum Objective {
        CROSSINGS("Fewest crossings"), DISPLACEMENT("Least taxon displacement");
        final String label;
        Objective(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum MatchBy {
        RAW_LABEL("Raw tip label"), DISPLAY_NAME("Display name");
        final String label;
        MatchBy(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum SupportComponent {
        LAST("Single value, or last of a/b"), FIRST("First of a/b (e.g. SH-aLRT)"), SECOND("Second of a/b/c"), THIRD("Third of a/b/c");
        final String label;
        SupportComponent(String l) { label = l; }
        int index() { return this == LAST ? 0 : ordinal(); }
        @Override public String toString() { return label; }
    }

    enum AnnType {
        BRANCH("Branch highlight"), CLADE_LABEL("Clade label"), CLADE_COLOUR("Clade colour"), CLADE_SHADE("Clade shading");
        final String label;
        AnnType(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    static final class TreeSettings {
        public String path = "";
        public String title = "";
        public boolean autoSubtitle = true;
        public String subtitle = "";
        /** Name of the support measure; blank means it follows from the data (UFBoot, SH-aLRT, LPP, PP or BS). */
        public String supportName = "";
        public SupportComponent supportComponent = SupportComponent.LAST;
        public double weak = 0.70;
        public double strong = 0.95;
        public boolean collapse = true;
        public SupportDisplay supportDisplay = SupportDisplay.DOTS;
        public String outgroup = "";
        public String prune = "";
        /** internal nodes removed by hand (each a clade of sorted tip labels, one per line) */
        public String collapseClades = "";
        /** use branch and label colours that FigTree stored in the tree file ([&!color=...]) */
        public boolean figTreeColours = true;
        public boolean phylogram = false;
        public double treeWidthMm = 32.5;
        public int treeIndexInFile = 1;
        /** Read support from this [&key=value] comment instead of the node label (e.g. posterior). */
        public String supportKey = "";
        public boolean timeTree = false;
        public String timeUnit = "Ma";
        public String heightKey = "height";
        public String hpdKey = "height_95%_HPD";
        public boolean showHpd = true;
        public boolean scaleBar = true;
        public boolean wedges = false;
        public int wedgeMinTips = 3;
        public double wedgeRows = 2;
        public boolean showData = false;
        /** Coalescent (ILS) test results for branches of this tree, e.g. TreesPy Table S5. */
        public String ilsFile = "";

    }

    static final class GroupStyle {
        String name;
        String legend;
        Color colour;
        Color shade;
        boolean inLegend = true;

        GroupStyle(String name, Color c) {
            this.name = name;
            this.legend = name;
            this.colour = c;
            this.shade = c;
        }
    }

    static final class Annotation {
        /** Opacity of a clade shading next to the tree and next to the connectors. */
        double[] shadeAlpha(Settings s) {
            double a0 = Double.isNaN(opacity) ? s.shadeAlphaStart : Math.max(0, Math.min(1, opacity));
            if (!fade) return new double[]{a0, a0};
            double a1 = s.shadeAlphaStart > 0 ? Math.min(a0, s.shadeAlphaEnd * a0 / s.shadeAlphaStart) : 0;
            return new double[]{a0, a1};
        }

        int tree = 1;
        AnnType type = AnnType.BRANCH;
        String taxa = "";
        String text = "";
        Color colour = new Color(0xB2182B);
        String legend = "";
        double widthPt = 2.2;
        /** Clade shading: opacity next to the tree (NaN follows the group bands) and whether it fades toward the connectors. */
        double opacity = Double.NaN;
        boolean fade = true;

        Annotation copy() {
            Annotation a = new Annotation();
            a.tree = tree;
            a.type = type;
            a.taxa = taxa;
            a.text = text;
            a.colour = colour;
            a.legend = legend;
            a.widthPt = widthPt;
            a.opacity = opacity;
            a.fade = fade;
            return a;
        }
    }

    static final Color[] PALETTE = {
            new Color(0x138A7E), new Color(0xC2418F), new Color(0xE08A2E), new Color(0x8C8C8C),
            new Color(0x3B6FB6), new Color(0x6A9A1F), new Color(0x8E5BB5), new Color(0xB5542B),
            new Color(0x2A9DC4), new Color(0xD4A017), new Color(0x5C5C9E), new Color(0xA8325E),
            // further colours, each at least 13 CIE76 units from every other, for figures with many groups
            new Color(0x7A4E2D), new Color(0x1F5E3B), new Color(0xE5737A), new Color(0x9C7A2B), new Color(0x36788A), new Color(0x83A6D9),
            new Color(0xB07AA1), new Color(0xC77CC9), new Color(0x2F8F4F), new Color(0xE0B85A), new Color(0xA0A04A)};

    // ---------- layout (lengths in mm, font sizes in pt) ----------
    public double figureWidthMm = 183;
    /** journal size preset and the limits that the pre-export check uses */
    public String journalPreset = "Custom";
    public double minTextPt = 6, minLinePt = 0.25;
    public double rowHeightMm = 4.7;
    public double connectorWidthMm = 45;
    public double marginMm = 3.5;
    public double tipLabelGapMm = 1.5;
    public String fontFamily = defaultFont();
    public double labelPt = 7;
    public double titlePt = 8.5;
    public double subtitlePt = 7;
    public double legendPt = 7;
    public double annotationPt = 6.5;
    public Color inkColour = new Color(0x262626);
    public Color labelColour = new Color(0x1A1A1A);
    public Color subtitleColour = new Color(0x555555);
    public double branchWidthPt = 0.9;
    public boolean tipDots = true;
    public double tipDotPt = 3.2;
    public double supportDotPt = 3.3;
    public boolean alignLabels = true;
    public double rootStubMm = 0;
    public boolean middleFacesLeft = true;
    /** How a tree with fewer rows than the tallest tree is placed (trees with different taxon numbers). */
    public VAlign shorterTrees = VAlign.CENTRE;
    /** Draw tips without a partner in a neighbouring tree in a pale colour. */
    public boolean greyUnmatched = true;
    public Color unmatchedColour = new Color(0x9A9A9A);
    public boolean transparentBackground = false;
    public boolean italicLabels = false;

    public boolean autoItalic = false;
    public String dataColumns = "";
    public Color dataLowColour = new Color(0x5B3A1A);
    public Color dataHighColour = new Color(0xF6E7B8);

    // ---------- connectors, leaders and shading ----------
    public ConnectorStyle connectorStyle = ConnectorStyle.CURVE;
    public double curvature = 0.5;
    public double connectorWidthPt = 0.9;
    public double connectorAlpha = 0.65;
    public double highlightWidthPt = 1.7;
    public double highlightAlpha = 1.0;
    public ColourMode connectorColourMode = ColourMode.GROUP;
    public Color connectorColour = new Color(0x777777);
    public boolean dimStraight = false;
    public Color staticColour = new Color(0xC4C4C4);
    public double bundleScale = 0.6;
    public boolean leaders = true;
    public Color leaderColour = new Color(0xBDBDBD);
    public double leaderWidthPt = 0.4;
    public boolean leaderDotted = true;
    public boolean throughLeaders = true;
    public boolean shading = true;
    public double shadeAlphaStart = 0.42;
    public double shadeAlphaEnd = 0.03;
    public double shadeIntoTreeMm = 14;

    // ---------- untangling ----------
    public UntangleMethod untangle = UntangleMethod.MINIMISE;
    public int referenceTree = 0;
    public String tipOrderFile = "";
    public boolean ladderizeReference = true;
    public boolean outgroupLast = true;
    public boolean refineFlips = true;
    public int iterations = 20;
    public Objective objective = Objective.CROSSINGS;
    public int restarts = 20;
    public int seed = 1;

    // ---------- conflict mapping ----------
    public boolean conflictMap = false;
    public int conflictReference = 0;
    public boolean showUnresolved = true;
    public Color hardColour = new Color(0xD7301F);
    public Color softColour = new Color(0xF4A259);
    public Color unresolvedColour = new Color(0x8C96C6);
    public double conflictWidthPt = 2.0;

    // ---------- ILS test results ----------
    // cophylogeny tests (ParaFit, PACo, reconciliation)
    public boolean cophyloHostLeft1 = true, cophyloHostLeft2 = true;
    public Cophylo.Distances cophyloDistances = Cophylo.Distances.AUTO;
    public Linalg.Correction cophyloCorrection = Linalg.Correction.CAILLIEZ;
    public int cophyloPermutations = 999;
    public long cophyloSeed = 1;
    public boolean runParaFit = true, runPaco = true, runReconciliation = true;
    public boolean pacoSymmetric = false;
    /** jackknifed link residuals take one Procrustes fit per link; above this many links only plain residuals are given */
    public int pacoJackknifeMaxLinks = 300;
    public Cophylo.NullModel pacoNull = Cophylo.NullModel.R0;
    public double dtlDuplication = 2, dtlTransfer = 3, dtlLoss = 1;
    public int dtlPermutations = 999;
    public double linkAlpha = 0.05;
    public boolean parafitUseF2 = false;
    public Color linkCongruentColour = new Color(0x2166AC), linkIncongruentColour = new Color(0xD6604D);
    public boolean showEvents = true;
    /** run the tests when the project is opened or rendered, so the figure shows their results */
    public boolean cophyloInFigure = false;
    public Color cospeciationColour = new Color(0x1B7837), duplicationColour = new Color(0x6A3D9A), transferColour = new Color(0xE08214);
    public double eventMarkerPt = 4.2;

    boolean cophyloHostLeft(int pair) {
        return pair == 0 ? cophyloHostLeft1 : pair == 1 ? cophyloHostLeft2 : true;
    }

    public boolean showIls = true;
    public double ilsRareThreshold = 1.0;
    public Color ilsRareColour = new Color(0xB2182B);
    public Color ilsCompatibleColour = new Color(0x2166AC);
    public int ilsRareDecimals = 2;
    public int ilsCompatibleDecimals = 1;
    public String ilsRareLegend = "";
    public String ilsCompatibleLegend = "";
    public boolean ilsShowValues = true;

    String rareLegend() {
        return ilsRareLegend.isBlank() ? "rare under ILS (\u2264" + fmtPercent(ilsRareThreshold) + "% of simulated trees)" : ilsRareLegend;
    }

    String compatibleLegend() {
        return ilsCompatibleLegend.isBlank() ? "compatible with ILS" : ilsCompatibleLegend;
    }

    static String fmtPercent(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "");
    }

    /** Branch label for ILS test frequencies (%): rare shows the largest value, compatible the smallest. */
    String ilsLabel(boolean rare, double[] pct) {
        double hi = Double.NEGATIVE_INFINITY, lo = Double.POSITIVE_INFINITY;
        for (double v : pct) {
            hi = Math.max(hi, v);
            lo = Math.min(lo, v);
        }
        return rare ? "\u2264" + String.format(Locale.ROOT, "%." + ilsRareDecimals + "f", hi) + "%"
                : "\u2265" + String.format(Locale.ROOT, "%." + ilsCompatibleDecimals + "f", lo) + "%";
    }

    /** A branch annotation for one ILS test; rare when flagged, or else when no value exceeds the threshold. */
    Annotation ilsAnnotation(int tree, String taxa, double[] pct, Boolean flagged) {
        double hi = Double.NEGATIVE_INFINITY;
        for (double v : pct) hi = Math.max(hi, v);
        boolean rare = flagged != null ? flagged : hi <= ilsRareThreshold;
        Annotation a = new Annotation();
        a.tree = tree;
        a.type = AnnType.BRANCH;
        a.taxa = taxa;
        a.text = ilsShowValues && pct.length > 0 ? ilsLabel(rare, pct) : "";
        a.colour = rare ? ilsRareColour : ilsCompatibleColour;
        a.legend = rare ? rareLegend() : compatibleLegend();
        a.widthPt = 2.2;
        return a;
    }

    // ---------- taxa ----------
    public String mappingFile = "";
    public String associationFile = "";
    public String labelRegex = "";
    public String displayTemplate = "";
    public String groupTemplate = "";
    public boolean underscoresToSpaces = true;
    /** Set Latin binomials in tip names in italics when no mapping table gives the display name. */
    public boolean italicBinomials = true;
    public String replacements = "";
    public MatchBy matchBy = MatchBy.RAW_LABEL;
    public boolean keepSharedOnly = true;

    // ---------- titles and legend ----------
    public boolean showTitles = true;
    public boolean showSubtitles = true;
    public boolean showLegend = true;
    public boolean legendGroupsItalic = true;
    public boolean legendSupport = true;
    public String strongLegend = "";
    public String weakLegend = "";

    // ---------- export ----------
    public int dpi = 600;
    public boolean svgTextAsPaths = false;
    public boolean pdfEmbedFonts = true;

    /** Trees are named A to F and drawn left to right. */
    static final int MAX_TREES = 6;
    static final String LETTERS = "ABCDEF";

    static String[] letters() {
        String[] l = new String[MAX_TREES];
        for (int i = 0; i < MAX_TREES; i++) l[i] = String.valueOf(LETTERS.charAt(i));
        return l;
    }

    final TreeSettings[] trees = newTrees();

    private static TreeSettings[] newTrees() {
        TreeSettings[] t = new TreeSettings[MAX_TREES];
        for (int i = 0; i < MAX_TREES; i++) t[i] = new TreeSettings();
        return t;
    }
    final List<GroupStyle> groups = new ArrayList<>();
    final List<Annotation> annotations = new ArrayList<>();
    final Map<String, String> displayOverrides = new TreeMap<>();
    final Map<String, String> groupOverrides = new TreeMap<>();
    /** Free text boxes, panel letters and arrows placed on the figure, in points. */
    static final class Free {
        enum Kind { TEXT, ARROW }
        String id = java.util.UUID.randomUUID().toString().substring(0, 8);
        Kind kind = Kind.TEXT;
        double x, y, x2, y2;
        String text = "";
    }

    final List<Free> free = new ArrayList<>();

    /** formatting set by clicking elements of the figure; see {@link Style} */
    final Map<String, Style> styles = new TreeMap<>();

    Style style(Style.Part p, int tree, String id) {
        return Style.resolve(styles, p, tree, id);
    }
    final Set<String> highlights = new LinkedHashSet<>();
    /** Tip orders saved with a project (keys, top to bottom), restored on load. */
    final Map<Integer, List<String>> savedOrders = new LinkedHashMap<>();

    Settings() {
        trees[0].showData = true;
    }

    static String defaultFont() {
        String[] want = {"Liberation Sans", "Arial", "Helvetica Neue", "Helvetica", "DejaVu Sans"};
        try {
            Set<String> have = new LinkedHashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            for (String w : want) if (have.contains(w)) return w;
        } catch (Throwable ignored) {
            // headless without fonts
        }
        return "SansSerif";
    }

    static String fmtThreshold(double v, double reference) {
        if (reference <= 1.0 + 1e-9) return String.format(Locale.ROOT, "%.2f", v);
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((long) Math.rint(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }

    GroupStyle group(String name) {
        if (name == null) return null;
        for (GroupStyle g : groups) if (g.name.equals(name)) return g;
        return null;
    }

    GroupStyle ensureGroup(String name) {
        GroupStyle g = group(name);
        if (g == null) {
            g = new GroupStyle(name, PALETTE[groups.size() % PALETTE.length]);
            groups.add(g);
        }
        return g;
    }

    // ---------------- persistence ----------------

    /** Deep copy through the project format (used by undo and redo). */
    Settings copy() {
        Settings c = fromProperties(toProperties(null), null);
        c.savedOrders.clear();
        return c;
    }

    void save(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Properties p = toProperties(dir);
        storeSorted(p, file);
    }

    Properties toProperties(Path dir) {
        Properties p = new Properties();
        put(p, "", this, dir);
        for (int i = 0; i < MAX_TREES; i++) put(p, "tree" + Settings.LETTERS.charAt(i) + ".", trees[i], dir);
        for (int i = 0; i < groups.size(); i++) {
            GroupStyle g = groups.get(i);
            String k = String.format(Locale.ROOT, "group.%03d.", i);
            p.setProperty(k + "name", g.name);
            p.setProperty(k + "legend", g.legend);
            p.setProperty(k + "colour", hex(g.colour));
            p.setProperty(k + "shade", g.shade == null ? "none" : hex(g.shade));
            p.setProperty(k + "inLegend", String.valueOf(g.inLegend));
        }
        for (int i = 0; i < annotations.size(); i++) {
            Annotation a = annotations.get(i);
            String k = String.format(Locale.ROOT, "annotation.%03d.", i);
            p.setProperty(k + "tree", String.valueOf(Settings.LETTERS.charAt(a.tree)));
            p.setProperty(k + "type", a.type.name());
            p.setProperty(k + "taxa", a.taxa);
            p.setProperty(k + "text", a.text);
            p.setProperty(k + "colour", hex(a.colour));
            p.setProperty(k + "legend", a.legend);
            p.setProperty(k + "widthPt", String.valueOf(a.widthPt));
            if (a.type == AnnType.CLADE_SHADE) {
                if (!Double.isNaN(a.opacity)) p.setProperty(k + "opacity", String.valueOf(a.opacity));
                if (!a.fade) p.setProperty(k + "fade", "false");
            }
        }
        int i = 0;
        for (Map.Entry<String, String> e : displayOverrides.entrySet()) {
            p.setProperty(String.format(Locale.ROOT, "display.%04d.key", i), e.getKey());
            p.setProperty(String.format(Locale.ROOT, "display.%04d.value", i++), e.getValue());
        }
        i = 0;
        for (Map.Entry<String, String> e : groupOverrides.entrySet()) {
            p.setProperty(String.format(Locale.ROOT, "groupOf.%04d.key", i), e.getKey());
            p.setProperty(String.format(Locale.ROOT, "groupOf.%04d.value", i++), e.getValue());
        }
        i = 0;
        for (Free f : free) {
            String k = String.format(Locale.ROOT, "free.%04d.", i++);
            p.setProperty(k + "id", f.id);
            p.setProperty(k + "kind", f.kind.name());
            p.setProperty(k + "x", String.valueOf(f.x));
            p.setProperty(k + "y", String.valueOf(f.y));
            p.setProperty(k + "x2", String.valueOf(f.x2));
            p.setProperty(k + "y2", String.valueOf(f.y2));
            p.setProperty(k + "text", f.text);
        }
        i = 0;
        for (Map.Entry<String, Style> e : styles.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            p.setProperty(String.format(Locale.ROOT, "style.%04d.key", i), e.getKey());
            p.setProperty(String.format(Locale.ROOT, "style.%04d.value", i++), e.getValue().toString());
        }
        i = 0;
        for (String h : highlights) p.setProperty(String.format(Locale.ROOT, "highlight.%04d", i++), h);
        for (Map.Entry<Integer, List<String>> e : savedOrders.entrySet()) {
            List<String> keys = e.getValue();
            for (int j = 0; j < keys.size(); j++)
                p.setProperty(String.format(Locale.ROOT, "order%c.%04d", Settings.LETTERS.charAt(e.getKey()), j), keys.get(j));
        }
        return p;
    }

    static void storeSorted(Properties p, Path file) throws IOException {
        // store, then sort the entry lines so project files are readable and diff well
        java.io.StringWriter sw = new java.io.StringWriter();
        p.store(sw, "TangleTree project " + TangleTree.VERSION);
        List<String> head = new ArrayList<>(), body = new ArrayList<>();
        for (String line : sw.toString().split("\\R")) (line.startsWith("#") ? head : body).add(line);
        java.util.Collections.sort(body);
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            for (String l : head) w.write(l + "\n");
            for (String l : body) if (!l.isEmpty()) w.write(l + "\n");
        }
    }

    static Settings load(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        return fromProperties(p, file.toAbsolutePath().getParent());
    }

    static Settings fromProperties(Properties p, Path dir) {
        Settings s = new Settings();
        get(p, "", s, dir);
        for (int i = 0; i < MAX_TREES; i++) get(p, "tree" + Settings.LETTERS.charAt(i) + ".", s.trees[i], dir);
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "group.%03d.name", i)) != null; i++) {
            String k = String.format(Locale.ROOT, "group.%03d.", i);
            GroupStyle g = new GroupStyle(p.getProperty(k + "name"), color(p.getProperty(k + "colour"), Color.GRAY));
            g.legend = p.getProperty(k + "legend", g.name);
            String sh = p.getProperty(k + "shade", "none");
            g.shade = "none".equals(sh) ? null : color(sh, g.colour);
            g.inLegend = Boolean.parseBoolean(p.getProperty(k + "inLegend", "true"));
            s.groups.add(g);
        }
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "annotation.%03d.type", i)) != null; i++) {
            String k = String.format(Locale.ROOT, "annotation.%03d.", i);
            Annotation a = new Annotation();
            a.tree = Math.max(0, Settings.LETTERS.indexOf(p.getProperty(k + "tree", "B")));
            try {
                a.type = AnnType.valueOf(p.getProperty(k + "type"));
            } catch (IllegalArgumentException e) {
                continue;
            }
            a.taxa = p.getProperty(k + "taxa", "");
            a.text = p.getProperty(k + "text", "");
            a.colour = color(p.getProperty(k + "colour"), a.colour);
            a.legend = p.getProperty(k + "legend", "");
            a.widthPt = parseD(p.getProperty(k + "widthPt"), 2.2);
            a.opacity = parseD(p.getProperty(k + "opacity"), Double.NaN);
            a.fade = !"false".equalsIgnoreCase(p.getProperty(k + "fade", "true").strip());
            s.annotations.add(a);
        }
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "display.%04d.key", i)) != null; i++)
            s.displayOverrides.put(p.getProperty(String.format(Locale.ROOT, "display.%04d.key", i)),
                    p.getProperty(String.format(Locale.ROOT, "display.%04d.value", i), ""));
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "groupOf.%04d.key", i)) != null; i++)
            s.groupOverrides.put(p.getProperty(String.format(Locale.ROOT, "groupOf.%04d.key", i)),
                    p.getProperty(String.format(Locale.ROOT, "groupOf.%04d.value", i), ""));
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "free.%04d.id", i)) != null; i++) {
            String k = String.format(Locale.ROOT, "free.%04d.", i);
            Free f = new Free();
            f.id = p.getProperty(k + "id");
            try {
                f.kind = Free.Kind.valueOf(p.getProperty(k + "kind", "TEXT"));
                f.x = Double.parseDouble(p.getProperty(k + "x", "0"));
                f.y = Double.parseDouble(p.getProperty(k + "y", "0"));
                f.x2 = Double.parseDouble(p.getProperty(k + "x2", "0"));
                f.y2 = Double.parseDouble(p.getProperty(k + "y2", "0"));
            } catch (RuntimeException ignored) {
                // a damaged entry keeps its defaults
            }
            f.text = p.getProperty(k + "text", "");
            s.free.add(f);
        }
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "style.%04d.key", i)) != null; i++)
            s.styles.put(p.getProperty(String.format(Locale.ROOT, "style.%04d.key", i)),
                    Style.parse(p.getProperty(String.format(Locale.ROOT, "style.%04d.value", i), "")));
        for (int i = 0; p.getProperty(String.format(Locale.ROOT, "highlight.%04d", i)) != null; i++)
            s.highlights.add(p.getProperty(String.format(Locale.ROOT, "highlight.%04d", i)));
        for (int t = 0; t < MAX_TREES; t++) {
            List<String> keys = new ArrayList<>();
            for (int j = 0; ; j++) {
                String v = p.getProperty(String.format(Locale.ROOT, "order%c.%04d", Settings.LETTERS.charAt(t), j));
                if (v == null) break;
                keys.add(v);
            }
            if (!keys.isEmpty()) s.savedOrders.put(t, keys);
        }
        return s;
    }

    private static boolean isPathField(String name) {
        return name.equals("path") || name.endsWith("File");
    }

    private static void put(Properties p, String prefix, Object o, Path dir) {
        for (Field f : o.getClass().getDeclaredFields()) {
            int m = f.getModifiers();
            if (!Modifier.isPublic(m) || Modifier.isStatic(m) || Modifier.isFinal(m)) continue;
            try {
                Object v = f.get(o);
                String sv;
                if (v instanceof Color c) sv = hex(c);
                else if (v instanceof Enum<?> e) sv = e.name();
                else sv = String.valueOf(v);
                if (isPathField(f.getName()) && v instanceof String str && !str.isBlank() && !str.startsWith("demo:") && dir != null) {
                    try {
                        sv = dir.relativize(Path.of(str).toAbsolutePath()).toString().replace('\\', '/');
                    } catch (IllegalArgumentException ignored) {
                        sv = str;
                    }
                }
                p.setProperty(prefix + f.getName(), sv);
            } catch (IllegalAccessException ignored) {
                // public fields only
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void get(Properties p, String prefix, Object o, Path dir) {
        for (Field f : o.getClass().getDeclaredFields()) {
            int m = f.getModifiers();
            if (!Modifier.isPublic(m) || Modifier.isStatic(m) || Modifier.isFinal(m)) continue;
            String v = p.getProperty(prefix + f.getName());
            if (v == null) continue;
            try {
                Class<?> t = f.getType();
                if (t == double.class) f.setDouble(o, parseD(v, f.getDouble(o)));
                else if (t == int.class) f.setInt(o, (int) parseD(v, f.getInt(o)));
                else if (t == long.class) f.setLong(o, (long) parseD(v, f.getLong(o)));
                else if (t == boolean.class) f.setBoolean(o, Boolean.parseBoolean(v));
                else if (t == Color.class) f.set(o, color(v, (Color) f.get(o)));
                else if (t.isEnum()) f.set(o, Enum.valueOf((Class<Enum>) t, v));
                else if (t == String.class) {
                    if (isPathField(f.getName()) && !v.isBlank() && !v.startsWith("demo:") && dir != null) {
                        Path q = Path.of(v);
                        if (!q.isAbsolute()) v = dir.resolve(q).normalize().toString();
                    }
                    f.set(o, v);
                }
            } catch (Exception ignored) {
                // keep default on bad values
            }
        }
    }

    static double parseD(String v, double def) {
        if (v == null) return def;
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static String hex(Color c) {
        if (c == null) return "none";
        if (c.getAlpha() == 255) return String.format(Locale.ROOT, "#%06X", c.getRGB() & 0xFFFFFF);
        return String.format(Locale.ROOT, "#%08X", c.getRGB());
    }

    static Color color(String s, Color def) {
        if (s == null) return def;
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        try {
            if (s.length() == 6) return new Color(Integer.parseInt(s, 16));
            if (s.length() == 8) return new Color((int) Long.parseLong(s, 16), true);
        } catch (NumberFormatException ignored) {
            // fall through
        }
        return def;
    }
}
