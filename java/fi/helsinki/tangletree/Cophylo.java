package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.DoubleConsumer;

/**
 * Global and per-link tests of congruence between two trees joined by links: ParaFit
 * (Legendre et al. 2002, as in ape::parafit) and PACo (Balbuena et al. 2013, as in the paco
 * package), with event-based reconciliation in {@link Reconcile}. Both tests work on patristic
 * distances among the linked tips and their principal coordinates.
 */
final class Cophylo {
    private Cophylo() {}

    enum Distances {
        AUTO("Branch lengths if every branch has one"), LENGTHS("Branch lengths"), NODES("Number of branches");
        final String label;
        Distances(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    enum NullModel {
        R0("Shuffle the links of each host (r0)"), C0("Shuffle the links of each parasite (c0)");
        final String label;
        NullModel(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    /** The two trees cut down to linked tips, their distances and the links. */
    static final class Data {
        int hostTree, paraTree;
        final List<String> hosts = new ArrayList<>(), paras = new ArrayList<>();
        double[][] H, P;
        int[][] links;                    // {host, parasite}, ordered as which(HP > 0, arr.ind = TRUE)
        boolean hostLengths, paraLengths;
        Tree hostPruned, paraPruned;
        int hostDropped, paraDropped;
        final List<String> notes = new ArrayList<>();
    }

    static final class ParaFit {
        double global = Double.NaN, p = Double.NaN, tracemax;
        int nperm;
        double[] f1, pf1, f2, pf2;
        String error;
    }

    static final class Paco {
        double m2 = Double.NaN, p = Double.NaN;
        int nperm;
        boolean symmetric;
        NullModel nullModel;
        double[] residual, phi;
    }

    static final class Result {
        Data data;
        ParaFit parafit;
        Paco paco;
        Reconcile.Result recon;
        int pair;                       // 0 = trees 1-2 as drawn, 1 = trees 2-3
        boolean hostLeft;
        Linalg.Correction correction;
        Distances distances;
        long seed;
        String hostPcoa = "", paraPcoa = "";
        /** link index by "leftLabel\0rightLabel" of the drawn pair */
        final Map<String, Integer> linkByLabels = new HashMap<>();

        Integer link(String left, String right) {
            return linkByLabels.get(left + "\u0000" + right);
        }

        String hostName(Session ses) {
            return name(ses, data.hostTree);
        }

        String paraName(Session ses) {
            return name(ses, data.paraTree);
        }

        private static String name(Session ses, int t) {
            String n = Methods.plain(Methods.tree(ses, t));
            return "Tree " + Settings.LETTERS.charAt(t) + ", " + (n.startsWith("the ") ? n.substring(4) : n);
        }
    }

    // ------------------------------------------------------------------ data

    static Data data(Session ses, int hostTree, int paraTree, Distances mode) {
        Data d = new Data();
        d.hostTree = hostTree;
        d.paraTree = paraTree;
        Tree ht = ses.rooted[hostTree].copy(), pt = ses.rooted[paraTree].copy();
        Map<String, List<String>> parasOfKey = new HashMap<>();
        for (Node l : pt.leaves()) for (String k : ses.matchOf(paraTree, l)) parasOfKey.computeIfAbsent(k, z -> new ArrayList<>()).add(l.label);
        Map<String, Set<String>> linked = new LinkedHashMap<>();
        for (Node l : ht.leaves()) {
            Set<String> ps = new java.util.LinkedHashSet<>();
            for (String k : ses.matchOf(hostTree, l)) {
                List<String> p = parasOfKey.get(k);
                if (p != null) ps.addAll(p);
            }
            if (!ps.isEmpty()) linked.put(l.label, ps);
        }
        Set<String> linkedParas = new HashSet<>();
        for (Set<String> ps : linked.values()) linkedParas.addAll(ps);
        d.hostDropped = ht.prune(l -> !linked.containsKey(l.label));
        d.paraDropped = pt.prune(l -> !linkedParas.contains(l.label));
        if (ht.root == null || pt.root == null) {
            d.H = new double[0][0];
            d.P = new double[0][0];
            d.links = new int[0][];
            return d;
        }
        d.hostPruned = ht;
        d.paraPruned = pt;
        for (Node l : ht.leaves()) d.hosts.add(l.label);
        for (Node l : pt.leaves()) d.paras.add(l.label);
        Map<String, Integer> pi = new HashMap<>();
        for (int i = 0; i < d.paras.size(); i++) pi.put(d.paras.get(i), i);
        List<int[]> ls = new ArrayList<>();
        for (int h = 0; h < d.hosts.size(); h++)
            for (String p : linked.get(d.hosts.get(h))) {
                Integer j = pi.get(p);
                if (j != null) ls.add(new int[]{h, j});
            }
        ls.sort((a, b) -> a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[0], b[0]));
        d.links = ls.toArray(new int[0][]);
        d.hostLengths = useLengths(ht, mode);
        d.paraLengths = useLengths(pt, mode);
        d.H = patristic(ht, d.hosts, d.hostLengths);
        d.P = patristic(pt, d.paras, d.paraLengths);
        if (mode == Distances.AUTO) {
            if (!d.hostLengths) d.notes.add("the host tree lacks some branch lengths, so its distances count branches");
            if (!d.paraLengths) d.notes.add("the parasite tree lacks some branch lengths, so its distances count branches");
        }
        return d;
    }

    static boolean useLengths(Tree t, Distances mode) {
        if (mode == Distances.NODES) return false;
        boolean all = true;
        for (Node n : t.root.preorder()) if (n != t.root && !(n.length >= 0)) all = false;
        return mode == Distances.LENGTHS || all;
    }

    /** Patristic distances among the named leaves (branch lengths, or branch counts). */
    static double[][] patristic(Tree t, List<String> order, boolean lengths) {
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < order.size(); i++) idx.put(order.get(i), i);
        int n = order.size();
        double[][] D = new double[n][n];
        Map<Node, Double> depth = new IdentityHashMap<>();
        double[] tip = new double[n];
        for (Node u : t.root.preorder()) {
            double el = u == t.root ? 0 : lengths ? (u.length >= 0 ? u.length : 0) : 1;
            double du = u.parent == null ? 0 : depth.get(u.parent) + el;
            depth.put(u, du);
            Integer i = u.isLeaf() ? idx.get(u.label) : null;
            if (i != null) tip[i] = du;
        }
        Map<Node, List<Integer>> below = new IdentityHashMap<>();
        for (Node u : t.root.postorder()) {
            if (u.isLeaf()) {
                Integer i = idx.get(u.label);
                below.put(u, i == null ? new ArrayList<>() : new ArrayList<>(List.of(i)));
                continue;
            }
            List<Integer> all = new ArrayList<>();
            double du = depth.get(u);
            for (Node c : u.children) {
                List<Integer> cl = below.remove(c);
                for (int a : all)
                    for (int b : cl) D[a][b] = D[b][a] = tip[a] + tip[b] - 2 * du;
                all.addAll(cl);
            }
            below.put(u, all);
        }
        return D;
    }

    // ------------------------------------------------------------------ ParaFit

    static ParaFit parafit(Data d, Linalg.Pcoa hp, Linalg.Pcoa pp, int nperm, long seed, DoubleConsumer progress) {
        ParaFit r = new ParaFit();
        r.nperm = nperm;
        if (hp.negative && !hp.corrected || pp.negative && !pp.corrected) {
            r.error = "a distance matrix has negative eigenvalues; choose the Lingoes, Cailliez or square-root correction";
            return r;
        }
        // ParaFitGlobal = ||B' A C||^2 = sum over pairs of links of (B B')[h,h'] (C C')[p,p'], so each
        // permutation costs (number of links)^2 instead of a pass over every pair of axes
        double[][] GB = gram(hp.vectors), GC = gram(pp.vectors);
        int L = d.links.length, nh = d.hosts.size(), np = d.paras.size();
        r.tracemax = Math.max(hp.sumValuesSq, pp.sumValuesSq);
        double[][] CL = new double[L][L];
        int[] lh = new int[L], lp = new int[L];
        for (int k = 0; k < L; k++) {
            lh[k] = d.links[k][0];
            lp[k] = d.links[k][1];
        }
        for (int k = 0; k < L; k++) for (int l = 0; l < L; l++) CL[k][l] = GC[lp[k]][lp[l]];
        double[] u = new double[L];
        r.global = linkSums(GB, CL, lh, u);
        r.f1 = new double[L];
        r.f2 = new double[L];
        r.pf1 = new double[L];
        r.pf2 = new double[L];
        double den = r.tracemax - r.global;
        for (int k = 0; k < L; k++) {
            r.f1[k] = 2 * u[k] - GB[lh[k]][lh[k]] * GC[lp[k]][lp[k]];
            r.f2[k] = den > Linalg.EPS ? r.f1[k] / den : Double.NaN;
        }
        if (nperm <= 0) {
            Arrays.fill(r.pf1, Double.NaN);
            Arrays.fill(r.pf2, Double.NaN);
            return r;
        }
        SplittableRandom rnd = new SplittableRandom(seed);
        int nGT = 1;
        int[] nGT1 = new int[L], nGT2 = new int[L], nperm2 = new int[L];
        Arrays.fill(nGT1, 1);
        Arrays.fill(nGT2, 1);
        Arrays.fill(nperm2, nperm);
        int[][] where = new int[np][nh]; // where[p][h] = row that host h's entry moves to
        int[] ph = new int[L];
        for (int it = 0; it < nperm; it++) {
            if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
            for (int p = 0; p < np; p++) {
                int[] perm = permutation(nh, rnd);   // new column[i] = old column[perm[i]]
                for (int i = 0; i < nh; i++) where[p][perm[i]] = i;
            }
            for (int k = 0; k < L; k++) ph[k] = where[lp[k]][lh[k]];
            double g = linkSums(GB, CL, ph, u);
            if (g >= r.global) nGT++;
            double denp = r.tracemax - g;
            for (int k = 0; k < L; k++) {
                double s1 = 2 * u[k] - GB[ph[k]][ph[k]] * GC[lp[k]][lp[k]];
                if (s1 >= r.f1[k]) nGT1[k]++;
                if (!Double.isNaN(r.f2[k])) {
                    if (denp > Linalg.EPS) {
                        if (s1 / denp >= r.f2[k]) nGT2[k]++;
                    } else nperm2[k]--;
                }
            }
            if (progress != null && it % 20 == 0) progress.accept((double) it / nperm);
        }
        r.p = nGT / (double) (nperm + 1);
        for (int k = 0; k < L; k++) {
            r.pf1[k] = nGT1[k] / (double) (nperm + 1);
            r.pf2[k] = Double.isNaN(r.f2[k]) ? Double.NaN : nGT2[k] / (double) (nperm2[k] + 1);
        }
        return r;
    }

    /** u[k] = sum over links l of GB[h_k][h_l] CL[l][k]; returns the sum of u. */
    private static double linkSums(double[][] GB, double[][] CL, int[] h, double[] u) {
        int L = h.length;
        double tot = 0;
        for (int k = 0; k < L; k++) {
            double[] gb = GB[h[k]];
            double s = 0;
            for (int l = 0; l < L; l++) s += gb[h[l]] * CL[l][k];
            u[k] = s;
            tot += s;
        }
        return tot;
    }

    private static double[][] gram(double[][] V) {
        int n = V.length;
        double[][] G = new double[n][n];
        for (int i = 0; i < n; i++)
            for (int j = i; j < n; j++) {
                double s = dot(V[i], V[j]);
                G[i][j] = G[j][i] = s;
            }
        return G;
    }

    private static int[] permutation(int n, SplittableRandom rnd) {
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = i;
        for (int i = n - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i];
            a[i] = a[j];
            a[j] = t;
        }
        return a;
    }

