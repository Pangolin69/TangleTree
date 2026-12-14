package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The dynamic programme against exhaustive enumeration of every mapping on small random trees. */
class ReconcileTest {

    private static Node random(Random rnd, List<Node> leaves) {
        List<Node> pool = new ArrayList<>(leaves);
        while (pool.size() > 1) {
            Node a = pool.remove(rnd.nextInt(pool.size())), b = pool.remove(rnd.nextInt(pool.size()));
            Node u = new Node();
            u.add(a);
            u.add(b);
            pool.add(u);
        }
        return pool.get(0);
    }

    private static Node leaf(String name) {
        Node n = new Node();
        n.label = name;
        return n;
    }

    @Test
    void optimumAndCountMatchEnumeration() {
        Random rnd = new Random(7);
        double D = 2, T = 3, L = 1;
        for (int rep = 0; rep < 60; rep++) {
            int nh = 3 + rnd.nextInt(3), np = 3 + rnd.nextInt(3);
            List<Node> hl = new ArrayList<>(), pl = new ArrayList<>();
            for (int i = 0; i < nh; i++) hl.add(leaf("h" + i));
            for (int i = 0; i < np; i++) pl.add(leaf("p" + i));
            Tree ht = new Tree(random(rnd, hl)), pt = new Tree(random(rnd, pl));
            Cophylo.Data d = new Cophylo.Data();
            d.hostPruned = ht;
            d.paraPruned = pt;
            for (Node l : ht.leaves()) d.hosts.add(l.label);
            for (Node l : pt.leaves()) d.paras.add(l.label);
            int[] hostOf = new int[np];
            List<int[]> links = new ArrayList<>();
            for (int j = 0; j < np; j++) {
                hostOf[j] = rnd.nextInt(nh);
                links.add(new int[]{hostOf[j], j});
            }
            d.links = links.toArray(new int[0][]);
            Reconcile.Result r = Reconcile.run(d, D, T, L, 0, 1, null);

            // exhaustive enumeration
            List<Node> hn = ht.root.preorder();
            Map<Node, Integer> depth = new IdentityHashMap<>();
            for (Node u : hn) depth.put(u, u.parent == null ? 0 : depth.get(u.parent) + 1);
            Map<String, Node> hostLeaf = new HashMap<>();
            for (Node l : ht.leaves()) hostLeaf.put(l.label, l);
            List<Node> internal = new ArrayList<>();
            for (Node u : pt.root.postorder()) if (!u.isLeaf()) internal.add(u);
            Map<Node, Node> map = new IdentityHashMap<>();
            for (Node l : pt.leaves()) map.put(l, hostLeaf.get(d.hosts.get(hostOf[d.paras.indexOf(l.label)])));
            double[] best = {Double.POSITIVE_INFINITY};
            long[] ways = {0};
            enumerate(0, internal, hn, map, depth, D, T, L, best, ways);
            assertEquals(best[0], r.cost, 1e-9, "cost, case " + rep);
            assertEquals(ways[0], r.count, 1e-9, "number of optimal reconciliations, case " + rep);
            assertEquals(r.cost, D * r.duplications + T * r.transfers + L * r.losses, 1e-9, "traced events add up, case " + rep);
            assertEquals(np - 1, r.cospeciations + r.duplications + r.transfers);
            // the sampled reconciliations bracket the one shown
            assertTrue(r.samples >= 50);
            int[] shown = {r.cospeciations, r.duplications, r.transfers, r.losses};
            for (int k = 0; k < 4; k++) assertTrue(r.lo[k] <= shown[k] && shown[k] <= r.hi[k], "range " + k + ", case " + rep);
            // without host switches every reconciliation can be ordered in time
            Reconcile.Result noSwitch = Reconcile.run(d, D, 1000, L, 0, 1, null);
            assertEquals(0, noSwitch.hi[2]);
            assertEquals(noSwitch.samples, noSwitch.consistentSamples, "case " + rep);
        }
    }

    private static void enumerate(int i, List<Node> internal, List<Node> hn, Map<Node, Node> map, Map<Node, Integer> depth,
                                  double D, double T, double L, double[] best, long[] ways) {
        if (i == internal.size()) {
            double c = 0;
            for (Node p : internal) {
                double e = event(map.get(p), map.get(p.children.get(0)), map.get(p.children.get(1)), depth, D, T, L);
                if (Double.isInfinite(e)) return;
                c += e;
            }
            if (c < best[0] - 1e-9) {
                best[0] = c;
                ways[0] = 1;
            } else if (Math.abs(c - best[0]) <= 1e-9) ways[0]++;
            return;
        }
        for (Node h : hn) {
            map.put(internal.get(i), h);
            enumerate(i + 1, internal, hn, map, depth, D, T, L, best, ways);
        }
    }

    private static boolean below(Node x, Node h) { // x equal to h or a descendant
        for (Node u = x; u != null; u = u.parent) if (u == h) return true;
        return false;
    }

    private static double event(Node h, Node a, Node b, Map<Node, Integer> depth, double D, double T, double L) {
        boolean da = below(a, h), db = below(b, h);
        boolean ia = !da && !below(h, a), ib = !db && !below(h, b);
        int dh = depth.get(h);
        if (da && db) {
            if (!h.isLeaf()) {
                Node x = h.children.get(0), y = h.children.get(1);
                if (below(a, x) && below(b, y) || below(a, y) && below(b, x))
                    return L * (depth.get(a) - dh - 1 + depth.get(b) - dh - 1);
            }
            return D + L * (depth.get(a) - dh + depth.get(b) - dh);
        }
        if (da && ib) return T + L * (depth.get(a) - dh);
        if (db && ia) return T + L * (depth.get(b) - dh);
        return Double.POSITIVE_INFINITY;
    }
}
