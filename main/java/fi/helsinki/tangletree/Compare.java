package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Tree comparison on the taxa two trees share one to one: Robinson–Foulds and its information
 * theoretic form, quartet distance, clustering information distance, and conflict classes for
 * every branch (Smith 2020 for the information measures).
 */
final class Compare {
    private Compare() {}

    enum Kind {
        CONCORDANT("Present in both trees"), UNRESOLVED("Not resolved in the other tree"),
        SOFT("Conflict, weakly supported"), HARD("Conflict, supported in both trees");
        final String label;
        Kind(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    /**
     * Taxa two trees share one to one, as indices into a common list. Each tip is paired with at
     * most one tip of the other tree, through a key that occurs once in each tree.
     */
    static final class Universe {
        final List<String> keys = new ArrayList<>();
        final Map<String, Integer> index = new HashMap<>();
        final Map<Integer, Map<String, Integer>> byTree = new HashMap<>();

        int size() {
            return keys.size();
        }
    }

    record Split(BitSet bits, double support) {}

    static final class Metrics {
        int a, b, taxa, splitsA, splitsB, common;
        double rf, nrf, irf, nirf, cid, ncid, quartet, quartetUnresolved;
        boolean quartetSampled;
    }

    static final class ConflictRow {
        int tree, reference;
        Kind kind;
        String taxa;
        double support, opposing;
        int size;
    }

    static Universe universe(Session ses, int ta, Tree a, int tb, Tree b) {
        Map<String, Integer> ca = keyCounts(ses, ta, a), cb = keyCounts(ses, tb, b);
        Map<String, String> tipOfKeyB = new HashMap<>();
        for (Node l : realTips(b)) for (String k : ses.matchOf(tb, l)) tipOfKeyB.put(k, l.label);
        Universe u = new Universe();
        Map<String, Integer> ma = new HashMap<>(), mb = new HashMap<>();
        java.util.Set<String> usedB = new java.util.HashSet<>();
        for (Node l : realTips(a)) {
            if (ma.containsKey(l.label)) continue;
            for (String k : ses.matchOf(ta, l)) {
                if (ca.getOrDefault(k, 0) != 1 || cb.getOrDefault(k, 0) != 1) continue;
                String rb = tipOfKeyB.get(k);
                if (rb == null || usedB.contains(rb)) continue;
                int i = u.keys.size();
                u.keys.add(k);
                u.index.put(k, i);
                ma.put(l.label, i);
                mb.put(rb, i);
                usedB.add(rb);
                break;
            }
        }
        u.byTree.put(ta, ma);
        u.byTree.put(tb, mb);
        return u;
    }

    private static List<Node> realTips(Tree t) {
        List<Node> out = new ArrayList<>();
        for (Node l : t.leaves()) {
            if (l.wedge != null) out.addAll(l.wedge);
            else out.add(l);
        }
        return out;
    }

    private static Map<String, Integer> keyCounts(Session ses, int ti, Tree t) {
        Map<String, Integer> c = new HashMap<>();
        for (Node l : realTips(t)) for (String k : ses.matchOf(ti, l)) c.merge(k, 1, Integer::sum);
        return c;
    }

    /** Universe index of a real tip (-1 when it is not shared one to one). */
    private static int idx(Session ses, int ti, Node tip, Universe u) {
        Map<String, Integer> m = u.byTree.get(ti);
        Integer i = m == null ? null : m.get(tip.label);
        return i == null ? -1 : i;
    }

    /** Bits under every node (triangles expanded). */
    static Map<Node, BitSet> clusters(Session ses, int ti, Tree t, Universe u) {
        Map<Node, BitSet> m = new IdentityHashMap<>();
        for (Node n : t.root.postorder()) {
            BitSet b = new BitSet(u.size());
            if (n.isLeaf()) {
                List<Node> tips = n.wedge != null ? n.wedge : List.of(n);
                for (Node tip : tips) {
                    int i = idx(ses, ti, tip, u);
                    if (i >= 0) b.set(i);
                }
            } else for (Node c : n.children) b.or(m.get(c));
            m.put(n, b);
        }
        return m;
    }

    /** Canonical form of a bipartition: the side without taxon 0. Null when trivial. */
    static BitSet canonical(BitSet b, int n) {
        int k = b.cardinality();
        if (k < 2 || k > n - 2) return null;
        BitSet c = (BitSet) b.clone();
        if (c.get(0)) c.flip(0, n);
        return c;
    }

    /** Non-trivial unrooted splits of a tree with the highest support seen for each. */
    static Map<BitSet, Double> splits(Session ses, int ti, Tree t, Universe u) {
        Map<Node, BitSet> cl = clusters(ses, ti, t, u);
        Map<BitSet, Double> out = new LinkedHashMap<>();
        for (Node n : t.root.preorder()) {
            if (n == t.root) continue;
            BitSet c = canonical(cl.get(n), u.size());
            if (c == null) continue;
            double sup = n.support;
            Double old = out.get(c);
            if (old == null || (!Double.isNaN(sup) && (Double.isNaN(old) || sup > old))) out.put(c, sup);
        }
        return out;
    }

    static boolean compatible(BitSet a, BitSet b) {
        // canonical splits never contain taxon 0, so the complement pair always intersects
        if (!a.intersects(b)) return true;
        BitSet x = (BitSet) a.clone();
        x.andNot(b);
        if (x.isEmpty()) return true;
        BitSet y = (BitSet) b.clone();
        y.andNot(a);
        return y.isEmpty();
    }

    // ------------------------------------------------------------------ metrics

    static Metrics metrics(Session ses, int ta, int tb, boolean afterCollapse) {
        Tree a = afterCollapse ? ses.resolved[ta] : ses.rooted[ta];
        Tree b = afterCollapse ? ses.resolved[tb] : ses.rooted[tb];
        Metrics m = new Metrics();
        m.a = ta;
        m.b = tb;
        if (a == null || b == null) return m;
        Universe u = universe(ses, ta, a, tb, b);
        int n = u.size();
        m.taxa = n;
        if (n < 4) return m;
        Map<BitSet, Double> sa = splits(ses, ta, a, u), sb = splits(ses, tb, b, u);
        m.splitsA = sa.size();
        m.splitsB = sb.size();
        double[] ldf = log2DoubleFactorials(2 * n);
        double hA = 0, hB = 0, onlyA = 0, onlyB = 0;
        int common = 0;
        for (BitSet s : sa.keySet()) {
            double h = splitInfo(s.cardinality(), n, ldf);
            hA += h;
            if (sb.containsKey(s)) common++;
            else onlyA += h;
        }
        for (BitSet s : sb.keySet()) {
            double h = splitInfo(s.cardinality(), n, ldf);
            hB += h;
            if (!sa.containsKey(s)) onlyB += h;
        }
        m.common = common;
        m.rf = (sa.size() - common) + (sb.size() - common);
        m.nrf = sa.size() + sb.size() == 0 ? 0 : m.rf / (sa.size() + sb.size());
        m.irf = onlyA + onlyB;
        m.nirf = hA + hB == 0 ? 0 : m.irf / (hA + hB);
        double[] cid = clusteringInfo(new ArrayList<>(sa.keySet()), new ArrayList<>(sb.keySet()), n);
        m.cid = cid[0];
        m.ncid = cid[1];
        double[] q = quartets(ses, ta, a, tb, b, u);
        m.quartet = q[0];
        m.quartetUnresolved = q[1];
        m.quartetSampled = q[2] > 0;
        return m;
    }

    /** log2 of k!! for every odd k up to max (even entries unused). */
    private static double[] log2DoubleFactorials(int max) {
        double[] l = new double[Math.max(4, max + 2)];
        l[0] = 0;
        l[1] = 0;
        for (int k = 2; k < l.length; k++) l[k] = l[k - 2] + Math.log(k) / Math.log(2);
        return l;
    }

    /** Phylogenetic information content of a split of a | n−a taxa, in bits (Smith 2020). */
    static double splitInfo(int a, int n, double[] ldf) {
        int b = n - a;
        return df(2 * n - 5, ldf) - df(2 * a - 3, ldf) - df(2 * b - 3, ldf);
    }

    private static double df(int k, double[] ldf) {
        return k <= 1 ? 0 : ldf[k];
    }

    private static double entropy(double... p) {
        double h = 0;
        for (double x : p) if (x > 0) h -= x * Math.log(x) / Math.log(2);
        return h;
    }

    /** Clustering information distance in bits and normalised (Smith 2020). */
    static double[] clusteringInfo(List<BitSet> a, List<BitSet> b, int n) {
        double ha = 0, hb = 0;
        for (BitSet s : a) ha += entropy(s.cardinality() / (double) n, 1 - s.cardinality() / (double) n);
        for (BitSet s : b) hb += entropy(s.cardinality() / (double) n, 1 - s.cardinality() / (double) n);
        int k = Math.max(a.size(), b.size());
        double[][] w = new double[k][k];
        for (int i = 0; i < a.size(); i++)
            for (int j = 0; j < b.size(); j++) w[i][j] = mutualInfo(a.get(i), b.get(j), n);
        double mci = k == 0 ? 0 : hungarianMax(w);
        double d = ha + hb - 2 * mci;
        return new double[]{Math.max(0, d), ha + hb == 0 ? 0 : Math.max(0, d) / (ha + hb)};
    }

    /** Mutual information (bits) between two bipartitions of n taxa. */
    static double mutualInfo(BitSet x, BitSet y, int n) {
        int a = x.cardinality(), b = y.cardinality();
        BitSet t = (BitSet) x.clone();
        t.and(y);
        int n11 = t.cardinality();
        double[][] cell = {{n11, a - n11}, {b - n11, n - a - b + n11}};
        double mi = 0;
        for (int i = 0; i < 2; i++)
            for (int j = 0; j < 2; j++) {
                double nij = cell[i][j];
                if (nij <= 0) continue;
                double ri = i == 0 ? a : n - a, cj = j == 0 ? b : n - b;
                mi += nij / n * Math.log(nij * n / (ri * cj)) / Math.log(2);
            }
        return mi;
    }

    /** Maximum-weight perfect matching on a square matrix (Hungarian algorithm). */
    static double hungarianMax(double[][] w) {
        int n = w.length;
        double max = 0;
        for (double[] r : w) for (double v : r) max = Math.max(max, v);
        double[][] c = new double[n + 1][n + 1];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) c[i + 1][j + 1] = max - w[i][j];
        double[] u = new double[n + 1], v = new double[n + 1];
        int[] p = new int[n + 1], way = new int[n + 1];
        for (int i = 1; i <= n; i++) {
            p[0] = i;
            int j0 = 0;
            double[] minv = new double[n + 1];
            boolean[] used = new boolean[n + 1];
            java.util.Arrays.fill(minv, Double.POSITIVE_INFINITY);
            do {
                used[j0] = true;
                int i0 = p[j0], j1 = 0;
                double delta = Double.POSITIVE_INFINITY;
                for (int j = 1; j <= n; j++) {
                    if (used[j]) continue;
                    double cur = c[i0][j] - u[i0] - v[j];
                    if (cur < minv[j]) {
                        minv[j] = cur;
                        way[j] = j0;
                    }
                    if (minv[j] < delta) {
                        delta = minv[j];
                        j1 = j;
                    }
                }
                for (int j = 0; j <= n; j++) {
                    if (used[j]) {
                        u[p[j]] += delta;
                        v[j] -= delta;
                    } else minv[j] -= delta;
                }
                j0 = j1;
            } while (p[j0] != 0);
            do {
                int j1 = way[j0];
                p[j0] = p[j1];
                j0 = j1;
            } while (j0 != 0);
        }
        double total = 0;
        for (int j = 1; j <= n; j++) if (p[j] > 0) total += w[p[j] - 1][j - 1];
        return total;
    }

