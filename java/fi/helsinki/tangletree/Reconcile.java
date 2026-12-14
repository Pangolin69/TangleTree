package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.DoubleConsumer;

/**
 * Maximum parsimony reconciliation of a parasite (or gene) tree with a host (or species) tree
 * under the duplication-transfer-loss model without dates, using the O(mn) dynamic programme of
 * Bansal, Alm and Kellis (2012), the model used by eMPRess. Cospeciation costs nothing; a
 * duplication, a host switch (transfer) and a loss cost what the settings say. The number of
 * optimal reconciliations is counted, one of them is traced back, and a P value compares the
 * optimal cost with that of random tip mappings.
 */
final class Reconcile {
    private Reconcile() {}

    enum Type {
        COSPECIATION("cospeciation"), DUPLICATION("duplication"), TRANSFER("host switch");
        final String label;
        Type(String l) { label = l; }
    }

    static final class Event {
        Type type;
        final List<String> paraTaxa = new ArrayList<>();
        final List<String> hostTaxa = new ArrayList<>();
        final List<String> recipientTaxa = new ArrayList<>();
    }

    static final class Result {
        double dc, tc, lc;
        double cost, count;
        int cospeciations, duplications, transfers, losses;
        double p = Double.NaN;
        int nperm, resolvedHost, resolvedPara, multiHost;
        final List<Event> events = new ArrayList<>();
        /** Optimal reconciliations sampled in proportion to their number, and the event counts seen among them. */
        int samples, consistentSamples;
        final int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, hi = new int[4];
        /** Whether the reconciliation shown (events, counts) can be ordered in time on the host tree. */
        boolean shownConsistent;
    }

    private static final double TOL = 1e-9;
    private static final double INF = Double.POSITIVE_INFINITY;

    // host tree in preorder: index order is preorder, so children have larger indices
    private int n;
    private int[] h1, h2, end;
    private List<Node> hostNodes;
    // parasite tree in postorder
    private int m;
    private int[] pa, pb;
    private List<Node> paraNodes;
    private double D, T, L;
    // dynamic programme
    private double[][] c, cc, in, inC, sub, subC, out, outC;

    static Result run(Cophylo.Data d, double dup, double transfer, double loss, int nperm, long seed, DoubleConsumer progress) {
        Tree ht = d.hostPruned.copy(), pt = d.paraPruned.copy();
        Result r = new Result();
        r.dc = dup;
        r.tc = transfer;
        r.lc = loss;
        r.resolvedHost = binarise(ht);
        r.resolvedPara = binarise(pt);
        Reconcile rc = new Reconcile();
        rc.D = dup;
        rc.T = transfer;
        rc.L = loss;
        rc.setHost(ht);
        rc.setPara(pt);
        Map<String, Integer> hostIdx = new HashMap<>();
        for (int i = 0; i < rc.n; i++) if (rc.hostNodes.get(i).isLeaf()) hostIdx.put(rc.hostNodes.get(i).label, i);
        Map<String, List<Integer>> hostsOfPara = new HashMap<>();
        for (int[] l : d.links)
            hostsOfPara.computeIfAbsent(d.paras.get(l[1]), z -> new ArrayList<>()).add(hostIdx.get(d.hosts.get(l[0])));
        int[][] tips = new int[rc.m][];
        List<Integer> leafSlots = new ArrayList<>();
        for (int p = 0; p < rc.m; p++) {
            Node u = rc.paraNodes.get(p);
            if (!u.isLeaf()) continue;
            List<Integer> hs = hostsOfPara.getOrDefault(u.label, List.of());
            tips[p] = hs.stream().mapToInt(Integer::intValue).toArray();
            if (tips[p].length > 1) r.multiHost++;
            leafSlots.add(p);
        }
        rc.solve(tips, true);
        int best = -1;
        double bc = INF, cnt = 0;
        int root = rc.m - 1;
        for (int h = 0; h < rc.n; h++) {
            double v = rc.c[root][h];
            if (v < bc - TOL) {
                bc = v;
                best = h;
                cnt = rc.cc[root][h];
            } else if (Math.abs(v - bc) <= TOL) cnt += rc.cc[root][h];
        }
        r.cost = bc;
        r.count = cnt;
        if (best >= 0) {
            rc.trace(root, best, r);
            rc.sampleOptimal(root, bc, r, seed + 7);
        }
        r.nperm = nperm;
        if (nperm > 0) {
            SplittableRandom rnd = new SplittableRandom(seed);
            int le = 0;
            int[][] perm = new int[rc.m][];
            for (int it = 0; it < nperm; it++) {
                if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                int[] order = new int[leafSlots.size()];
                for (int i = 0; i < order.length; i++) order[i] = i;
                for (int i = order.length - 1; i > 0; i--) {
                    int j = rnd.nextInt(i + 1);
                    int t = order[i];
                    order[i] = order[j];
                    order[j] = t;
                }
                for (int i = 0; i < order.length; i++) perm[leafSlots.get(i)] = tips[leafSlots.get(order[i])];
                rc.solve(perm, false);
                double cost = INF;
                for (int h = 0; h < rc.n; h++) cost = Math.min(cost, rc.c[root][h]);
                if (cost <= bc + TOL) le++;
                if (progress != null && it % 20 == 0) progress.accept((double) it / nperm);
            }
            r.p = (le + 1) / (double) (nperm + 1);
        }
        return r;
    }

