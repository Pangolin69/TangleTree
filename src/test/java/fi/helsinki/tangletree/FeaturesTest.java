package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** More than three trees, batch pages, the pre-export check, file exchange, autosave and free annotations. */
class FeaturesTest {

    private static Session session(Settings s) {
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        return ses;
    }

    @Test
    void fiveTreesInARow() {
        Settings s = Demo.settings(true);
        Properties p = s.toProperties(null);
        for (int i = 3; i < 5; i++) {
            char src = "AB".charAt(i - 3), dst = Settings.LETTERS.charAt(i);
            for (String k : List.copyOf(p.stringPropertyNames()))
                if (k.startsWith("tree" + src + ".")) p.setProperty("tree" + dst + "." + k.substring(6), p.getProperty(k));
        }
        Session ses = session(Settings.fromProperties(p, null));
        assertEquals(List.of(0, 1, 2, 3, 4), ses.drawn());
        ses.updateCrossings();
        for (int k = 0; k < 4; k++) assertTrue(ses.crossings[k] >= 0, "crossings for pair " + k);
        Renderer r = new Renderer(ses, null);
        r.render();
        for (int t = 0; t < 5; t++) {
            final int tt = t;
            assertTrue(r.picks.stream().anyMatch(q -> q.part() == Style.Part.TITLE && q.tree() == tt), "title of tree " + t);
        }
    }

    @Test
    void batchWritesOnePagePerTree(@TempDir Path dir) throws Exception {
        Session ses = session(Demo.settings(false));
        Path a = dir.resolve("a.tre"), b = dir.resolve("b.tre");
        Files.writeString(a, NewickIO.write(ses.raw[1], true));
        Files.writeString(b, NewickIO.write(ses.raw[0], true) + "\n" + NewickIO.write(ses.raw[1], true));
        Path out = dir.resolve("batch.pdf");
        String sum = Exporter.batch(ses, 1, List.of(a, b), out, null).summary();
        assertEquals(4, sum.strip().split("\n").length, "header and three pages");
        String pdf = Files.readString(out, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(pdf.contains("/Count 3"), "three pages");
    }

    @Test
    void checkFindsSmallTextAndColourBlindClashes() {
        Session ses = session(Demo.settings(false));
        Preflight.apply(ses.s, Preflight.preset("Nature, single column (89 mm)"));
        ses.s.figureWidthMm = 183; // too wide for the preset
        Preflight.Report r = Preflight.check(ses);
        assertTrue(r.printScale < 0.6);
        assertTrue(r.problems.stream().anyMatch(t -> t.contains("text items")));
        // red and green are a classic pair that deuteranopes confuse
        Color red = new Color(0xD62728), green = new Color(0x2CA02C);
        assertTrue(Preflight.deltaE(red, green) > 40);
        assertTrue(Preflight.deltaE(Preflight.simulate(red, Preflight.DEUTAN), Preflight.simulate(green, Preflight.DEUTAN)) < 20);
    }

    @Test
    void figTreeColoursRoundTrip() throws Exception {
        Session ses = session(Demo.settings(false));
        String nex = Interop.figTreeNexus(ses);
        List<Tree> trees = NewickIO.parseAny(nex);
        assertEquals(2, trees.size());
        int coloured = 0;
        for (Node l : trees.get(0).leaves()) if (Interop.figTreeColour(l) != null) coloured++;
        assertEquals(trees.get(0).leaves().size(), coloured, "every tip carries its group colour");
    }

    @Test
    void readsItolColoursAndLabels() {
        Session ses = session(Demo.settings(false));
        List<Node> tips = ses.rooted[0].leaves();
        String a = tips.get(0).label, b = tips.get(1).label;
        String colours = "TREE_COLORS\nSEPARATOR COMMA\nDATA\n" + a + "|" + b + ",clade,#ff0000,normal,2\n" + a + ",label,#0000ff,bold\nnot_a_tip,branch,#00ff00,normal,1\n";
        String msg = Interop.readItol(ses, 0, colours);
        assertTrue(msg.startsWith("2 entries"), "message: " + msg);
        assertTrue(msg.contains("1 not found"), msg);
        assertTrue(ses.s.styles.values().stream().anyMatch(st -> st.clade && Color.RED.equals(st.colour)));
        String labels = "LABELS\nSEPARATOR TAB\nDATA\n" + a + "\tRenamed taxon\n";
        assertTrue(Interop.readItol(ses, 0, labels).startsWith("1 entries"));
        assertTrue(ses.s.displayOverrides.containsValue("Renamed taxon"));
    }

    @Test
    void autosaveIsFoundAfterACrash(@TempDir Path dir) throws Exception {
        String old = System.getProperty("tangletree.home");
        System.setProperty("tangletree.home", dir.toString());
        try {
            Settings s = Demo.settings(false);
            s.trees[0].title = "unsaved title";
            Autosave.save(s, null);
            // pretend the copy belongs to a process that has died
            long dead = 999_999_999L;
            Files.move(Autosave.file(Autosave.pid()), Autosave.file(dead));
            Files.writeString(Autosave.lock(dead), "0");
            List<Path> lost = Autosave.orphans();
            assertEquals(1, lost.size());
            Settings back = Settings.load(lost.get(0));
            assertEquals("unsaved title", back.trees[0].title);
            Autosave.discard(lost.get(0));
            assertTrue(Autosave.orphans().isEmpty());
        } finally {
            if (old == null) System.clearProperty("tangletree.home");
            else System.setProperty("tangletree.home", old);
        }
    }

    @Test
    void freeItemsAndMovesAreSaved() {
        Settings s = Demo.settings(false);
        Settings.Free f = new Settings.Free();
        f.kind = Settings.Free.Kind.ARROW;
        f.x = 1;
        f.y = 2;
        f.x2 = 30;
        f.y2 = 40;
        s.free.add(f);
        Style moved = new Style();
        moved.dx = 12;
        moved.dy = -3;
        s.styles.put(Style.key(Style.Part.LEGEND, -1, null), moved);
        Settings c = s.copy();
        assertEquals(1, c.free.size());
        assertEquals(Settings.Free.Kind.ARROW, c.free.get(0).kind);
        assertEquals(40, c.free.get(0).y2, 1e-9);
        assertEquals(12, c.styles.get(Style.key(Style.Part.LEGEND, -1, null)).dx, 1e-9);
        Session ses = session(c);
        Renderer r = new Renderer(ses, null);
        r.render();
        assertNotNull(r.picks.stream().filter(p -> p.part() == Style.Part.FREE).findFirst().orElse(null));
        assertFalse(r.picks.isEmpty());
    }
}