    /**
     * Quartet distance: share of four-taxon subsets resolved differently (both resolved), and the share
     * resolved in one tree only. Exact up to 200 shared taxa, estimated from 2 million random quartets above.
     */
    static double[] quartets(Session ses, int ta, Tree a, int tb, Tree b, Universe u) {
        int n = u.size();
        int[][] da = pathLengths(ses, ta, a, u), db = pathLengths(ses, tb, b, u);
        long diff = 0, half = 0, total = 0;
        boolean sample = n > 200;
        if (!sample) {
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++)
                    for (int k = j + 1; k < n; k++)
                        for (int l = k + 1; l < n; l++) {
                            int qa = topo(da, i, j, k, l), qb = topo(db, i, j, k, l);
                            total++;
                            if (qa >= 0 && qb >= 0 && qa != qb) diff++;
                            else if ((qa < 0) != (qb < 0)) half++;
                        }
        } else {
            Random r = new Random(7);
            for (int s = 0; s < 2_000_000; s++) {
                int i = r.nextInt(n), j = r.nextInt(n), k = r.nextInt(n), l = r.nextInt(n);
                if (i == j || i == k || i == l || j == k || j == l || k == l) continue;
                int qa = topo(da, i, j, k, l), qb = topo(db, i, j, k, l);
                total++;
                if (qa >= 0 && qb >= 0 && qa != qb) diff++;
                else if ((qa < 0) != (qb < 0)) half++;
            }
        }
        return new double[]{total == 0 ? 0 : diff / (double) total, total == 0 ? 0 : half / (double) total, sample ? 1 : 0};
    }

