package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

class UntangleTest {
    static final Function<Node, Set<String>> KEY = n -> Set.of(n.label);

    static long brute(Tree a, Tree b, Function<Node, Set<String>> mk) {
        List<Node> la = a.leaves(), lb = b.leaves();
        List<int[]> e = new ArrayList<>();
        for (int i = 0; i < la.size(); i++)
            for (int j = 0; j < lb.size(); j++) {
                boolean share = false;
                for (String k : mk.apply(la.get(i))) if (mk.apply(lb.get(j)).contains(k)) share = true;
                if (share) e.add(new int[]{i, j});
            }
        long c = 0;
        for (int x = 0; x < e.size(); x++)
            for (int y = x + 1; y < e.size(); y++) {
                int[] p = e.get(x), q = e.get(y);
                if ((long) (p[0] - q[0]) * (p[1] - q[1]) < 0) c++;
            }
        return c;
    }

    @Test
    void crossingCountMatchesBruteForce() {
        Random r = new Random(5);
        for (int rep = 0; rep < 50; rep++) {
            Tree a = TestTrees.random(30, r, false), b = TestTrees.random(30, r, false);
            Untangle.shuffle(b, r);
            assertEquals(brute(a, b, KEY), Untangle.crossings(a, b, KEY));
        }
    }

    @Test
    void manyToManyCrossingsMatchBruteForce() {
        Random r = new Random(9);
        Function<Node, Set<String>> mk = n -> {
            int i = Integer.parseInt(n.label.substring(1));
            return i % 3 == 0 ? Set.of("k" + (i / 2), "k" + (i / 2 + 1)) : Set.of("k" + (i / 2));
        };
        for (int rep = 0; rep < 30; rep++) {
            Tree a = TestTrees.random(20, r, false), b = TestTrees.random(20, r, false);
            assertEquals(brute(a, b, mk), Untangle.crossings(a, b, mk));
        }
    }

    /** Smallest crossing count over every rotation of a small binary tree. */
    static long optimum(Tree free, Tree fixed) {
        List<Node> internal = free.internalNodes();
        long best = Long.MAX_VALUE;
        for (int mask = 0; mask < (1 << internal.size()); mask++) {
            for (int i = 0; i < internal.size(); i++) if ((mask >> i & 1) == 1) internal.get(i).reverseChildren();
            best = Math.min(best, Untangle.crossings(fixed, free, KEY));
            for (int i = 0; i < internal.size(); i++) if ((mask >> i & 1) == 1) internal.get(i).reverseChildren();
        }
        return best;
    }

    @Test
    void oneSidedStepIsExactForBinaryTrees() {
        Random r = new Random(13);
        for (int rep = 0; rep < 60; rep++) {
            Tree fixed = TestTrees.random(9, r, true), free = TestTrees.random(9, r, true);
            Untangle.shuffle(fixed, r);
            long opt = optimum(free, fixed);
            Untangle.exactOneSided(free, List.of(fixed), KEY, false);
            assertEquals(opt, Untangle.crossings(fixed, free, KEY));
        }
    }

    @Test
    void identicalTreesUntangleToZero() {
        Random r = new Random(17);
        Tree a = TestTrees.random(60, r, false), b = a.copy();
        Untangle.shuffle(b, r);
        Untangle.exactOneSided(b, List.of(a), KEY, false);
        assertEquals(0, Untangle.crossings(a, b, KEY));
    }

    @Test
    void bestOrderSolvesSmallPolytomiesExactly() {
        Random r = new Random(21);
        for (int rep = 0; rep < 200; rep++) {
            int k = 3 + r.nextInt(4);
            long[][] c = new long[k][k];
            for (int i = 0; i < k; i++) for (int j = 0; j < k; j++) if (i != j) c[i][j] = r.nextInt(20);
            int[] got = Untangle.bestOrder(c);
            long g = 0;
            for (int i = 0; i < k; i++) for (int j = i + 1; j < k; j++) g += c[got[i]][got[j]];
            assertTrue(g <= bruteOrder(c, new int[k], new boolean[k], 0));
        }
    }

    private static long bruteOrder(long[][] c, int[] perm, boolean[] used, int pos) {
        int k = c.length;
        if (pos == k) {
            long v = 0;
            for (int i = 0; i < k; i++) for (int j = i + 1; j < k; j++) v += c[perm[i]][perm[j]];
            return v;
        }
        long best = Long.MAX_VALUE;
        for (int i = 0; i < k; i++) {
            if (used[i]) continue;
            used[i] = true;
            perm[pos] = i;
            best = Math.min(best, bruteOrder(c, perm, used, pos + 1));
            used[i] = false;
        }
        return best;
    }
}