    private static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    // ------------------------------------------------------------------ PACo

    static Paco paco(Data d, Linalg.Pcoa hp, Linalg.Pcoa pp, int nperm, long seed, NullModel model, boolean symmetric,
                     boolean jackknife, DoubleConsumer progress) {
        Paco r = new Paco();
        r.nperm = nperm;
        r.symmetric = symmetric;
        r.nullModel = model;
        int L = d.links.length;
        Linalg.Procrustes pr = procrustes(d.links, hp, pp, symmetric, -1);
        r.m2 = pr.ss;
        r.residual = pr.residuals;
        double work = nperm + (jackknife ? L : 0);
        Thread caller = Thread.currentThread();
        java.util.concurrent.atomic.AtomicInteger done = new java.util.concurrent.atomic.AtomicInteger();
        if (nperm > 0) {
            // one random stream per permutation, split in order, so results do not depend on how many cores share the work
            SplittableRandom root = new SplittableRandom(seed);
            SplittableRandom[] streams = new SplittableRandom[nperm];
            for (int it = 0; it < nperm; it++) streams[it] = root.split();
            int nh = d.hosts.size(), np = d.paras.size();
            int[] rowSum = new int[nh], colSum = new int[np];
            for (int[] l : d.links) {
                rowSum[l[0]]++;
                colSum[l[1]]++;
            }
            double[] ss = java.util.stream.IntStream.range(0, nperm).parallel().mapToDouble(it -> {
                if (caller.isInterrupted()) throw new java.util.concurrent.CancellationException();
                SplittableRandom rnd = streams[it];
                boolean[][] hpm = new boolean[nh][np];
                if (model == NullModel.R0) {
                    for (int h = 0; h < nh; h++) {
                        int[] perm = permutation(np, rnd);
                        for (int j = 0; j < rowSum[h]; j++) hpm[h][perm[j]] = true;
                    }
                } else {
                    for (int p = 0; p < np; p++) {
                        int[] perm = permutation(nh, rnd);
                        for (int j = 0; j < colSum[p]; j++) hpm[perm[j]][p] = true;
                    }
                }
                List<int[]> ls = new ArrayList<>();
                for (int p = 0; p < np; p++) for (int h = 0; h < nh; h++) if (hpm[h][p]) ls.add(new int[]{h, p});
                double v = procrustesSS(ls.toArray(new int[0][]), hp, pp, symmetric);
                int k = done.incrementAndGet();
                if (progress != null && k % 10 == 0) progress.accept(k / work);
                return v;
            }).toArray();
            int le = 0;
            for (double v : ss) if (v <= r.m2) le++;
            r.p = le / (double) nperm;
        }
        if (jackknife) {
            double[][] rows = new double[L][];
            java.util.stream.IntStream.range(0, L).parallel().forEach(i -> {
                if (caller.isInterrupted()) throw new java.util.concurrent.CancellationException();
                rows[i] = procrustes(d.links, hp, pp, symmetric, i).residuals;
                int k = done.incrementAndGet();
                if (progress != null && k % 5 == 0) progress.accept(k / work);
            });
            double[] sum = new double[L];
            for (int i = 0; i < L; i++)
                for (int j = 0, q = 0; j < L; j++) {
                    if (j == i) continue;
                    sum[j] += rows[i][q++];
                }
            r.phi = new double[L];
            for (int j = 0; j < L; j++) r.phi[j] = L * r.residual[j] - (L - 1) * (sum[j] / L);
        }
        return r;
    }