    /** Resolves polytomies into ladders of zero-length branches; returns the number of nodes added. */
    static int binarise(Tree t) {
        int added = 0;
        for (Node u : t.root.postorder()) {
            while (u.children.size() > 2) {
                Node a = u.children.remove(u.children.size() - 1), b = u.children.remove(u.children.size() - 1);
                Node x = new Node();
                x.length = 0;
                x.add(b);
                x.add(a);
                u.add(x);
                added++;
            }
        }
        return added;
    }

    private void setHost(Tree t) {
        hostNodes = t.root.preorder();
        n = hostNodes.size();
        Map<Node, Integer> idx = new IdentityHashMap<>();
        for (int i = 0; i < n; i++) idx.put(hostNodes.get(i), i);
        h1 = new int[n];
        h2 = new int[n];
        end = new int[n];
        for (int i = n - 1; i >= 0; i--) {
            Node u = hostNodes.get(i);
            if (u.isLeaf()) {
                h1[i] = h2[i] = -1;
                end[i] = i + 1;
            } else {
                h1[i] = idx.get(u.children.get(0));
                h2[i] = idx.get(u.children.get(1));
                end[i] = Math.max(end[h1[i]], end[h2[i]]);
            }
        }
    }

    private void setPara(Tree t) {
        paraNodes = t.root.postorder();
        m = paraNodes.size();
        Map<Node, Integer> idx = new IdentityHashMap<>();
        for (int i = 0; i < m; i++) idx.put(paraNodes.get(i), i);
        pa = new int[m];
        pb = new int[m];
        for (int i = 0; i < m; i++) {
            Node u = paraNodes.get(i);
            pa[i] = u.isLeaf() ? -1 : idx.get(u.children.get(0));
            pb[i] = u.isLeaf() ? -1 : idx.get(u.children.get(1));
        }
        c = new double[m][n];
        cc = new double[m][n];
        in = new double[m][n];
        inC = new double[m][n];
        sub = new double[m][n];
        subC = new double[m][n];
        out = new double[m][n];
        outC = new double[m][n];
    }

    private boolean inside(int x, int h) { // x in the subtree of h
        return x >= h && x < end[h];
    }

