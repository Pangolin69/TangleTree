package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class CompareTest {
    /** Reference values computed with TreeDist 2.15.0 (R) on the demo trees, after rooting and pruning. */
    @Test
    void demoDistancesMatchTreeDist() {
        Session ses = new Session(Demo.settings(true));
        ses.loadAll();
        ses.rebuild(true);
        double[][] expect = {
                // a, b, after, nRF, nIRF, nCID, RF, IRF, CID
                {0, 1, 0, 0.5455, 0.6352, 0.3404, 24, 371.8691, 8.8429},
                {0, 1, 1, 0.5714, 0.6479, 0.3428, 24, 371.8691, 8.6568},
                {1, 2, 0, 0.6500, 0.6116, 0.4000, 26, 317.4280, 9.2795},
                {1, 2, 1, 0.6410, 0.6072, 0.3950, 25, 311.7001, 9.0208},
                {0, 2, 0, 0.5556, 0.4760, 0.3014, 20, 241.0866, 6.6617},
                {0, 2, 1, 0.5429, 0.4700, 0.2898, 19, 235.3587, 6.2997}};
        for (double[] e : expect) {
            Compare.Metrics m = Compare.metrics(ses, (int) e[0], (int) e[1], e[2] > 0);
            assertEquals(29, m.taxa);
            assertEquals(e[3], m.nrf, 1e-4);
            assertEquals(e[4], m.nirf, 1e-4);
            assertEquals(e[5], m.ncid, 1e-4);
            assertEquals(e[6], m.rf, 1e-9);
            assertEquals(e[7], m.irf, 1e-3);
            assertEquals(e[8], m.cid, 1e-3);
        }
    }

    @Test
    void identicalTreesHaveZeroDistance() {
        Tree t = TestTrees.random(30, new Random(2), false);
        Session ses = TestTrees.session(t, t.copy());
        Compare.Metrics m = Compare.metrics(ses, 0, 1, false);
        assertEquals(0, m.rf);
        assertEquals(0, m.irf, 1e-9);
        assertEquals(0, m.cid, 1e-9);
        assertEquals(0, m.quartet, 1e-12);
    }

    /** Quartet distance from splits (an independent route to the four-point method used in Compare). */
    @Test
    void quartetDistanceAgreesWithSplitMethod() {
        Random r = new Random(4);
        for (int rep = 0; rep < 8; rep++) {
            Tree a = TestTrees.random(14, r, rep % 2 == 0), b = TestTrees.random(14, r, true);
            Session ses = TestTrees.session(a, b);
            Compare.Universe u = Compare.universe(ses, 0, ses.rooted[0], 1, ses.rooted[1]);
            List<BitSet> sa = new ArrayList<>(Compare.splits(ses, 0, ses.rooted[0], u).keySet());
            List<BitSet> sb = new ArrayList<>(Compare.splits(ses, 1, ses.rooted[1], u).keySet());
            int n = u.size();
            long diff = 0, total = 0;
            for (int i = 0; i < n; i++)
                for (int j = i + 1; j < n; j++)
                    for (int k = j + 1; k < n; k++)
                        for (int l = k + 1; l < n; l++) {
                            int qa = quartet(sa, i, j, k, l), qb = quartet(sb, i, j, k, l);
                            total++;
                            if (qa >= 0 && qb >= 0 && qa != qb) diff++;
                        }
            assertEquals(diff / (double) total, Compare.metrics(ses, 0, 1, false).quartet, 1e-12);
        }
    }

    private static int quartet(List<BitSet> splits, int i, int j, int k, int l) {
        for (BitSet s : splits) {
            boolean a = s.get(i), b = s.get(j), c = s.get(k), d = s.get(l);
            if (a == b && c == d && a != c) return 0;
            if (a == c && b == d && a != b) return 1;
            if (a == d && b == c && a != b) return 2;
        }
        return -1;
    }

    @Test
    void conflictClassesFollowSupport() throws Exception {
        Tree a = NewickIO.parse("((((A,B)100,C)100,D)100,(E,F)100,G);");
        Tree b = NewickIO.parse("((((A,C)100,B)40,D)100,(E,F)100,G);");
        Session ses = TestTrees.session(a, b);
        ses.s.trees[1].weak = 70;
        ses.s.trees[1].strong = 95;
        ses.s.trees[0].strong = 95;
        Map<Node, Compare.Kind> out = new java.util.IdentityHashMap<>();
        List<Compare.ConflictRow> rows = Compare.conflicts(ses, 1, 0, out);
        assertEquals(1, rows.size());
        assertEquals(Compare.Kind.HARD, rows.get(0).kind);
        assertEquals("A; C", rows.get(0).taxa);
    }

    @Test
    void informationContentOfACherryInFiveTaxa() {
        // a split of 2 | 3 among five taxa is compatible with 3 of the 15 unrooted trees: log2(15/3) bits
        double[] ldf = new double[20];
        for (int k = 2; k < 20; k++) ldf[k] = ldf[k - 2] + Math.log(k) / Math.log(2);
        assertEquals(Math.log(5) / Math.log(2), Compare.splitInfo(2, 5, ldf), 1e-12);
    }
}