    private static double procrustesSS(int[][] links, Linalg.Pcoa hp, Linalg.Pcoa pp, boolean symmetric) {
        double[][] X = new double[links.length][], Y = new double[links.length][];
        for (int k = 0; k < links.length; k++) {
            X[k] = hp.vectors[links[k][0]];
            Y[k] = pp.vectors[links[k][1]];
        }
        return Linalg.procrustesSS(X, Y, symmetric);
    }

    private static Linalg.Procrustes procrustes(int[][] links, Linalg.Pcoa hp, Linalg.Pcoa pp, boolean symmetric, int skip) {
        int n = links.length - (skip >= 0 ? 1 : 0);
        double[][] X = new double[n][], Y = new double[n][];
        for (int k = 0, q = 0; k < links.length; k++) {
            if (k == skip) continue;
            X[q] = hp.vectors[links[k][0]];
            Y[q++] = pp.vectors[links[k][1]];
        }
        return Linalg.procrustes(X, Y, symmetric);
    }

    // ------------------------------------------------------------------ everything for one pair

    /** Runs every test for a drawn pair with the current settings. */
    static Result run(Session ses, int pair, DoubleConsumer progress) {
        Settings s = ses.s;
        List<Integer> d = ses.drawn();
        if (pair + 1 >= d.size()) throw new IllegalArgumentException("there is no tree pair " + (pair + 1));
        int left = d.get(pair), right = d.get(pair + 1);
        Result r = new Result();
        r.pair = pair;
        r.hostLeft = s.cophyloHostLeft(pair);
        r.correction = s.cophyloCorrection;
        r.distances = s.cophyloDistances;
        r.seed = s.cophyloSeed;
        int host = r.hostLeft ? left : right, para = r.hostLeft ? right : left;
        r.data = data(ses, host, para, s.cophyloDistances);
        Data dt = r.data;
        if (dt.links.length < 3 || dt.hosts.size() < 3 || dt.paras.size() < 3)
            throw new IllegalArgumentException("too few linked tips (" + dt.hosts.size() + " hosts, " + dt.paras.size() + " parasites, " + dt.links.length + " links)");
        for (int k = 0; k < dt.links.length; k++) {
            String h = dt.hosts.get(dt.links[k][0]), p = dt.paras.get(dt.links[k][1]);
            r.linkByLabels.put(r.hostLeft ? h + "\u0000" + p : p + "\u0000" + h, k);
        }
        DoubleConsumer pg = progress == null ? x -> {} : progress;
        Linalg.Pcoa hp = Linalg.pcoa(dt.H, s.cophyloCorrection), pp = Linalg.pcoa(dt.P, s.cophyloCorrection);
        r.hostPcoa = hp.note;
        r.paraPcoa = pp.note;
        int n = s.cophyloPermutations;
        if (s.runParaFit) r.parafit = parafit(dt, hp, pp, n, s.cophyloSeed, x -> pg.accept(0.30 * x));
        if (s.runPaco) {
            boolean jack = dt.links.length <= s.pacoJackknifeMaxLinks;
            r.paco = paco(dt, hp, pp, n, s.cophyloSeed + 1, s.pacoNull, s.pacoSymmetric, jack, x -> pg.accept(0.30 + 0.45 * x));
            if (!jack) dt.notes.add("with " + dt.links.length + " links the PACo jackknife was skipped (limit " + s.pacoJackknifeMaxLinks
                    + " links, set in the Compare tab); link colours use plain residuals");
        }
        if (s.runReconciliation) {
            r.recon = Reconcile.run(dt, s.dtlDuplication, s.dtlTransfer, s.dtlLoss, s.dtlPermutations, s.cophyloSeed + 2,
                    x -> pg.accept(0.75 + 0.25 * x));
        }
        pg.accept(1);
        return r;
    }

