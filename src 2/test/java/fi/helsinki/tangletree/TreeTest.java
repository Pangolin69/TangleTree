package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class TreeTest {
    /** Support of every non-trivial split, keyed by the side without taxon t0. */
    static Map<Set<String>, Double> splits(Tree t) {
        Set<String> all = new TreeSet<>();
        for (Node l : t.leaves()) all.add(l.label);
        Map<Set<String>, Double> m = new HashMap<>();
        for (Node n : t.root.preorder()) {
            if (n.isLeaf() || n == t.root || Double.isNaN(n.support)) continue;
            Set<String> s = new TreeSet<>();
            for (Node l : n.leaves()) s.add(l.label);
            if (s.contains("t0")) {
                Set<String> c = new TreeSet<>(all);
                c.removeAll(s);
                s = c;
            }
            if (s.size() < 2 || s.size() > all.size() - 2) continue; // trivial splits carry no information
            m.merge(s, n.support, Math::max); // both children of a two-way root carry the same split
        }
        return m;
    }

    @Test
    void supportStaysWithItsSplitWhenRerooting() {
        Random r = new Random(1);
        for (int rep = 0; rep < 30; rep++) {
            Tree t = TestTrees.random(25, r, rep % 2 == 0);
            Map<Set<String>, Double> before = splits(t);
            for (int k = 0; k < 40; k++) {
                List<Node> nodes = t.root.preorder();
                Node u = nodes.get(1 + r.nextInt(nodes.size() - 1));
                t.rerootAbove(u);
                assertEquals(before, splits(t), "rerooting changed the support of a split");
                assertEquals(25, t.leaves().size());
            }
        }
    }

    @Test
    void outgroupBecomesSisterToTheRest() throws Exception {
        Tree t = NewickIO.parse("((A,B)90,(C,D)80,(E,F)70);");
        t.parseSupport(0);
        List<Node> og = t.leaves().subList(4, 6);
        assertNull(t.rootWithOutgroup(og));
        assertEquals(2, t.root.children.size());
        assertEquals(2, t.root.children.get(0).leafCount());
    }

    @Test
    void pruningSuppressesUnaryNodes() throws Exception {
        Tree t = NewickIO.parse("((A:1,B:1):1,(C:1,D:1):1);");
        t.prune(l -> l.label.equals("A"));
        assertEquals("(B:2,(C:1,D:1):1);", NewickIO.write(t, true));
    }

    @Test
    void collapsingMovesChildrenToTheParent() throws Exception {
        Tree t = NewickIO.parse("(((A,B)50,C)90,D);");
        t.parseSupport(0);
        assertEquals(1, t.collapseBelow(70));
        assertEquals("((A,B,C)90,D);", NewickIO.write(t, false));
    }
}
