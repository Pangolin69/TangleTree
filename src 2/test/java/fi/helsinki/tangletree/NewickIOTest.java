package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class NewickIOTest {
    @Test
    void parsesLabelsLengthsAndSupport() throws Exception {
        Tree t = NewickIO.parse("((A_1:0.1,'B c':0.2)95/100:0.3,(C,D)80:0.1,E);");
        assertEquals(5, t.leaves().size());
        assertEquals("A_1", t.leaves().get(0).label);
        assertEquals("B c", t.leaves().get(1).label);
        assertEquals(0.2, t.leaves().get(1).length, 1e-12);
        t.parseSupport(0);
        assertEquals(100, t.root.children.get(0).support, 1e-12);
        t.parseSupport(1);
        assertEquals(95, t.root.children.get(0).support, 1e-12);
    }

    @Test
    void readsBeastAndNhxComments() throws Exception {
        Tree t = NewickIO.parse("((A[&height=0],B[&height=0])[&posterior=0.97,height=1.5,height_95%_HPD={1.2,1.9}]:1.5,C[&&NHX:S=human:E=1.1]:3);");
        Node ab = t.root.children.get(0);
        assertEquals("0.97", ab.attr("posterior"));
        assertArrayEquals(new double[]{1.2, 1.9}, NewickIO.numbers(ab.attr("height_95%_HPD")), 1e-12);
        assertEquals("human", t.leaves().get(2).attr("S"));
        t.parseSupport("posterior");
        assertEquals(0.97, ab.support, 1e-12);
    }

    @Test
    void readsNexusWithTranslate() throws Exception {
        String nex = "#NEXUS\nbegin trees;\n translate 1 'Taxon one', 2 B_two, 3 C;\n tree t1 = [&R] ((1:0.1,2:0.2)95:0.3,3:0.4);\nend;\n";
        List<Tree> trees = NewickIO.parseAny(nex);
        assertEquals("t1", trees.get(0).name);
        assertEquals("Taxon one", trees.get(0).leaves().get(0).label);
        assertEquals("((\'Taxon one\':0.1,B_two:0.2)95:0.3,C:0.4);", NewickIO.write(trees.get(0), true));
    }

    @Test
    void writeThenReadGivesTheSameTree() throws Exception {
        Tree t = TestTrees.random(40, new java.util.Random(3), false);
        String w = NewickIO.write(t, true);
        assertEquals(w, NewickIO.write(NewickIO.parse(w), true));
    }

    @Test
    void reportsUnbalancedParentheses() {
        assertThrows(java.io.IOException.class, () -> NewickIO.parse("((A,B),C;"));
    }
}