    // ------------------------------------------------------------------ text

    static String f(double v, int sig) {
        if (Double.isNaN(v)) return "NA";
        if (v == 0) return "0";
        double a = Math.abs(v);
        if (a >= 1e5 || a < 1e-4) return String.format(Locale.ROOT, "%." + (sig - 1) + "e", v);
        int dec = Math.max(0, sig - 1 - (int) Math.floor(Math.log10(a)));
        return String.format(Locale.ROOT, "%." + dec + "f", v);
    }

    static String plain(double v) {
        return java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    static String pval(double p, int nperm) {
        if (Double.isNaN(p)) return "NA";
        double min = 1.0 / (nperm + 1);
        if (p <= min + 1e-12) return "\u2264 " + plain(Double.parseDouble(String.format(Locale.ROOT, "%.2g", min)));
        return "= " + String.format(Locale.ROOT, p < 0.01 ? "%.4f" : "%.3f", p);
    }

    /** Plain-text report of a result. */
    static String report(Session ses, Result r) {
        StringBuilder b = new StringBuilder();
        Data d = r.data;
        String host = r.hostName(ses), para = r.paraName(ses);
        b.append("Host tree: ").append(host).append(" (").append(d.hosts.size()).append(" linked tips");
        if (d.hostDropped > 0) b.append(", ").append(d.hostDropped).append(" unlinked tips left out");
        b.append(")\nParasite tree: ").append(para).append(" (").append(d.paras.size()).append(" linked tips");
        if (d.paraDropped > 0) b.append(", ").append(d.paraDropped).append(" unlinked tips left out");
        b.append(")\nLinks: ").append(d.links.length).append("\n");
        b.append("Distances: host ").append(d.hostLengths ? "patristic (branch lengths)" : "branch counts")
                .append(", parasite ").append(d.paraLengths ? "patristic (branch lengths)" : "branch counts").append("\n");
        b.append("Principal coordinates: host ").append(r.hostPcoa).append("; parasite ").append(r.paraPcoa).append("\n\n");
        if (r.parafit != null) {
            ParaFit p = r.parafit;
            b.append("ParaFit\n");
            if (p.error != null) b.append("  not run: ").append(p.error).append("\n\n");
            else b.append("  ParaFitGlobal = ").append(f(p.global, 5)).append(", P ").append(pval(p.p, p.nperm))
                    .append(" (").append(p.nperm).append(" permutations)\n\n");
        }
        if (r.paco != null) {
            Paco p = r.paco;
            b.append("PACo (").append(p.symmetric ? "symmetric" : "parasites fitted to hosts").append(", null model ")
                    .append(p.nullModel.name().toLowerCase(Locale.ROOT)).append(")\n");
            b.append("  m2 = ").append(f(p.m2, 5)).append(", P ").append(Double.isNaN(p.p) ? "NA" : p.p == 0 ? "< " + plain(Double.parseDouble(String.format(Locale.ROOT, "%.2g", 1.0 / p.nperm))) : "= " + f(p.p, 3))
                    .append(" (").append(p.nperm).append(" permutations)\n\n");
        }
        if (r.recon != null) b.append(Reconcile.report(r.recon)).append("\n");
        String guide = interpretation(r);
        if (!guide.isEmpty()) b.append(guide).append("\n");
        b.append("Links\n  host\tparasite");
        if (r.parafit != null && r.parafit.error == null) b.append("\tF1\tP(F1)\tF2\tP(F2)");
        if (r.paco != null) b.append("\tresidual\tjackknife");
        b.append("\n");
        for (int k = 0; k < d.links.length; k++) {
            b.append("  ").append(d.hosts.get(d.links[k][0])).append("\t").append(d.paras.get(d.links[k][1]));
            if (r.parafit != null && r.parafit.error == null) {
                ParaFit p = r.parafit;
                b.append("\t").append(f(p.f1[k], 4)).append("\t").append(f(p.pf1[k], 3)).append("\t").append(f(p.f2[k], 4)).append("\t").append(f(p.pf2[k], 3));
            }
            if (r.paco != null) b.append("\t").append(f(r.paco.residual[k], 4)).append("\t").append(r.paco.phi == null ? "NA" : f(r.paco.phi[k], 4));
            b.append("\n");
        }
        for (String n : d.notes) b.append("Note: ").append(n).append("\n");
        return b.toString();
    }

    /** A note on reading the tests together, mainly when they disagree. */
    static String interpretation(Result r) {
        double pf = r.parafit != null && r.parafit.error == null ? r.parafit.p : Double.NaN;
        double pc = r.paco != null ? r.paco.p : Double.NaN;
        double pr = r.recon != null ? r.recon.p : Double.NaN;
        StringBuilder b = new StringBuilder();
        boolean sf = pf < 0.05, sc = pc < 0.05;
        if (!Double.isNaN(pf) && !Double.isNaN(pc) && sf != sc) {
            b.append("Reading the results\n");
            b.append("  ParaFit and PACo disagree (ParaFit P ").append(pval(pf, r.parafit.nperm)).append(", PACo P ")
                    .append(pc == 0 ? "< " + plain(Double.parseDouble(String.format(Locale.ROOT, "%.2g", 1.0 / r.paco.nperm))) : "= " + f(pc, 3)).append(").\n");
            b.append("  The two measure different things. ParaFit asks whether the principal coordinates of linked hosts and\n"
                    + "  parasites covary across the links (a fourth-corner statistic). PACo superimposes the parasite\n"
                    + "  configuration on the host configuration (Procrustes) and asks whether the leftover distance is smaller\n"
                    + "  than for random links. In the simulations of Balbuena et al. (2013) PACo performed at least as well as\n"
                    + "  ParaFit, and the two can react differently to many-to-many links and to a few closely matched pairs.\n");
            b.append("  The link table shows which links carry the fit: small PACo residuals and small ParaFit P(F1).\n"
                    + "  Report both tests with their P values.\n");
        }
        if (!Double.isNaN(pr) && !Double.isNaN(pc) && (pr < 0.05) != sc) {
            if (b.length() == 0) b.append("Reading the results\n");
            b.append("  The reconciliation test asks whether the event history is cheaper than for random tip mappings; it can\n"
                    + "  disagree with the distance-based tests, which ignore the order of branching events and weigh all\n"
                    + "  distances, deep and shallow, together.\n");
        }
        if (r.data != null && r.data.links.length < 10 && b.length() == 0 && (!Double.isNaN(pf) || !Double.isNaN(pc))) {
            b.append("Reading the results\n  With fewer than 10 links the tests have little power; a large P value is weak evidence against cophylogeny.\n");
        }
        return b.toString();
    }

    /** Link table as tab-separated text, for export. */
    static String linkTable(Result r) {
        StringBuilder b = new StringBuilder("host\tparasite\tParaFitLink1\tp_F1\tParaFitLink2\tp_F2\tPACo_residual\tPACo_jackknife\n");
        Data d = r.data;
        for (int k = 0; k < d.links.length; k++) {
            b.append(d.hosts.get(d.links[k][0])).append('\t').append(d.paras.get(d.links[k][1]));
            ParaFit p = r.parafit;
            boolean pf = p != null && p.error == null;
            b.append('\t').append(pf ? f(p.f1[k], 6) : "NA").append('\t').append(pf ? f(p.pf1[k], 4) : "NA")
                    .append('\t').append(pf ? f(p.f2[k], 6) : "NA").append('\t').append(pf ? f(p.pf2[k], 4) : "NA");
            b.append('\t').append(r.paco != null ? f(r.paco.residual[k], 6) : "NA").append('\t')
                    .append(r.paco != null && r.paco.phi != null ? f(r.paco.phi[k], 6) : "NA").append('\n');
        }
        return b.toString();
    }
}