    private void solve(int[][] tips, boolean counts) {
        for (int p = 0; p < m; p++) {
            double[] cp = c[p], ccp = cc[p];
            if (pa[p] < 0) {
                java.util.Arrays.fill(cp, INF);
                java.util.Arrays.fill(ccp, 0);
                for (int h : tips[p]) {
                    cp[h] = 0;
                    ccp[h] = 1;
                }
            } else {
                int a = pa[p], b = pb[p];
                for (int h = 0; h < n; h++) {
                    double best = INF, ways = 0;
                    if (h1[h] >= 0) {
                        int x = h1[h], y = h2[h];
                        double v = in[a][x] + in[b][y];
                        if (v < best - TOL) { best = v; ways = 0; }
                        if (Math.abs(v - best) <= TOL && v < INF) ways += counts ? inC[a][x] * inC[b][y] : 0;
                        v = in[a][y] + in[b][x];
                        if (v < best - TOL) { best = v; ways = 0; }
                        if (Math.abs(v - best) <= TOL && v < INF) ways += counts ? inC[a][y] * inC[b][x] : 0;
                    }
                    double v = D + in[a][h] + in[b][h];
                    if (v < best - TOL) { best = v; ways = 0; }
                    if (Math.abs(v - best) <= TOL && v < INF) ways += counts ? inC[a][h] * inC[b][h] : 0;
                    v = T + in[a][h] + out[b][h];
                    if (v < best - TOL) { best = v; ways = 0; }
                    if (Math.abs(v - best) <= TOL && v < INF) ways += counts ? inC[a][h] * outC[b][h] : 0;
                    v = T + in[b][h] + out[a][h];
                    if (v < best - TOL) { best = v; ways = 0; }
                    if (Math.abs(v - best) <= TOL && v < INF) ways += counts ? inC[b][h] * outC[a][h] : 0;
                    cp[h] = best;
                    ccp[h] = ways;
                }
            }
            // in (mapped at h or below, with a loss per level) and sub (best mapping within the subtree of h)
            double[] ip = in[p], icp = inC[p], sp = sub[p], scp = subC[p];
            for (int h = n - 1; h >= 0; h--) {
                double iv = cp[h], ic = ccp[h], sv = cp[h], sc = ccp[h];
                if (h1[h] >= 0) {
                    for (int ch : new int[]{h1[h], h2[h]}) {
                        double v = ip[ch] + L;
                        if (v < iv - TOL) { iv = v; ic = icp[ch]; }
                        else if (Math.abs(v - iv) <= TOL && v < INF) ic += icp[ch];
                        v = sp[ch];
                        if (v < sv - TOL) { sv = v; sc = scp[ch]; }
                        else if (Math.abs(v - sv) <= TOL && v < INF) sc += scp[ch];
                    }
                }
                ip[h] = iv;
                icp[h] = iv < INF ? ic : 0;
                sp[h] = sv;
                scp[h] = sv < INF ? sc : 0;
            }
            // out (best mapping on a host lineage that is neither ancestor nor descendant of h)
            double[] op = out[p], ocp = outC[p];
            op[0] = INF;
            ocp[0] = 0;
            for (int h = 0; h < n; h++) {
                if (h1[h] < 0) continue;
                int x = h1[h], y = h2[h];
                setOut(op, ocp, x, op[h], ocp[h], sp[y], scp[y]);
                setOut(op, ocp, y, op[h], ocp[h], sp[x], scp[x]);
            }
        }
    }

    private static void setOut(double[] op, double[] ocp, int at, double v1, double c1, double v2, double c2) {
        if (v1 < v2 - TOL) { op[at] = v1; ocp[at] = c1; }
        else if (v2 < v1 - TOL) { op[at] = v2; ocp[at] = c2; }
        else { op[at] = v1; ocp[at] = v1 < INF ? c1 + c2 : 0; }
    }

    // ------------------------------------------------------------------ sampling optimal reconciliations

    /** One reconciliation drawn at random among the optimal ones, every optimal one being equally likely. */
    private static final class Sample {
        final int[] events = new int[4]; // cospeciations, duplications, host switches, losses
        final Result asResult = new Result();
        // where each parasite node sits: host vertex for cospeciations and tips; host edge above a vertex otherwise
        final int[] at, kind, recipient;

        Sample(int m) {
            at = new int[m];
            kind = new int[m]; // 0 tip, 1 cospeciation, 2 duplication, 3 host switch
            recipient = new int[m];
            java.util.Arrays.fill(recipient, -1);
        }
    }

    private static int pick(SplittableRandom rnd, double[] w) {
        double tot = 0;
        for (double x : w) tot += x;
        if (!(tot > 0)) return 0;
        double u = rnd.nextDouble() * tot;
        for (int i = 0; i < w.length; i++) {
            u -= w[i];
            if (u < 0) return i;
        }
        return w.length - 1;
    }

    private void sampleOptimal(int root, double bc, Result r, long seed) {
        if (m < 3) return;
        long work = (long) m * n;
        int want = (int) Math.max(50, Math.min(1000, 20_000_000L / Math.max(1, work)));
        SplittableRandom rnd = new SplittableRandom(seed);
        List<Integer> roots = new ArrayList<>();
        for (int h = 0; h < n; h++) if (eq(c[root][h], bc)) roots.add(h);
        double[] rw = new double[roots.size()];
        for (int i = 0; i < rw.length; i++) rw[i] = cc[root][roots.get(i)];
        Sample firstConsistent = null;
        r.shownConsistent = consistent(fromResultTrace(root, r));
        for (int it = 0; it < want; it++) {
            Sample sm = new Sample(m);
            int h = roots.get(pick(rnd, rw));
            sampleAt(root, h, sm, rnd);
            r.samples++;
            for (int k = 0; k < 4; k++) {
                r.lo[k] = Math.min(r.lo[k], sm.events[k]);
                r.hi[k] = Math.max(r.hi[k], sm.events[k]);
            }
            if (consistent(sm)) {
                r.consistentSamples++;
                if (firstConsistent == null) firstConsistent = sm;
            }
        }
        if (!r.shownConsistent && firstConsistent != null) {
            // show a time-consistent optimal reconciliation instead of the first one traced
            Result q = firstConsistent.asResult;
            r.events.clear();
            r.events.addAll(q.events);
            r.cospeciations = firstConsistent.events[0];
            r.duplications = firstConsistent.events[1];
            r.transfers = firstConsistent.events[2];
            r.losses = firstConsistent.events[3];
            r.shownConsistent = true;
        }
    }