    /** 0: ij|kl, 1: ik|jl, 2: il|jk, -1: unresolved (four-point condition on edge counts). */
    private static int topo(int[][] d, int i, int j, int k, int l) {
        int s0 = d[i][j] + d[k][l], s1 = d[i][k] + d[j][l], s2 = d[i][l] + d[j][k];
        if (s0 < s1 && s0 < s2) return 0;
        if (s1 < s0 && s1 < s2) return 1;
        if (s2 < s0 && s2 < s1) return 2;
        return -1;
    }

    private static int[][] pathLengths(Session ses, int ti, Tree t, Universe u) {
        int n = u.size();
        Node[] tip = new Node[n];
        for (Node l : realTips(t)) {
            int i = idx(ses, ti, l, u);
            if (i >= 0) tip[i] = l;
        }
        Map<Node, Integer> depth = new IdentityHashMap<>();
        for (Node x : t.root.preorder()) depth.put(x, x.parent == null ? 0 : depth.get(x.parent) + 1);
        int[][] d = new int[n][n];
        for (int i = 0; i < n; i++) {
            java.util.Set<Node> anc = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
            for (Node p = tip[i]; p != null; p = p.parent) anc.add(p);
            for (int j = i + 1; j < n; j++) {
                Node p = tip[j];
                while (!anc.contains(p)) p = p.parent;
                int dd = depth.get(tip[i]) + depth.get(tip[j]) - 2 * depth.get(p);
                // the root is not a real node in an unrooted tree: a path through a degree-2 root counts one edge
                if (p == t.root && t.root.children.size() == 2 && p != tip[i] && p != tip[j]) dd -= 1;
                d[i][j] = d[j][i] = dd;
            }
        }
        return d;
    }

