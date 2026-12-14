package fi.helsinki.tangletree;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

/**
 * Loaded trees and their processed copies. Pipeline per tree: copy, read support, prune,
 * root ({@link #rooted}), collapse weak branches ({@link #resolved}), collapse groups into
 * triangles and order the tips ({@link #work}, the drawn tree).
 */
final class Session {
    Settings s;
    final Tree[] raw = new Tree[Settings.MAX_TREES];
    final Tree[] rooted = new Tree[Settings.MAX_TREES];
    final Tree[] resolved = new Tree[Settings.MAX_TREES];
    final Tree[] work = new Tree[Settings.MAX_TREES];
    /** Tips of the processed trees (including triangle tips), keyed by node identity. */
    final Map<Node, Taxa.Info> info = new IdentityHashMap<>();
    /** Tip info by raw label, per tree, for copies of the trees. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    final Map<String, Taxa.Info>[] byRaw = new Map[Settings.MAX_TREES];

    {
        for (int i = 0; i < byRaw.length; i++) byRaw[i] = new HashMap<>();
    }
    /** Every taxon in the loaded trees, by identity key. */
    final Map<String, Taxa.Info> allTaxa = new LinkedHashMap<>();
    /** Per identity key: in which trees the taxon has a tip that connects to the others. */
    final Map<String, boolean[]> presence = new HashMap<>();
    final List<String> messages = new ArrayList<>();
    /** Problems met while reading files; kept until the files are read again, so a rebuild cannot hide them. */
    final List<String> loadErrors = new ArrayList<>();
    /** Names in the association table that match no tip. */
    final List<String> assocMissing = new ArrayList<>();
    final long[] crossings = filled(Settings.MAX_TREES - 1);
    final double[] displacement = new double[Settings.MAX_TREES - 1];
    final Stats[] stats = new Stats[Settings.MAX_TREES];

    {
        java.util.Arrays.fill(displacement, -1);
        for (int i = 0; i < stats.length; i++) stats[i] = new Stats();
    }

    private static long[] filled(int n) {
        long[] a = new long[n];
        java.util.Arrays.fill(a, -1);
        return a;
    }
    /** Conflict class of drawn branches when conflict mapping is on. */
    final Map<Node, Compare.Kind> conflicts = new IdentityHashMap<>();
    /** Match keys of taxa that change position, per adjacent pair (0 = first and second tree). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    final Set<String>[] moving = new Set[Settings.MAX_TREES - 1];

    {
        for (int i = 0; i < moving.length; i++) moving[i] = new HashSet<>();
    }
    /** Branch annotations made from ILS test tables (rebuilt, not saved in the project). */
    final List<Settings.Annotation> ilsAnnotations = new ArrayList<>();
    /** cophylogeny test results for drawn pairs 1-2 and 2-3 (null until run) */
    final Cophylo.Result[] cophylo = new Cophylo.Result[Settings.MAX_TREES - 1];
    final int[] ilsFound = new int[Settings.MAX_TREES], ilsRows = new int[Settings.MAX_TREES];
    boolean manualRotations;
    int manualCollapses;
    Taxa taxa;

    /** What happened to each tree, for the methods text. */
    static final class Stats {
        int rawTips, drawnTips, collapsed, wedges, labelParts;
        /** Support as used: its name, the thresholds on the scale of the values, and where it came from. */
        String supportName = "support", supportKeyUsed;
        double weak = 0.70, strong = 0.95, maxSupport = Double.NaN;
        boolean percent;
        final List<String> prunedMissing = new ArrayList<>(), prunedUser = new ArrayList<>(), outgroup = new ArrayList<>();
        String outgroupWarning;
        boolean hasSupport;
    }

    Session(Settings s) {
        this.s = s;
    }

    int count() {
        int n = 0;
        for (int i = 0; i < Settings.MAX_TREES; i++) if (raw[i] != null) n = i + 1;
        return n;
    }

