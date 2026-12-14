package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The command line, and trees with different numbers of taxa (30, 54 and 44 tips). */
class CliTest {

    private static Path res(String name) throws Exception {
        return Path.of(CliTest.class.getResource("/uneven/" + name).toURI());
    }

    private static int run(String... args) {
        PrintStream out = System.out, err = System.err;
        try {
            return Cli.run(List.of(args));
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
    }

    private static List<String> uneven(String... more) throws Exception {
        List<String> a = new ArrayList<>(List.of("-t", res("nuclear.tre").toString(), "-t", res("plastome.tre").toString(),
                "-t", res("mito.tre").toString(), "-m", res("taxa.tsv").toString(), "--set", "keepSharedOnly=false", "-q"));
        a.addAll(List.of(more));
        return a;
    }

    @Test
    void helpAndVersionSucceed() {
        assertEquals(0, run("--help"));
        assertEquals(0, run("-h"));
        assertEquals(0, run("render", "--help"));
        assertEquals(0, run("--version"));
        assertTrue(Cli.help().contains("--style"));
    }

    @Test
    void badInputGivesUsageStatus() throws Exception {
        assertEquals(2, run("render", "--no-such-option"));
        List<String> a = uneven("--set", "labelPts=8", "render", "x.pdf");
        assertEquals(2, run(a.toArray(String[]::new)));
        a = uneven("--set", "shorterTrees=middle", "render", "x.pdf");
        assertEquals(2, run(a.toArray(String[]::new)));
    }

    @Test
    void unevenTreesKeepEveryTipAndRoundTripThroughAProject(@TempDir Path dir) throws Exception {
        Path project = dir.resolve("u.tangle"), pdf = dir.resolve("u.pdf");
        List<String> a = uneven("--set", "shorterTrees=stretch", "--outgroup", "A=Solanum_sp01",
                "--group-colour", "clade 1=#E69F00",
                "--style", "tip:B:Solanum_sp30_A", "bold=true;colour=#D55E00",
                "--style", "branch:C:Solanum_sp41;Solanum_sp42", "colour=#0072B2;clade=true",
                "--annotate", "C:clade-label", "Solanum_sp41;Solanum_sp44", "mito only",
                "--save-project", project.toString(), "render", pdf.toString());
        assertEquals(0, run(a.toArray(String[]::new)));
        assertTrue(Files.size(pdf) > 1000);
        Session ses = TangleTree.open(project);
        assertEquals(30, ses.work[0].leaves().size());
        assertEquals(54, ses.work[1].leaves().size());
        assertEquals(44, ses.work[2].leaves().size());
        assertEquals(Settings.VAlign.STRETCH, ses.s.shorterTrees);
        assertTrue(ses.s.styles.keySet().stream().anyMatch(k -> k.startsWith("tip|B|")));
        assertTrue(ses.s.styles.keySet().stream().anyMatch(k -> k.startsWith("branch|C|")));
        assertEquals(1, ses.s.annotations.size());
        // the saved tip order comes back exactly, with two accessions of one species side by side
        List<String> before = Untangle.order(ses.work[1], ses.keyFn());
        Path again = dir.resolve("again.tangle");
        assertEquals(0, run(project.toString(), "save", again.toString(), "-q"));
        Session back = TangleTree.open(again);
        assertEquals(before, Untangle.order(back.work[1], back.keyFn()));
    }

    @Test
    void tipsWithoutAPartnerAreGreyAndShorterTreesAreCentred() throws Exception {
        Settings s = new Settings();
        s.trees[0].path = res("nuclear.tre").toString();
        s.trees[1].path = res("plastome.tre").toString();
        s.trees[2].path = res("mito.tre").toString();
        s.mappingFile = res("taxa.tsv").toString();
        s.keepSharedOnly = false;
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        Renderer r = new Renderer(ses, null);
        r.render();
        // species 41 to 44 occur only in the mitochondrial tree
        long grey = r.unmatched.stream().filter(n -> n.label.matches("Solanum_sp4[1-4]")).count();
        assertEquals(4, grey);
        assertEquals(4, r.unmatched.size());
        // the 30-tip tree sits in the middle of the 54 rows
        double topA = Double.MAX_VALUE, topB = Double.MAX_VALUE;
        for (Renderer.Pick p : r.picks) {
            if (p.part() != Style.Part.TIP) continue;
            double y = p.area().getBounds2D().getCenterY();
            if (p.tree() == 0) topA = Math.min(topA, y);
            if (p.tree() == 1) topB = Math.min(topB, y);
        }
        double row = s.rowHeightMm * Renderer.MM;
        assertEquals(12 * row, topA - topB, row * 0.5);
    }

    @Test
    void checkExitsWithThreeOnProblems(@TempDir Path dir) throws Exception {
        List<String> a = uneven("--preset", "nature1", "check", dir.resolve("c.txt").toString());
        assertEquals(3, run(a.toArray(String[]::new)));
        assertTrue(Files.readString(dir.resolve("c.txt"), StandardCharsets.UTF_8).contains("print"));
    }

    @Test
    void settingsListCoversTreeKeys() {
        String l = Cli.settingsList(new Settings(), "");
        assertTrue(l.contains("treeX.outgroup"));
        assertTrue(l.contains("shorterTrees\tTOP|CENTRE|STRETCH\tCENTRE"));
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        assertTrue(b.size() == 0);
    }
}