    // ------------------------------------------------------------------ conflict mapping and moving taxa

    private static boolean strong(double sup, Session.Stats st, boolean hasSupport) {
        if (!hasSupport) return true;
        return !Double.isNaN(sup) && sup >= st.strong;
    }

    /** Classify the branches of a drawn tree against a reference tree. */
    static List<ConflictRow> conflicts(Session ses, int t, int ref, Map<Node, Kind> out) {
        List<ConflictRow> rows = new ArrayList<>();
        Tree tt = ses.work[t], rr = ses.resolved[ref];
        if (tt == null || rr == null) return rows;
        Universe u = universe(ses, t, tt, ref, rr);
        int n = u.size();
        if (n < 4) return rows;
        Map<BitSet, Double> rs = splits(ses, ref, rr, u);
        Map<BitSet, Double> ts = splits(ses, t, tt, u);
        Map<Node, BitSet> cl = clusters(ses, t, tt, u);
        Session.Stats st = ses.stats[t], sr = ses.stats[ref];
        boolean hasT = ses.stats[t].hasSupport, hasR = ses.stats[ref].hasSupport;
        for (Node v : tt.root.preorder()) {
            if (v == tt.root || (v.isLeaf() && v.wedge == null)) continue;
            BitSet c = canonical(cl.get(v), n);
            if (c == null || rs.containsKey(c)) continue;
            double sv = ts.getOrDefault(c, v.support);
            double best = Double.NaN;
            boolean any = false;
            for (Map.Entry<BitSet, Double> e : rs.entrySet()) {
                if (compatible(c, e.getKey())) continue;
                any = true;
                double x = e.getValue();
                if (Double.isNaN(best) || (!Double.isNaN(x) && x > best)) best = x;
            }
            Kind k;
            if (!any) k = Kind.UNRESOLVED;
            else if (strong(sv, st, hasT) && strong(best, sr, hasR)) k = Kind.HARD;
            else k = Kind.SOFT;
            if (out != null) out.put(v, k);
            ConflictRow row = new ConflictRow();
            row.tree = t;
            row.reference = ref;
            row.kind = k;
            row.support = sv;
            row.opposing = best;
            BitSet side = cl.get(v);
            row.size = side.cardinality();
            List<String> names = new ArrayList<>();
            for (Node l : v.leaves()) {
                if (l.wedge != null) for (Node m : l.wedge) names.add(Taxa.plain(ses.infoOf(t, m).display));
                else names.add(Taxa.plain(ses.infoOf(t, l).display));
            }
            row.taxa = String.join("; ", names);
            rows.add(row);
        }
        return rows;
    }