    /** The deterministic trace again, recorded as positions so that its time consistency can be checked. */
    private Sample fromResultTrace(int root, Result r) {
        Sample sm = new Sample(m);
        int best = -1;
        for (int h = 0; h < n; h++) if (best < 0 || c[root][h] < c[root][best] - TOL) best = h;
        traceInto(root, best, sm);
        return sm;
    }

    private void traceInto(int p, int h, Sample sm) {
        sm.at[p] = h;
        if (pa[p] < 0) return;
        int a = pa[p], b = pb[p];
        double target = c[p][h];
        if (h1[h] >= 0) {
            int x = h1[h], y = h2[h];
            if (eq(in[a][x] + in[b][y], target)) { sm.kind[p] = 1; downInto(a, x, sm); downInto(b, y, sm); return; }
            if (eq(in[a][y] + in[b][x], target)) { sm.kind[p] = 1; downInto(a, y, sm); downInto(b, x, sm); return; }
        }
        if (eq(D + in[a][h] + in[b][h], target)) { sm.kind[p] = 2; downInto(a, h, sm); downInto(b, h, sm); return; }
        int donor = eq(T + in[a][h] + out[b][h], target) ? a : b, rec = donor == a ? b : a;
        sm.kind[p] = 3;
        downInto(donor, h, sm);
        for (int g = 0; g < n; g++) {
            if (inside(g, h) || inside(h, g)) continue;
            if (eq(c[rec][g], out[rec][h])) {
                sm.recipient[p] = g;
                traceInto(rec, g, sm);
                return;
            }
        }
    }

    private void downInto(int p, int h, Sample sm) {
        while (!eq(in[p][h], c[p][h])) h = eq(in[p][h], in[p][h1[h]] + L) ? h1[h] : h2[h];
        traceInto(p, h, sm);
    }

    private void sampleAt(int p, int h, Sample sm, SplittableRandom rnd) {
        sm.at[p] = h;
        if (pa[p] < 0) return;
        int a = pa[p], b = pb[p];
        double target = c[p][h];
        double[] w = new double[5];
        int x = h1[h], y = h2[h];
        if (x >= 0) {
            if (eq(in[a][x] + in[b][y], target)) w[0] = inC[a][x] * inC[b][y];
            if (eq(in[a][y] + in[b][x], target)) w[1] = inC[a][y] * inC[b][x];
        }
        if (eq(D + in[a][h] + in[b][h], target)) w[2] = inC[a][h] * inC[b][h];
        if (eq(T + in[a][h] + out[b][h], target)) w[3] = inC[a][h] * outC[b][h];
        if (eq(T + in[b][h] + out[a][h], target)) w[4] = inC[b][h] * outC[a][h];
        int k = pick(rnd, w);
        Event e = new Event();
        e.paraTaxa.addAll(labels(paraNodes.get(p)));
        e.hostTaxa.addAll(labels(hostNodes.get(h)));
        switch (k) {
            case 0, 1 -> {
                sm.kind[p] = 1;
                sm.events[0]++;
                e.type = Type.COSPECIATION;
                sm.asResult.events.add(e);
                sampleDown(a, k == 0 ? x : y, sm, rnd);
                sampleDown(b, k == 0 ? y : x, sm, rnd);
            }
            case 2 -> {
                sm.kind[p] = 2;
                sm.events[1]++;
                e.type = Type.DUPLICATION;
                sm.asResult.events.add(e);
                sampleDown(a, h, sm, rnd);
                sampleDown(b, h, sm, rnd);
            }
            default -> {
                int donor = k == 3 ? a : b, rec = donor == a ? b : a;
                sm.kind[p] = 3;
                sm.events[2]++;
                e.type = Type.TRANSFER;
                sm.asResult.events.add(e);
                sampleDown(donor, h, sm, rnd);
                List<Integer> gs = new ArrayList<>();
                for (int g = 0; g < n; g++) if (!inside(g, h) && !inside(h, g) && eq(c[rec][g], out[rec][h])) gs.add(g);
                double[] gw = new double[gs.size()];
                for (int i = 0; i < gw.length; i++) gw[i] = cc[rec][gs.get(i)];
                int g = gs.isEmpty() ? h : gs.get(pick(rnd, gw));
                sm.recipient[p] = g;
                e.recipientTaxa.addAll(labels(hostNodes.get(g)));
                sampleAt(rec, g, sm, rnd);
            }
        }
    }

