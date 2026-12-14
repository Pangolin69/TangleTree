package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;

/**
 * Tip ordering for tanglegrams. Tips connect when they share a match key, so a tip may have
 * several connectors (many-to-many).
 *
 * <p>With the neighbouring trees fixed, the crossings between connectors leaving two different
 * child subtrees of a node depend only on the order of those two subtrees. The best order can
 * therefore be chosen at every node independently, which gives the exact optimum of the one-sided
 * tanglegram problem for binary trees (Fernau et al. 2010). Polytomies with up to {@link #EXACT}
 * children are solved by trying every order; larger ones by sorting and adjacent swaps.
 */
final class Untangle {
    static final int EXACT = 7;

    private Untangle() {}

    /** Rows (0-based, in units of tips) of each match key in a tree; a key can occur on several tips. */
    static Map<String, List<Integer>> rows(Tree t, Function<Node, ? extends Collection<String>> mk) {
        Map<String, List<Integer>> m = new HashMap<>();
        List<Node> tips = t.leaves();
        for (int i = 0; i < tips.size(); i++)
            for (String k : mk.apply(tips.get(i))) m.computeIfAbsent(k, x -> new ArrayList<>()).add(i);
        return m;
    }

    /** Connector pairs (left row, right row, number of shared keys) between adjacent trees. */
    static List<int[]> pairs(Tree left, Tree right, Function<Node, ? extends Collection<String>> mk) {
        Map<String, List<Integer>> rr = rows(right, mk);
        List<Node> tips = left.leaves();
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < tips.size(); i++) {
            Map<Integer, Integer> w = new HashMap<>();
            for (String k : mk.apply(tips.get(i))) {
                List<Integer> r = rr.get(k);
                if (r != null) for (int j : r) w.merge(j, 1, Integer::sum);
            }
            for (Map.Entry<Integer, Integer> e : w.entrySet()) out.add(new int[]{i, e.getKey(), e.getValue()});
        }
        return out;
    }

    /** Number of crossing connector pairs; connectors sharing an end do not cross. */
    static long crossings(Tree left, Tree right, Function<Node, ? extends Collection<String>> mk) {
        List<int[]> p = pairs(left, right, mk);
        p.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[1], b[1]));
        int[] seq = new int[p.size()];
        for (int i = 0; i < seq.length; i++) seq[i] = p.get(i)[1];
        // equal left rows are sorted by right row, so they add no inversions; equal right rows count as no crossing
        return inversions(seq, new int[seq.length], 0, seq.length);
    }

    /** Mean taxon displacement in rows between connected tips. */
    static double displacement(Tree left, Tree right, Function<Node, ? extends Collection<String>> mk) {
        List<int[]> p = pairs(left, right, mk);
        if (p.isEmpty()) return 0;
        double d = 0;
        for (int[] x : p) d += Math.abs(x[0] - x[1]);
        return d / p.size();
    }

    private static long inversions(int[] a, int[] tmp, int lo, int hi) {
        if (hi - lo < 2) return 0;
        int mid = (lo + hi) >>> 1;
        long c = inversions(a, tmp, lo, mid) + inversions(a, tmp, mid, hi);
        int i = lo, j = mid, k = lo;
        while (i < mid && j < hi) {
            if (a[i] <= a[j]) tmp[k++] = a[i++];
            else {
                tmp[k++] = a[j++];
                c += mid - i;
            }
        }
        while (i < mid) tmp[k++] = a[i++];
        while (j < hi) tmp[k++] = a[j++];
        System.arraycopy(tmp, lo, a, lo, hi - lo);
        return c;
    }

    static List<String> order(Tree t, Function<Node, String> id) {
        List<String> out = new ArrayList<>();
        for (Node l : t.leaves()) out.add(id.apply(l));
        return out;
    }

    static Map<String, Double> positions(List<String> order) {
        Map<String, Double> pos = new HashMap<>();
        for (int i = 0; i < order.size(); i++) pos.putIfAbsent(order.get(i), (double) i);
        return pos;
    }

    /** Barycentric ordering: children sorted by the mean reference position of their tips' keys. */
    static void orderBy(Tree t, Map<String, Double> pos, Function<Node, ? extends Collection<String>> mk) {
        Map<Node, double[]> acc = new IdentityHashMap<>();
        for (Node n : t.root.postorder()) {
            double[] sc = new double[2];
            if (n.isLeaf()) {
                for (String k : mk.apply(n)) {
                    Double p = pos.get(k);
                    if (p != null) {
                        sc[0] += p;
                        sc[1] += 1;
                    }
                }
            } else {
                for (Node c : n.children) {
                    double[] cc = acc.get(c);
                    sc[0] += cc[0];
                    sc[1] += cc[1];
                }
                n.children.sort((x, y) -> Double.compare(mean(acc.get(x)), mean(acc.get(y))));
            }
            acc.put(n, sc);
        }
    }

    /** Mean row of each key, for barycentric ordering against a neighbour. */
    static Map<String, Double> meanRows(Tree t, Function<Node, ? extends Collection<String>> mk) {
        Map<String, Double> m = new HashMap<>();
        for (Map.Entry<String, List<Integer>> e : rows(t, mk).entrySet()) {
            double s = 0;
            for (int r : e.getValue()) s += r;
            m.put(e.getKey(), s / e.getValue().size());
        }
        return m;
    }

    private static double mean(double[] sc) {
        return sc[1] == 0 ? Double.POSITIVE_INFINITY : sc[0] / sc[1];
    }

    /**
     * Exact one-sided step: reorder the children of every node of t to minimise crossings with
     * the fixed neighbours (summed). fixRoot keeps the root's children as they are.
     */
    static void exactOneSided(Tree t, List<Tree> fixed, Function<Node, ? extends Collection<String>> mk, boolean fixRoot) {
        if (fixed.isEmpty()) return;
        int nb = fixed.size();
        List<Map<String, List<Integer>>> rr = new ArrayList<>();
        for (Tree f : fixed) rr.add(rows(f, mk));
        // sorted target rows of each subtree, per neighbour
        Map<Node, int[][]> targets = new IdentityHashMap<>();
        for (Node n : t.root.postorder()) {
            int[][] tg = new int[nb][];
            if (n.isLeaf()) {
                for (int b = 0; b < nb; b++) {
                    List<Integer> all = new ArrayList<>();
                    Set<Integer> seen = new HashSet<>();
                    for (String k : mk.apply(n)) {
                        List<Integer> r = rr.get(b).get(k);
                        if (r != null) for (int j : r) if (seen.add(j)) all.add(j);
                    }
                    tg[b] = all.stream().mapToInt(Integer::intValue).sorted().toArray();
                }
            } else {
                int k = n.children.size();
                if (k > 1 && !(fixRoot && n == t.root)) {
                    long[][] c = new long[k][k];
                    for (int i = 0; i < k; i++)
                        for (int j = 0; j < k; j++)
                            if (i != j) for (int b = 0; b < nb; b++)
                                c[i][j] += greater(targets.get(n.children.get(i))[b], targets.get(n.children.get(j))[b]);
                    int[] perm = bestOrder(c);
                    List<Node> ord = new ArrayList<>(k);
                    for (int p : perm) ord.add(n.children.get(p));
                    n.children.clear();
                    n.children.addAll(ord);
                }
                for (int b = 0; b < nb; b++) {
                    int total = 0;
                    for (Node ch : n.children) total += targets.get(ch)[b].length;
                    int[] m = new int[total];
                    int off = 0;
                    for (Node ch : n.children) {
                        int[] a = targets.get(ch)[b];
                        System.arraycopy(a, 0, m, off, a.length);
                        off += a.length;
                    }
                    Arrays.sort(m);
                    tg[b] = m;
                }
            }
            targets.put(n, tg);
        }
    }

    /** Pairs (p in a, q in b) with p > q; both sorted. Such pairs cross when a is placed above b. */
    static long greater(int[] a, int[] b) {
        long c = 0;
        int j = 0;
        for (int p : a) {
            while (j < b.length && b[j] < p) j++;
            c += j;
        }
        return c;
    }

    /** Order of items minimising the sum of c[i][j] over i placed before j. */
    static int[] bestOrder(long[][] c) {
        int k = c.length;
        if (k == 2) return c[0][1] <= c[1][0] ? new int[]{0, 1} : new int[]{1, 0};
        int[] cur = new int[k];
        for (int i = 0; i < k; i++) cur[i] = i;
        if (k <= EXACT) {
            int[] best = cur.clone();
            long bestCost = cost(cur, c);
            while (nextPermutation(cur)) {
                long v = cost(cur, c);
                if (v < bestCost) {
                    bestCost = v;
                    best = cur.clone();
                }
            }
            return best;
        }
        // large polytomy: sort by net preference, then adjacent swaps
        Integer[] o = new Integer[k];
        for (int i = 0; i < k; i++) o[i] = i;
        long[] score = new long[k];
        for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) score[i] += c[i][j] - c[j][i];
        Arrays.sort(o, (x, y) -> Long.compare(score[x], score[y]));
        for (int i = 0; i < k; i++) cur[i] = o[i];
        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 0; i + 1 < k; i++) {
                if (c[cur[i + 1]][cur[i]] < c[cur[i]][cur[i + 1]]) {
                    int x = cur[i];
                    cur[i] = cur[i + 1];
                    cur[i + 1] = x;
                    improved = true;
                }
            }
        }
        return cur;
    }

    private static long cost(int[] perm, long[][] c) {
        long v = 0;
        for (int i = 0; i < perm.length; i++) for (int j = i + 1; j < perm.length; j++) v += c[perm[i]][perm[j]];
        return v;
    }

    private static boolean nextPermutation(int[] a) {
        int i = a.length - 2;
        while (i >= 0 && a[i] >= a[i + 1]) i--;
        if (i < 0) return false;
        int j = a.length - 1;
        while (a[j] <= a[i]) j--;
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
        for (int l = i + 1, r = a.length - 1; l < r; l++, r--) {
            t = a[l];
            a[l] = a[r];
            a[r] = t;
        }
        return true;
    }

    /** Greedy rotations that lower the mean taxon displacement (crossings break ties). */
    static void refineDisplacement(Tree t, List<Tree> neighbours, Function<Node, ? extends Collection<String>> mk, boolean fixRoot, int maxPasses) {
        if (neighbours.isEmpty()) return;
        double[] best = dcost(t, neighbours, mk);
        for (int pass = 0; pass < maxPasses; pass++) {
            boolean improved = false;
            for (Node n : t.internalNodes()) {
                if (fixRoot && n == t.root) continue;
                int k = n.children.size();
                if (k < 2) continue;
                Collections.reverse(n.children);
                double[] c = dcost(t, neighbours, mk);
                if (better(c, best)) {
                    best = c;
                    improved = true;
                } else Collections.reverse(n.children);
                for (int i = 0; k > 2 && i + 1 < k; i++) {
                    Collections.swap(n.children, i, i + 1);
                    c = dcost(t, neighbours, mk);
                    if (better(c, best)) {
                        best = c;
                        improved = true;
                    } else Collections.swap(n.children, i, i + 1);
                }
            }
            if (!improved) break;
        }
    }

    private static boolean better(double[] a, double[] b) {
        return a[0] < b[0] - 1e-9 || (Math.abs(a[0] - b[0]) <= 1e-9 && a[1] < b[1]);
    }

    private static double[] dcost(Tree t, List<Tree> nbs, Function<Node, ? extends Collection<String>> mk) {
        double d = 0, c = 0;
        for (Tree n : nbs) {
            d += displacement(t, n, mk);
            c += crossings(t, n, mk);
        }
        return new double[]{d, c};
    }

    static void shuffle(Tree t, Random r) {
        for (Node n : t.internalNodes()) Collections.shuffle(n.children, r);
    }

    /** Move root children made only of outgroup tips to the bottom. */
    static void outgroupLast(Tree t, Set<Node> og) {
        if (og == null || og.isEmpty()) return;
        List<Node> keep = new ArrayList<>(), last = new ArrayList<>();
        for (Node c : t.root.children) {
            boolean all = true;
            for (Node l : c.leaves()) {
                boolean in = og.contains(l);
                if (!in && l.wedge != null) in = og.containsAll(l.wedge);
                if (!in) {
                    all = false;
                    break;
                }
            }
            (all ? last : keep).add(c);
        }
        t.root.children.clear();
        t.root.children.addAll(keep);
        t.root.children.addAll(last);
    }
}