    /** Reference used for conflict colours of tree t. */
    static int referenceFor(Session ses, int t) {
        List<Integer> d = ses.drawn();
        int ref = d.contains(ses.s.conflictReference) ? ses.s.conflictReference : d.get(0);
        if (t != ref) return ref;
        int p = d.indexOf(t);
        return p + 1 < d.size() ? d.get(p + 1) : p > 0 ? d.get(p - 1) : -1;
    }

    static List<ConflictRow> allConflicts(Session ses, Map<Node, Kind> out) {
        List<ConflictRow> rows = new ArrayList<>();
        for (int t : ses.drawn()) {
            int ref = referenceFor(ses, t);
            if (ref >= 0) rows.addAll(conflicts(ses, t, ref, out));
        }
        return rows;
    }

    /**
     * A taxon moves between two trees when its smallest clade (after weak branches are collapsed)
     * holds a different set of shared taxa.
     */
    static Set<String> moving(Session ses, int ta, int tb) {
        Set<String> out = new java.util.HashSet<>();
        Tree a = ses.resolved[ta], b = ses.resolved[tb];
        if (a == null || b == null) return out;
        Universe u = universe(ses, ta, a, tb, b);
        if (u.size() < 3) return out;
        Map<Node, BitSet> ca = clusters(ses, ta, a, u), cb = clusters(ses, tb, b, u);
        Map<Integer, BitSet> pa = parentSets(ses, ta, a, u, ca), pb = parentSets(ses, tb, b, u, cb);
        for (int i = 0; i < u.size(); i++) {
            BitSet x = pa.get(i), y = pb.get(i);
            if (x != null && y != null && !x.equals(y)) out.add(u.keys.get(i));
        }
        return out;
    }

