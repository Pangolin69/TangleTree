package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OutputTest {
    @TempDir
    Path dir;

    private Session demo(boolean three) {
        Session ses = new Session(Demo.settings(three));
        ses.loadAll();
        ses.rebuild(true);
        return ses;
    }

    @Test
    void demoKeepsItsFigureLayout() {
        Session ses = demo(false);
        assertEquals(13, ses.crossings[0], "the Fig. 7 tip order with exact ordering of the plastid tree");
    }

    @Test
    void writesEveryFormat() throws Exception {
        Session ses = demo(true);
        ses.s.dpi = 100;
        for (String ext : new String[]{"pdf", "svg", "png", "tif"}) {
            Path p = dir.resolve("fig." + ext);
            Exporter.export(ses, p);
            assertTrue(Files.size(p) > 1000, ext);
        }
        assertTrue(new String(Files.readAllBytes(dir.resolve("fig.pdf")), 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1).startsWith("%PDF"));
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(dir.resolve("fig.svg").toFile());
    }

    @Test
    void methodsTextHasNoColonsOrDashes() {
        for (Session ses : new Session[]{demo(false), demo(true)}) {
            ses.s.conflictMap = true;
            Compare.annotate(ses);
            Methods.Text t = Methods.build(ses);
            for (String txt : new String[]{t.methods(), t.caption()}) {
                assertFalse(txt.isBlank());
                assertFalse(txt.contains(":"), txt);
                assertFalse(txt.contains("–") || txt.contains("—"), txt);
            }
        }
    }

    @Test
    void examplesBuild() {
        for (String ex : new String[]{"dated", "hostparasite", "large"}) {
            Session ses = new Session(Demo.example(ex));
            ses.loadAll();
            ses.rebuild(true);
            assertTrue(ses.messages.stream().noneMatch(m -> m.contains("not found")), ex + " " + ses.messages);
            assertTrue(ses.crossings[0] >= 0);
            assertNotNull(new Renderer(ses, null).render());
        }
    }

    @Test
    void projectRoundTripKeepsOptionsAndOrder() throws Exception {
        Session ses = demo(true);
        Settings s = ses.s;
        s.conflictMap = true;
        s.dataColumns = "year:heat";
        s.trees[1].wedges = true;
        for (int i : ses.drawn()) s.savedOrders.put(i, Untangle.order(ses.work[i], ses.keyFn()));
        Path p = dir.resolve("p.tangle");
        s.save(p);
        Session back = TangleTree.open(p);
        assertTrue(back.s.conflictMap);
        assertEquals("year:heat", back.s.dataColumns);
        assertEquals(s.annotations.size(), back.s.annotations.size());
        assertEquals(s.groups.size(), back.s.groups.size());
        assertEquals(Untangle.order(ses.work[0], ses.keyFn()), Untangle.order(back.work[0], back.keyFn()));
    }

    @Test
    void undoRestoresSettingsAndTipOrder() {
        Session ses = demo(false);
        History h = new History();
        h.record(ses, "Start");
        java.util.List<String> before = Untangle.order(ses.work[1], ses.keyFn());
        ses.s.labelPt = 12;
        ses.work[1].root.reverseChildren();
        h.record(ses, "Other");
        Settings back = h.undo(ses);
        assertNotNull(back);
        assertEquals(7, back.labelPt, 1e-9);
        assertEquals(before, Untangle.order(ses.work[1], ses.keyFn()));
        Settings again = h.redo(ses);
        assertEquals(12, again.labelPt, 1e-9);
    }
}