    private void sampleDown(int p, int h, Sample sm, SplittableRandom rnd) {
        while (true) {
            double here = eq(in[p][h], c[p][h]) ? cc[p][h] : 0;
            double l = h1[h] >= 0 && eq(in[p][h], in[p][h1[h]] + L) ? inC[p][h1[h]] : 0;
            double r2 = h1[h] >= 0 && eq(in[p][h], in[p][h2[h]] + L) ? inC[p][h2[h]] : 0;
            int k = pick(rnd, new double[]{here, l, r2});
            if (k == 0) break;
            sm.events[3]++;
            h = k == 1 ? h1[h] : h2[h];
        }
        sampleAt(p, h, sm, rnd);
    }

    /**
     * Whether the events can be put in one time order on the host tree (Tofigh, Hallett and
     * Lagergren 2011): host nodes are ordered from the root down; a cospeciation happens at its host
     * node; a duplication or host switch happens on the host branch above its host node; a host
     * switch also happens on the branch above the recipient; and every parasite node comes before
     * its children. The events are consistent when these "before" relations have no cycle.
     */
    private boolean consistent(Sample sm) {
        int nodes = n + m;
        List<List<Integer>> next = new ArrayList<>(nodes);
        for (int i = 0; i < nodes; i++) next.add(new ArrayList<>());
        int[] parent = new int[n];
        java.util.Arrays.fill(parent, -1);
        for (int h = 0; h < n; h++) {
            if (h1[h] < 0) continue;
            parent[h1[h]] = h;
            parent[h2[h]] = h;
            next.get(h).add(h1[h]);
            next.get(h).add(h2[h]);
        }
        int[] id = new int[m];
        for (int p = 0; p < m; p++) id[p] = pa[p] < 0 || sm.kind[p] == 1 ? sm.at[p] : n + p; // tips and cospeciations sit on host nodes
        for (int p = 0; p < m; p++) {
            if (pa[p] < 0 || sm.kind[p] == 1) continue;
            int h = sm.at[p], me = id[p];
            if (parent[h] >= 0) next.get(parent[h]).add(me);
            next.get(me).add(h);
            if (sm.kind[p] == 3 && sm.recipient[p] >= 0) {
                int g = sm.recipient[p];
                if (parent[g] >= 0) next.get(parent[g]).add(me);
                next.get(me).add(g);
            }
        }
        for (int p = 0; p < m; p++) {
            if (pa[p] < 0) continue;
            if (id[pa[p]] != id[p]) next.get(id[p]).add(id[pa[p]]);
            if (id[pb[p]] != id[p]) next.get(id[p]).add(id[pb[p]]);
        }
        int[] indeg = new int[nodes];
        for (List<Integer> l : next) for (int v : l) indeg[v]++;
        java.util.ArrayDeque<Integer> q = new java.util.ArrayDeque<>();
        for (int i = 0; i < nodes; i++) if (indeg[i] == 0) q.add(i);
        int seen = 0;
        while (!q.isEmpty()) {
            int u = q.poll();
            seen++;
            for (int v : next.get(u)) if (--indeg[v] == 0) q.add(v);
        }
        return seen == nodes;
    }

    // ------------------------------------------------------------------ one optimal reconciliation