    /** Indices of loaded trees in left-to-right order. */
    List<Integer> loaded() {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < Settings.MAX_TREES; i++) if (raw[i] != null) l.add(i);
        return l;
    }

    /** Indices of trees that survived processing. */
    List<Integer> drawn() {
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < Settings.MAX_TREES; i++) if (work[i] != null) l.add(i);
        return l;
    }

    static String readText(String path) throws IOException {
        if (path.startsWith("demo:")) return Demo.resource(path.substring(5));
        Path p = Path.of(path);
        if (!Files.exists(p)) throw new IOException("file not found: " + path);
        byte[] b = Files.readAllBytes(p);
        String t;
        if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) t = new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE);
        else if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) t = new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE);
        else {
            t = new String(b, StandardCharsets.UTF_8);
            if (t.indexOf('\uFFFD') >= 0) t = new String(b, StandardCharsets.ISO_8859_1); // not UTF-8: Windows Latin 1
        }
        if (!t.isEmpty() && t.charAt(0) == '\uFEFF') t = t.substring(1); // byte-order mark from Notepad and Excel
        return t;
    }

    void load(int idx, String path) throws IOException {
        String text = readText(path);
        if (text.isBlank()) throw new IOException("the file is empty");
        String head = text.stripLeading();
        if (head.startsWith(">")) throw new IOException("this looks like a FASTA sequence file, not a tree (expected Newick or NEXUS)");
        if (head.startsWith("PK") || head.startsWith("%PDF")) throw new IOException("this is not a text file (expected a Newick or NEXUS tree)");
        List<Tree> trees;
        try {
            trees = NewickIO.parseAny(text);
        } catch (IOException | RuntimeException e) {
            String m = e.getMessage() == null ? e.toString() : e.getMessage();
            throw new IOException("could not read a tree (" + m + ")");
        }
        if (trees.isEmpty()) throw new IOException("no tree found (expected Newick or NEXUS)");
        int want = s.trees[idx].treeIndexInFile;
        if (want > trees.size()) throw new IOException("tree number " + want + " was asked for, but the file has " + trees.size());
        int k = Math.max(1, Math.min(trees.size(), want));
        Tree t = trees.get(k - 1);
        if (t.root == null || t.leaves().isEmpty()) throw new IOException("the tree has no tips");
        t.labelsToAttributes();
        raw[idx] = t;
        s.trees[idx].path = path;
        if (s.trees[idx].title.isBlank()) {
            String nm = path.startsWith("demo:") ? path.substring(5) : Path.of(path).getFileName().toString();
            s.trees[idx].title = nm.replaceFirst("\\.[^.]+$", "");
        }
    }

    void unload(int idx) {
        raw[idx] = null;
        work[idx] = null;
        s.trees[idx].path = "";
        java.util.Arrays.fill(cophylo, null);
    }

    /** Load every tree path in the settings. Errors are collected in messages. */
    void loadAll() {
        java.util.Arrays.fill(cophylo, null);
        loadErrors.clear();
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            raw[i] = null;
            String p = s.trees[i].path;
            if (p == null || p.isBlank()) continue;
            try {
                load(i, p);
            } catch (IOException e) {
                String f = p.startsWith("demo:") ? p.substring(5) : Path.of(p).getFileName().toString();
                loadErrors.add("Tree " + Settings.LETTERS.charAt(i) + " (" + f + "): " + e.getMessage());
            }
        }
    }

    private static final String EXACT = "\u0001";

    /** Messages that point to a likely mistake in the input, as opposed to notes on what was done. */
    static boolean isWarning(String m) {
        return m.contains("found in no tree") || m.contains("repeated tip labels") || m.contains("no node carries")
                || m.contains("share no taxa") || m.startsWith("Mapping file") || m.startsWith("Association file") || m.contains("could not");
    }

    /** Number of taxa (match keys) that drawn trees i and j share. */
    int shared(int i, int j) {
        if (work[i] == null || work[j] == null) return 0;
        Function<Node, Set<String>> mk = matchFn();
        Set<String> a = new HashSet<>();
        for (Node l : work[i].leaves()) a.addAll(mk.apply(l));
        int n = 0;
        Set<String> b = new HashSet<>();
        for (Node l : work[j].leaves()) b.addAll(mk.apply(l));
        for (String k : b) if (a.contains(k)) n++;
        return n;
    }

    /** Problems that make a tanglegram meaningless: unread files, trees with no tips left, neighbours sharing nothing. */
    List<String> fatalProblems() {
        List<String> out = new ArrayList<>(loadErrors);
        for (String m : messages) if (m.endsWith("every tip was pruned")) out.add(m + " (it shares no taxa with the other trees; check the tip labels or the mapping table)");
        List<Integer> d = drawn();
        for (int k = 0; k + 1 < d.size(); k++)
            if (shared(d.get(k), d.get(k + 1)) == 0)
                out.add("Trees " + Settings.LETTERS.charAt(d.get(k)) + " and " + Settings.LETTERS.charAt(d.get(k + 1))
                        + " share no taxa, so no connectors can be drawn (check the tip labels, the mapping table or the association table)");
        return out;
    }

    /** The subtitle drawn under tree i: the user's text, or the collapse rule when support was found and used. */
    String subtitle(int i) {
        Settings.TreeSettings ts = s.trees[i];
        if (!ts.autoSubtitle) return ts.subtitle;
        Stats st = stats[i];
        if (!ts.collapse || st == null || !st.hasSupport) return "";
        return "branches with " + st.supportName + " < " + Settings.fmtThreshold(st.weak, st.weak) + " collapsed";
    }

    /** Comment keys tried, in order, when the node labels hold no numbers: ASTRAL, BEAST, MrBayes and common names. */
    private static final String[][] SUPPORT_KEYS = {
            {"pp1", "LPP"}, {"posterior", "PP"}, {"prob", "PP"}, {"PP", "PP"}, {"support", "support"}, {"bootstrap", "BS"}};

    /**
     * Read support values into t and work out what they are: the source (label part or comment key), the
     * scale (0 to 1 or 0 to 100, with the thresholds put on the same scale) and, when the name is left
     * blank, a name that follows from the source.
     */
    private void readSupport(int i, Tree t, Settings.TreeSettings ts) {
        Stats st = stats[i];
        String key = ts.supportKey.strip();
        String autoName = null;
        if (!key.isEmpty()) {
            t.parseSupport(key);
            st.supportKeyUsed = key;
            st.labelParts = 1;
            if (!t.hasSupport()) messages.add(name(i) + ": no node carries a " + key + " annotation, so no support is shown");
        } else {
            t.parseSupport(ts.supportComponent.index());
            st.labelParts = t.labelParts();
            if (t.hasSupport()) {
                if (st.labelParts == 2) autoName = ts.supportComponent == Settings.SupportComponent.FIRST ? "SH-aLRT" : "UFBoot";
            } else {
                for (String[] k : SUPPORT_KEYS) {
                    t.parseSupport(k[0]);
                    if (t.hasSupport()) {
                        st.supportKeyUsed = k[0];
                        st.labelParts = 1;
                        autoName = k[1];
                        messages.add(name(i) + ": support read from the " + k[0] + " annotations"
                                + (k[0].equals("pp1") ? " (ASTRAL local posterior probability)" : ""));
                        break;
                    }
                }
            }
        }
        st.hasSupport = t.hasSupport();
        double max = Double.NaN, min = Double.NaN;
        for (Node n : t.internalNodes()) {
            if (Double.isNaN(n.support)) continue;
            max = Double.isNaN(max) ? n.support : Math.max(max, n.support);
            min = Double.isNaN(min) ? n.support : Math.min(min, n.support);
        }
        st.maxSupport = max;
        st.percent = !Double.isNaN(max) && max > 1.0 + 1e-9;
        st.weak = ts.weak;
        st.strong = ts.strong;
        if (st.hasSupport) {
            if (st.percent && ts.strong <= 1.0 + 1e-9) {
                st.weak = ts.weak * 100;
                st.strong = ts.strong * 100;
            } else if (!st.percent && ts.weak > 1.0 + 1e-9) {
                st.weak = ts.weak / 100;
                st.strong = ts.strong / 100;
            }
            boolean defaults = Math.abs(ts.weak - 0.70) < 1e-9 && Math.abs(ts.strong - 0.95) < 1e-9;
            if (st.weak != ts.weak && !defaults)
                messages.add(name(i) + ": support values run from " + Settings.fmtThreshold(min, max) + " to " + Settings.fmtThreshold(max, max)
                        + ", so the thresholds " + Settings.fmtThreshold(ts.weak, ts.weak) + " and " + Settings.fmtThreshold(ts.strong, ts.strong)
                        + " were applied as " + Settings.fmtThreshold(st.weak, st.weak) + " and " + Settings.fmtThreshold(st.strong, st.strong));
        }
        if (autoName == null) autoName = st.percent ? "BS" : "PP";
        st.supportName = ts.supportName.isBlank() ? autoName : ts.supportName.strip();
    }

    Function<Node, String> keyFn() {
        return n -> {
            Taxa.Info i = info.get(n);
            return i != null ? i.key : n.label;
        };
    }

    /** Match keys of a drawn tip. */
    Function<Node, Set<String>> matchFn() {
        return n -> {
            Taxa.Info i = info.get(n);
            return i != null ? i.match : Set.of(Taxa.norm(String.valueOf(n.label)));
        };
    }

    /** Match keys of a tip in any copy of tree t (looked up by raw label). */
    Set<String> matchOf(int t, Node leaf) {
        Taxa.Info i = info.get(leaf);
        if (i == null) i = byRaw[t].get(leaf.label);
        return i != null ? i.match : Set.of(Taxa.norm(String.valueOf(leaf.label)));
    }

    Taxa.Info infoOf(int t, Node leaf) {
        Taxa.Info i = info.get(leaf);
        return i != null ? i : byRaw[t].get(leaf.label);
    }

    private static String name(int i) {
        return "Tree " + Settings.LETTERS.charAt(i);
    }

    /**
     * Rebuild the processed trees from the raw ones. With reorder the tips are untangled
     * again; otherwise the previous order is kept as closely as possible.
     */
    void rebuild(boolean reorder) {
        messages.clear();
        messages.addAll(loadErrors);
        int known = s.groups.size();
        // previous positions, by match key, to keep the order when only display options change
        Map<Integer, Map<String, Double>> previous = new HashMap<>();
        for (int i = 0; i < Settings.MAX_TREES; i++) if (work[i] != null) previous.put(i, Untangle.meanRows(work[i], matchFn()));
        Map<Integer, List<String>> saved = new HashMap<>(s.savedOrders);
        if (!saved.isEmpty()) {
            s.savedOrders.clear();
            reorder = false;
        }
        String mappingText = null, assocText = null;
        try {
            mappingText = Taxa.readMapping(s.mappingFile);
        } catch (IOException e) {
            messages.add("Mapping file: " + e.getMessage());
        }
        try {
            assocText = Taxa.readMapping(s.associationFile);
        } catch (IOException e) {
            messages.add("Association file: " + e.getMessage());
        }
        taxa = new Taxa(s, mappingText);
        if (taxa.warning != null) messages.add(taxa.warning);
        info.clear();
        allTaxa.clear();
        presence.clear();
        conflicts.clear();
        for (Map<String, Taxa.Info> m : byRaw) m.clear();
        for (Set<String> m : moving) m.clear();
        manualCollapses = 0;
        if (reorder) manualRotations = false;

        // 1. copy, read support, resolve tips
        List<Integer> idx = loaded();
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            work[i] = rooted[i] = resolved[i] = null;
            stats[i] = new Stats();
        }
        for (int i : idx) {
            Tree t = raw[i].copy();
            Settings.TreeSettings ts = s.trees[i];
            readSupport(i, t, ts);
            stats[i].rawTips = t.leaves().size();
            Map<String, Integer> seen = new HashMap<>();
            for (Node l : t.leaves()) seen.merge(l.label == null ? "" : l.label, 1, Integer::sum);
            List<String> dups = new ArrayList<>();
            for (Map.Entry<String, Integer> e : seen.entrySet()) if (e.getValue() > 1) dups.add("'" + e.getKey() + "' (" + e.getValue() + " times)");
            if (!dups.isEmpty()) {
                java.util.Collections.sort(dups);
                messages.add(name(i) + ": repeated tip labels " + String.join(", ", dups.subList(0, Math.min(5, dups.size())))
                        + (dups.size() > 5 ? " and " + (dups.size() - 5) + " more" : "") + "; each copy is drawn and linked as the same taxon");
            }
            for (Node l : t.leaves()) {
                Taxa.Info in = taxa.resolve(l.label);
                info.put(l, in);
                byRaw[i].putIfAbsent(l.label, in);
                allTaxa.putIfAbsent(in.key, in);
            }
            work[i] = t;
        }
        // 2. association table: each row joins the tips named on it
        List<List<String>> assoc = Taxa.readAssociations(assocText);
        Set<String> knownNames = new HashSet<>();
        for (int i : idx)
            for (Node l : work[i].leaves()) {
                Taxa.Info in = info.get(l);
                knownNames.add(in.raw);
                knownNames.add(Taxa.plain(in.display));
                knownNames.add(in.key);
            }
        Set<String> missing = new java.util.TreeSet<>();
        int badRows = 0;
        for (int r = 0; r < assoc.size(); r++) {
            Set<String> names = new HashSet<>(assoc.get(r));
            if (r == 0) {
                boolean anyKnown = false;
                for (String nm : names) anyKnown |= knownNames.contains(nm);
                if (!anyKnown) continue; // a header row such as "host, parasite"
            }
            boolean bad = false;
            for (String nm : names) if (!nm.isBlank() && !knownNames.contains(nm)) { missing.add(nm); bad = true; }
            if (bad) badRows++;
            String k = "#assoc" + r;
            for (int i : idx)
                for (Node l : work[i].leaves()) {
                    Taxa.Info in = info.get(l);
                    if (names.contains(in.raw) || names.contains(Taxa.plain(in.display)) || names.contains(in.key)) in.match.add(k);
                }
        }
        assocMissing.clear();
        assocMissing.addAll(missing);
        if (!missing.isEmpty()) {
            List<String> ml = new ArrayList<>(missing);
            messages.add("Association table: " + badRows + (badRows == 1 ? " row names" : " rows name") + " tips found in no tree: "
                    + String.join(", ", ml.subList(0, Math.min(6, ml.size()))) + (ml.size() > 6 ? " and " + (ml.size() - 6) + " more" : ""));
        }
        // 3. which trees each match key occurs in
        Map<String, boolean[]> keyTrees = new HashMap<>();
        for (int i : idx)
            for (Node l : work[i].leaves())
                for (String k : info.get(l).match) keyTrees.computeIfAbsent(k, x -> new boolean[Settings.MAX_TREES])[i] = true;
        for (int i : idx)
            for (Node l : work[i].leaves()) {
                Taxa.Info in = info.get(l);
                boolean[] p = presence.computeIfAbsent(in.key, x -> new boolean[Settings.MAX_TREES]);
                for (String k : in.match) {
                    boolean[] kt = keyTrees.get(k);
                    for (int j = 0; j < Settings.MAX_TREES; j++) p[j] |= kt[j];
                }
            }
        // 4. pruning: explicit lists, then taxa without a partner in every other tree
        for (int i : idx) {
            Set<String> drop = tokens(s.trees[i].prune);
            Tree t = work[i];
            Stats st = stats[i];
            final int ti = i;
            t.prune(l -> {
                Taxa.Info in = info.get(l);
                if (matches(l, drop)) {
                    st.prunedUser.add(Taxa.plain(in.display));
                    return true;
                }
                if (s.keepSharedOnly && idx.size() > 1 && !connectsToAll(in, ti, idx, keyTrees)) {
                    st.prunedMissing.add(Taxa.plain(in.display));
                    return true;
                }
                return false;
            });
            if (t.root == null) {
                messages.add(name(i) + ": every tip was pruned");
                work[i] = null;
                continue;
            }
            int n = st.prunedUser.size() + st.prunedMissing.size();
            if (n > 0) messages.add(name(i) + ": " + n + (n == 1 ? " tip" : " tips") + " pruned");
        }
        // 5. rooting, collapsing and triangles
        Map<Integer, Set<Node>> og = new HashMap<>();
        for (int i : idx) {
            Tree t = work[i];
            if (t == null) continue;
            Settings.TreeSettings ts = s.trees[i];
            Set<String> ogTok = tokens(ts.outgroup);
            if (!ogTok.isEmpty()) {
                List<Node> ogNodes = new ArrayList<>();
                for (Node l : t.leaves()) if (matches(l, ogTok)) ogNodes.add(l);
                String w = t.rootWithOutgroup(ogNodes);
                stats[i].outgroupWarning = w;
                if (w != null) messages.add(name(i) + ": " + w);
                for (Node l : ogNodes) stats[i].outgroup.add(Taxa.plain(info.get(l).display));
                og.put(i, new HashSet<>(ogNodes));
            }
            rooted[i] = t.copy();
            if (ts.collapse) {
                int n = t.collapseBelow(stats[i].weak);
                stats[i].collapsed = n;
                if (n > 0) messages.add(name(i) + ": " + n + (n == 1 ? " branch" : " branches") + " collapsed ("
                        + stats[i].supportName + " < " + Settings.fmtThreshold(stats[i].weak, stats[i].weak) + ")");
            }
            if (!ts.collapseClades.isBlank()) {
                Set<String> want = new HashSet<>(List.of(ts.collapseClades.split("\n")));
                for (Node nd : t.internalNodes())
                    if (nd != t.root && nd.parent != null && want.contains(Style.clade(nd))) t.collapse(nd);
            }
            resolved[i] = t.copy();
            if (ts.wedges) {
                stats[i].wedges = makeWedges(t, i, Math.max(2, ts.wedgeMinTips));
                if (stats[i].wedges > 0) messages.add(name(i) + ": " + stats[i].wedges + " groups drawn as triangles");
            }
            stats[i].drawnTips = t.leaves().size();
        }
        // 6. groups (new ones are ordered and coloured by where they first appear, after untangling)
        for (Taxa.Info in : allTaxa.values()) if (in.group != null) s.ensureGroup(in.group);
        // 7. tip order
        if (reorder) untangle(og);
        else {
            for (int i : idx) {
                if (work[i] == null) continue;
                Map<String, Double> pos = previous.get(i);
                List<String> sv = saved.get(i);
                if (sv != null) {
                    // a saved order: each tip goes back to its own row; tips new to the tree follow their match keys
                    Map<String, Double> p = new HashMap<>();
                    for (int r = 0; r < sv.size(); r++) {
                        p.putIfAbsent(EXACT + sv.get(r), (double) r);
                        Taxa.Info in = allTaxa.get(sv.get(r));
                        if (in != null) for (String k : in.match) p.putIfAbsent(k, (double) r);
                    }
                    Function<Node, String> key = keyFn();
                    Function<Node, Set<String>> match = matchFn();
                    Untangle.orderBy(work[i], p, n -> {
                        String k = EXACT + key.apply(n);
                        return p.containsKey(k) ? Set.of(k) : match.apply(n);
                    });
                } else if (pos != null) Untangle.orderBy(work[i], pos, matchFn());
                else if (s.untangle != Settings.UntangleMethod.AS_INPUT) Tree.ladderize(work[i].root, true);
                if (s.outgroupLast) Untangle.outgroupLast(work[i], og.get(i));
            }
        }
        orderNewGroups(known);
        readIls();
        updateCrossings();
        List<Integer> dd = drawn();
        for (int k = 0; k + 1 < dd.size(); k++)
            if (shared(dd.get(k), dd.get(k + 1)) == 0)
                messages.add("Trees " + Settings.LETTERS.charAt(dd.get(k)) + " and " + Settings.LETTERS.charAt(dd.get(k + 1)) + " share no taxa");
        Compare.annotate(this);
    }

    /** Turn each tree's ILS test table into branch annotations. */
    /** Runs the cophylogeny tests for every drawn pair; errors go to messages. */
    void runCophylo(java.util.function.DoubleConsumer progress) {
        int pairs = Math.max(0, drawn().size() - 1);
        for (int k = 0; k < cophylo.length; k++) {
            cophylo[k] = null;
            if (k >= pairs) continue;
            final int kk = k;
            try {
                cophylo[k] = Cophylo.run(this, k, x -> { if (progress != null) progress.accept((kk + x) / pairs); });
            } catch (IllegalArgumentException e) {
                messages.add("Cophylogeny tests, pair " + (k + 1) + ": " + e.getMessage());
            }
        }
    }

    void readIls() {
        ilsAnnotations.clear();
        java.util.Arrays.fill(ilsFound, 0);
        java.util.Arrays.fill(ilsRows, 0);
        if (!s.showIls) return;
        for (int i : drawn()) {
            String f = s.trees[i].ilsFile;
            if (f == null || f.isBlank()) continue;
            Ils.Table t;
            try {
                t = Ils.parse(readText(f));
            } catch (IOException e) {
                messages.add(name(i) + " ILS table: " + e.getMessage());
                continue;
            }
            if (t.warning != null) messages.add(name(i) + ": " + t.warning);
            for (Ils.Row r : t.rows) {
                ilsRows[i]++;
                if (Renderer.findClade(this, work[i], r.taxa(), true) == null) continue;
                ilsFound[i]++;
                ilsAnnotations.add(s.ilsAnnotation(i, r.taxa(), r.percent(), r.flagged()));
            }
            messages.add(name(i) + ": " + ilsFound[i] + " of " + ilsRows[i] + " tested branches found"
                    + (t.skipped > 0 ? " (" + t.skipped + " untested rows skipped)" : ""));
        }
    }

    private void orderNewGroups(int known) {
        if (s.groups.size() - known < 2 || drawn().isEmpty()) return;
        List<String> seen = new ArrayList<>();
        for (int i : drawn())
            for (Node l : work[i].leaves()) {
                Taxa.Info in = info.get(l);
                List<Taxa.Info> parts = in != null && in.members != null ? in.members : in == null ? List.of() : List.of(in);
                for (Taxa.Info p : parts) if (p.group != null && !seen.contains(p.group)) seen.add(p.group);
            }
        List<Settings.GroupStyle> fresh = new ArrayList<>(s.groups.subList(known, s.groups.size()));
        fresh.sort((x, y) -> Integer.compare(rank(seen, x.name), rank(seen, y.name)));
        for (int k = 0; k < fresh.size(); k++) {
            Settings.GroupStyle g = fresh.get(k);
            g.colour = Settings.PALETTE[(known + k) % Settings.PALETTE.length];
            g.shade = g.colour;
            s.groups.set(known + k, g);
        }
    }

    private static int rank(List<String> seen, String g) {
        int i = seen.indexOf(g);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    private boolean connectsToAll(Taxa.Info in, int self, List<Integer> idx, Map<String, boolean[]> keyTrees) {
        for (int j : idx) {
            if (j == self) continue;
            boolean ok = false;
            for (String k : in.match) if (keyTrees.get(k)[j]) { ok = true; break; }
            if (!ok) return false;
        }
        return true;
    }

    /** Replace maximal clades whose tips share one group by a single triangle tip. */
    private int makeWedges(Tree t, int ti, int minTips) {
        int made = 0;
        List<Node> stack = new ArrayList<>();
        stack.add(t.root);
        while (!stack.isEmpty()) {
            Node n = stack.remove(stack.size() - 1);
            if (n.isLeaf()) continue;
            List<Node> leaves = n.leaves();
            String g = info.get(leaves.get(0)).group;
            boolean same = g != null && n != t.root;
            for (Node l : leaves) if (!same || !g.equals(info.get(l).group)) { same = false; break; }
            if (same && leaves.size() >= minTips) {
                Node w = new Node();
                w.wedge = leaves;
                w.wedgeClade = n;
                w.label = g;
                w.length = n.length;
                w.support = n.support;
                w.attrs = n.attrs;
                int depth = 0;
                Map<Node, Integer> h = new IdentityHashMap<>();
                for (Node d : n.postorder()) {
                    int hh = 0;
                    for (Node c : d.children) hh = Math.max(hh, h.get(c) + 1);
                    h.put(d, hh);
                }
                depth = h.get(n);
                double len = 0;
                for (Node l : leaves) {
                    double d = 0;
                    for (Node p = l; p != n; p = p.parent) if (!Double.isNaN(p.length)) d += p.length;
                    len = Math.max(len, d);
                }
                w.wedgeDepth = depth;
                w.wedgeLength = len;
                Node p = n.parent;
                p.children.set(p.children.indexOf(n), w);
                w.parent = p;
                Taxa.Info wi = new Taxa.Info();
                Settings.GroupStyle gs = s.ensureGroup(g);
                String legend = gs.legend == null || gs.legend.isBlank() ? g : gs.legend;
                wi.raw = g;
                wi.key = "triangle|" + Settings.LETTERS.charAt(ti) + "|" + Taxa.plain(info.get(leaves.get(0)).display);
                wi.display = (s.legendGroupsItalic ? "*" + legend + "*" : legend) + " (" + leaves.size() + ")";
                wi.group = g;
                wi.members = new ArrayList<>();
                for (Node l : leaves) {
                    Taxa.Info li = info.get(l);
                    wi.members.add(li);
                    wi.match.addAll(li.match);
                    wi.highlighted |= li.highlighted;
                }
                info.put(w, wi);
                made++;
            } else stack.addAll(n.children);
        }
        return made;
    }

    void untangle() {
        Map<Integer, Set<Node>> og = new HashMap<>();
        for (int i : drawn()) {
            Set<String> ogTok = tokens(s.trees[i].outgroup);
            Set<Node> nodes = new HashSet<>();
            for (Node l : work[i].leaves()) {
                if (matches(l, ogTok)) nodes.add(l);
                if (l.wedge != null) for (Node m : l.wedge) if (matches(m, ogTok)) nodes.add(m);
            }
            og.put(i, nodes);
        }
        manualRotations = false;
        untangle(og);
        updateCrossings();
        Compare.annotate(this);
    }

    private void fixOutgroups(List<Integer> idx, Map<Integer, Set<Node>> og) {
        if (!s.outgroupLast) return;
        for (int i : idx) Untangle.outgroupLast(work[i], og.get(i));
    }

    private void untangle(Map<Integer, Set<Node>> og) {
        List<Integer> idx = drawn();
        if (idx.isEmpty()) return;
        Function<Node, Set<String>> mk = matchFn();
        switch (s.untangle) {
            case AS_INPUT -> {
                return;
            }
            case LADDERIZE -> {
                for (int i : idx) Tree.ladderize(work[i].root, true);
                fixOutgroups(idx, og);
            }
            case REFERENCE -> {
                int r = idx.contains(s.referenceTree) ? s.referenceTree : idx.get(0);
                Tree ref = work[r];
                Map<String, Double> filePos = tipOrderFromFile();
                if (filePos != null) {
                    Map<String, Double> pos = new HashMap<>();
                    for (Node l : ref.leaves()) {
                        Taxa.Info in = info.get(l);
                        List<Taxa.Info> parts = in.members != null ? in.members : List.of(in);
                        for (Taxa.Info pi : parts) {
                            Double p = firstNonNull(filePos.get(pi.key), filePos.get(Taxa.plain(pi.display)), filePos.get(pi.raw));
                            if (p != null) for (String k : pi.match) pos.putIfAbsent(k, p);
                        }
                    }
                    Untangle.orderBy(ref, pos, mk);
                } else if (s.ladderizeReference) Tree.ladderize(ref.root, true);
                if (s.outgroupLast) Untangle.outgroupLast(ref, og.get(r));
                List<Integer> free = new ArrayList<>(idx);
                free.remove(Integer.valueOf(r));
                // free trees in order of distance from the reference
                int ri = idx.indexOf(r);
                free.sort((x, y) -> Integer.compare(Math.abs(idx.indexOf(x) - ri), Math.abs(idx.indexOf(y) - ri)));
                for (int i : free) Tree.ladderize(work[i].root, true);
                optimise(idx, free, og, 0);
            }
            case MINIMISE -> {
                Random rnd = new Random(s.seed);
                Map<Integer, Map<String, Double>> best = null;
                double[] bestScore = null;
                int starts = Math.max(1, s.restarts);
                for (int run = 0; run < starts; run++) {
                    for (int i : idx) {
                        if (run == 0) Tree.ladderize(work[i].root, true);
                        else Untangle.shuffle(work[i], rnd);
                    }
                    fixOutgroups(idx, og);
                    optimise(idx, new ArrayList<>(idx), og, run);
                    double[] sc = score(idx);
                    if (bestScore == null || less(sc, bestScore)) {
                        bestScore = sc;
                        best = new HashMap<>();
                        for (int i : idx) best.put(i, Untangle.meanRows(work[i], mk));
                    }
                }
                for (int i : idx) Untangle.orderBy(work[i], best.get(i), mk);
                fixOutgroups(idx, og);
            }
        }
    }

    /**
     * Phase 1 chains outwards: each free tree is solved against the neighbours already settled.
     * Phase 2 solves each free tree against all its neighbours in turn; every step is exact for that
     * tree, so the total never rises, and it stops when a full round brings no gain.
     */
    private void optimise(List<Integer> idx, List<Integer> free, Map<Integer, Set<Node>> og, int run) {
        Function<Node, Set<String>> mk = matchFn();
        Set<Integer> settled = new HashSet<>(idx);
        settled.removeAll(free);
        if (settled.isEmpty()) settled.add(free.get(0));
        for (int i : free) {
            if (settled.contains(i)) continue;
            List<Tree> nb = new ArrayList<>();
            int p = idx.indexOf(i);
            if (p > 0 && settled.contains(idx.get(p - 1))) nb.add(work[idx.get(p - 1)]);
            if (p + 1 < idx.size() && settled.contains(idx.get(p + 1))) nb.add(work[idx.get(p + 1)]);
            if (nb.isEmpty()) continue;
            step(i, nb, og, mk);
            settled.add(i);
        }
        double[] last = score(idx);
        for (int it = 0; it < Math.max(1, s.iterations); it++) {
            for (int i : free) {
                List<Tree> nb = neighbours(idx, i);
                if (!nb.isEmpty()) step(i, nb, og, mk);
            }
            double[] sc = score(idx);
            if (!less(sc, last)) break;
            last = sc;
        }
    }

    private void step(int i, List<Tree> nb, Map<Integer, Set<Node>> og, Function<Node, Set<String>> mk) {
        Untangle.exactOneSided(work[i], nb, mk, false);
        if (s.outgroupLast) Untangle.outgroupLast(work[i], og.get(i));
        if (s.objective == Settings.Objective.DISPLACEMENT)
            Untangle.refineDisplacement(work[i], nb, mk, s.outgroupLast && og.get(i) != null && !og.get(i).isEmpty(), 3);
    }

    /** Objective then the other measure as a tie-breaker. */
    private double[] score(List<Integer> idx) {
        long c = 0;
        double d = 0;
        Function<Node, Set<String>> mk = matchFn();
        for (int k = 0; k + 1 < idx.size(); k++) {
            c += Untangle.crossings(work[idx.get(k)], work[idx.get(k + 1)], mk);
            d += Untangle.displacement(work[idx.get(k)], work[idx.get(k + 1)], mk);
        }
        return s.objective == Settings.Objective.DISPLACEMENT ? new double[]{d, c} : new double[]{c, d};
    }

    private static boolean less(double[] a, double[] b) {
        return a[0] < b[0] - 1e-9 || (Math.abs(a[0] - b[0]) <= 1e-9 && a[1] < b[1] - 1e-9);
    }

    private List<Tree> neighbours(List<Integer> idx, int i) {
        int p = idx.indexOf(i);
        List<Tree> nb = new ArrayList<>();
        if (p > 0) nb.add(work[idx.get(p - 1)]);
        if (p + 1 < idx.size()) nb.add(work[idx.get(p + 1)]);
        return nb;
    }

    void updateCrossings() {
        java.util.Arrays.fill(crossings, -1);
        java.util.Arrays.fill(displacement, -1);
        List<Integer> idx = drawn();
        for (int k = 0; k + 1 < idx.size(); k++) {
            crossings[k] = Untangle.crossings(work[idx.get(k)], work[idx.get(k + 1)], matchFn());
            displacement[k] = Untangle.displacement(work[idx.get(k)], work[idx.get(k + 1)], matchFn());
        }
    }

    private Map<String, Double> tipOrderFromFile() {
        if (s.tipOrderFile == null || s.tipOrderFile.isBlank()) return null;
        try {
            List<String> lines = readText(s.tipOrderFile).lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
            Map<String, Double> pos = new HashMap<>();
            for (int i = 0; i < lines.size(); i++) pos.putIfAbsent(Taxa.plain(lines.get(i)), (double) i);
            return pos;
        } catch (IOException e) {
            messages.add("Tip order file: " + e.getMessage());
            return null;
        }
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... v) {
        for (T x : v) if (x != null) return x;
        return null;
    }

    /** Split a list of taxa typed by the user (semicolons, commas or new lines). */
    static Set<String> tokens(String s) {
        Set<String> out = new LinkedHashSet<>();
        if (s == null) return out;
        for (String t : s.split("[;\\n,]")) {
            String x = t.strip();
            if (!x.isEmpty()) out.add(x);
        }
        return out;
    }

    boolean matches(Node leaf, Set<String> tok) {
        if (tok.isEmpty()) return false;
        Taxa.Info in = info.get(leaf);
        if (in == null) return tok.contains(leaf.label);
        return tok.contains(in.key) || tok.contains(in.raw) || tok.contains(in.display) || tok.contains(Taxa.plain(in.display));
    }

    /** Write the processed trees as Newick files (support labels and comments as read). */
    List<Path> exportTrees(Path dir) throws IOException {
        Files.createDirectories(dir);
        List<Path> out = new ArrayList<>();
        for (int i : drawn()) {
            String base = s.trees[i].title.isBlank() ? "tree" + Settings.LETTERS.charAt(i) : s.trees[i].title;
            base = base.replaceAll("[^A-Za-z0-9._-]+", "_");
            Path p = dir.resolve(String.format("%c_%s_processed.tre", Settings.LETTERS.charAt(i), base));
            Files.writeString(p, NewickIO.write(work[i], true, true) + "\n", StandardCharsets.UTF_8);
            out.add(p);
            Path u = dir.resolve(String.format("%c_%s_rooted_uncollapsed.tre", Settings.LETTERS.charAt(i), base));
            Files.writeString(u, NewickIO.write(rooted[i], true, true) + "\n", StandardCharsets.UTF_8);
            out.add(u);
            Path o = dir.resolve(String.format("%c_%s_tip_order.txt", Settings.LETTERS.charAt(i), base));
            StringBuilder sb = new StringBuilder();
            for (Node l : work[i].leaves()) {
                if (l.wedge != null) for (Node m : l.wedge) sb.append(Taxa.plain(info.get(m).display)).append('\n');
                else sb.append(Taxa.plain(info.get(l).display)).append('\n');
            }
            Files.writeString(o, sb.toString(), StandardCharsets.UTF_8);
            out.add(o);
        }
        Path m = dir.resolve("methods_and_caption.txt");
        Methods.Text t = Methods.build(this);
        Files.writeString(m, "METHODS\n\n" + t.methods() + "\n\nFIGURE CAPTION\n\n" + t.caption() + "\n", StandardCharsets.UTF_8);
        out.add(m);
        return out;
    }
}