    private static Map<Integer, BitSet> parentSets(Session ses, int ti, Tree t, Universe u, Map<Node, BitSet> cl) {
        Map<Integer, BitSet> m = new HashMap<>();
        for (Node l : t.leaves()) {
            int i = idx(ses, ti, l, u);
            if (i < 0) continue;
            Node p = l.parent;
            // climb past nodes that add no shared taxa
            while (p != null && p.parent != null && cl.get(p).cardinality() < 2) p = p.parent;
            if (p != null) m.put(i, cl.get(p));
        }
        return m;
    }

    /** Fill the session's conflict and moving-taxa maps after a rebuild or reorder. */
    static void annotate(Session ses) {
        ses.conflicts.clear();
        for (Set<String> m : ses.moving) m.clear();
        List<Integer> d = ses.drawn();
        if (d.size() < 2) return;
        if (ses.s.conflictMap) allConflicts(ses, ses.conflicts);
        for (int k = 0; k + 1 < d.size(); k++) ses.moving[k].addAll(moving(ses, d.get(k), d.get(k + 1)));
    }

    // ------------------------------------------------------------------ report

    static String fmt(double v, int dec) {
        return String.format(Locale.ROOT, "%." + dec + "f", v);
    }

    /** Tab-separated table of every metric for every pair of drawn trees, before and after collapsing. */
    static String table(Session ses) {
        StringBuilder sb = new StringBuilder(
                "tree_1\ttree_2\tbranches\tshared_taxa\tsplits_1\tsplits_2\tshared_splits\tRF\tnRF\tIRF_bits\tnIRF\tCID_bits\tnCID\tquartet_distance\tquartets_resolved_in_one\tmoving_taxa\tcrossings\tmean_displacement\n");
        List<Integer> d = ses.drawn();
        for (int x = 0; x < d.size(); x++)
            for (int y = x + 1; y < d.size(); y++) {
                int a = d.get(x), b = d.get(y);
                boolean adjacent = y == x + 1;
                for (boolean after : new boolean[]{false, true}) {
                    Metrics m = metrics(ses, a, b, after);
                    sb.append(title(ses, a)).append('\t').append(title(ses, b)).append('\t')
                            .append(after ? "weak branches collapsed" : "all branches").append('\t')
                            .append(m.taxa).append('\t').append(m.splitsA).append('\t').append(m.splitsB).append('\t').append(m.common).append('\t')
                            .append(fmt(m.rf, 0)).append('\t').append(fmt(m.nrf, 3)).append('\t').append(fmt(m.irf, 2)).append('\t')
                            .append(fmt(m.nirf, 3)).append('\t').append(fmt(m.cid, 2)).append('\t').append(fmt(m.ncid, 3)).append('\t')
                            .append(fmt(m.quartet, 3)).append(m.quartetSampled ? " (sampled)" : "").append('\t')
                            .append(fmt(m.quartetUnresolved, 3)).append('\t');
                    if (adjacent && x < 2) {
                        sb.append(after ? String.valueOf(ses.moving[x].size()) : "").append('\t')
                                .append(ses.crossings[x]).append('\t').append(fmt(ses.displacement[x], 2));
                    } else sb.append("\t\t");
                    sb.append('\n');
                }
            }
        return sb.toString();
    }

    static String conflictTable(Session ses) {
        StringBuilder sb = new StringBuilder("tree\tcompared_with\tclass\tsupport\tbest_opposing_support\ttips\ttaxa\n");
        for (ConflictRow r : allConflicts(ses, null)) {
            sb.append(title(ses, r.tree)).append('\t').append(title(ses, r.reference)).append('\t').append(r.kind.label).append('\t')
                    .append(Double.isNaN(r.support) ? "" : fmt(r.support, 2)).append('\t')
                    .append(Double.isNaN(r.opposing) ? "" : fmt(r.opposing, 2)).append('\t').append(r.size).append('\t').append(r.taxa).append('\n');
        }
        return sb.toString();
    }

    static String title(Session ses, int i) {
        String t = ses.s.trees[i].title;
        return t == null || t.isBlank() ? "Tree " + Settings.LETTERS.charAt(i) : t;
    }
}