    private void trace(int p, int h, Result r) {
        if (pa[p] < 0) return;
        int a = pa[p], b = pb[p];
        double target = c[p][h];
        Event e = new Event();
        e.paraTaxa.addAll(labels(paraNodes.get(p)));
        e.hostTaxa.addAll(labels(hostNodes.get(h)));
        if (h1[h] >= 0) {
            int x = h1[h], y = h2[h];
            if (eq(in[a][x] + in[b][y], target)) {
                e.type = Type.COSPECIATION;
                r.cospeciations++;
                r.events.add(e);
                down(a, x, r);
                down(b, y, r);
                return;
            }
            if (eq(in[a][y] + in[b][x], target)) {
                e.type = Type.COSPECIATION;
                r.cospeciations++;
                r.events.add(e);
                down(a, y, r);
                down(b, x, r);
                return;
            }
        }
        if (eq(D + in[a][h] + in[b][h], target)) {
            e.type = Type.DUPLICATION;
            r.duplications++;
            r.events.add(e);
            down(a, h, r);
            down(b, h, r);
            return;
        }
        int donor = eq(T + in[a][h] + out[b][h], target) ? a : b, rec = donor == a ? b : a;
        e.type = Type.TRANSFER;
        r.transfers++;
        r.events.add(e);
        down(donor, h, r);
        for (int g = 0; g < n; g++) {
            if (inside(g, h) || inside(h, g)) continue;
            if (eq(c[rec][g], out[rec][h])) {
                e.recipientTaxa.addAll(labels(hostNodes.get(g)));
                trace(rec, g, r);
                return;
            }
        }
    }

    private void down(int p, int h, Result r) {
        while (!eq(in[p][h], c[p][h])) {
            r.losses++;
            h = eq(in[p][h], in[p][h1[h]] + L) ? h1[h] : h2[h];
        }
        trace(p, h, r);
    }

    private static boolean eq(double a, double b) {
        return Math.abs(a - b) <= TOL;
    }

    private static List<String> labels(Node u) {
        List<String> out = new ArrayList<>();
        for (Node l : u.leaves()) if (l.label != null) out.add(l.label);
        return out;
    }

    // ------------------------------------------------------------------ text

    static String costs(Result r) {
        return "duplication " + num(r.dc) + ", host switch " + num(r.tc) + ", loss " + num(r.lc);
    }

    static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.3g", v);
    }

    static String count(double c) {
        return c < 1e15 ? String.valueOf((long) Math.rint(c)) : String.format(Locale.ROOT, "%.3g", c);
    }

    private static String pl(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    static String report(Result r) {
        StringBuilder b = new StringBuilder("Event-based reconciliation (" + costs(r) + ", cospeciation 0)\n");
        b.append("  minimum cost ").append(num(r.cost)).append(" in ").append(count(r.count)).append(" optimal reconciliation")
                .append(r.count == 1 ? "" : "s").append("\n");
        b.append("  the one shown").append(r.shownConsistent ? " (time-consistent)" : "").append(": ")
                .append(pl(r.cospeciations, "cospeciation", "cospeciations")).append(", ")
                .append(pl(r.duplications, "duplication", "duplications")).append(", ").append(pl(r.transfers, "host switch", "host switches"))
                .append(", ").append(pl(r.losses, "loss", "losses")).append("\n");
        if (r.samples > 0) {
            b.append("  across ").append(r.samples).append(" optimal reconciliations sampled at random: ")
                    .append(range(r, 0)).append(" cospeciations, ").append(range(r, 1)).append(" duplications, ")
                    .append(range(r, 2)).append(" host switches, ").append(range(r, 3)).append(" losses\n");
            b.append("  time consistency: ").append(r.consistentSamples).append(" of ").append(r.samples)
                    .append(" sampled reconciliations can be ordered in time on the host tree");
            if (r.consistentSamples == 0)
                b.append("; none could, so an optimal reconciliation may need host switches to lineages that did not yet exist,\n"
                        + "  and a time-consistent one would cost more (dated trees and Jane or eMPRess can find it)");
            b.append("\n");
        }
        if (r.nperm > 0) b.append("  P ").append(Cophylo.pval(r.p, r.nperm)).append(" (cost no greater than observed in ")
                .append(r.nperm).append(" random tip mappings)\n");
        if (r.resolvedHost + r.resolvedPara > 0)
            b.append("  polytomies resolved arbitrarily: ").append(r.resolvedHost).append(" host, ").append(r.resolvedPara).append(" parasite nodes added\n");
        if (r.multiHost > 0) b.append("  ").append(r.multiHost).append(" parasite tips with several hosts were placed on whichever host costs least\n");
        return b.toString();
    }

    private static String range(Result r, int k) {
        return r.lo[k] == r.hi[k] ? String.valueOf(r.lo[k]) : r.lo[k] + " to " + r.hi[k];
    }
}
