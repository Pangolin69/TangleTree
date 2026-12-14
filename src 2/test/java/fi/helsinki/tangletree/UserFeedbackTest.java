package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The problems found by the five test users of a version before the first release, each as a regression test. */
class UserFeedbackTest {

    private static String res(String name) throws Exception {
        return Path.of(UserFeedbackTest.class.getResource("/feedback/" + name).toURI()).toString();
    }

    private static Session session(String a, String b, boolean sharedOnly) throws Exception {
        Settings s = new Settings();
        s.trees[0].path = res(a);
        s.trees[1].path = res(b);
        s.keepSharedOnly = sharedOnly;
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        return ses;
    }

    // ---------------------------------------------------------------- input is never dropped silently

    @Test
    void unreadableFilesStayReportedAfterRebuild() throws Exception {
        for (String bad : List.of("alignment.fasta", "empty.tre", "broken.tre")) {
            Session ses = session(bad, "other.tre", true);
            assertEquals(1, ses.loadErrors.size(), bad);
            assertTrue(ses.messages.get(0).startsWith("Tree A (" + bad + ")"), ses.messages.toString());
            ses.rebuild(false);
            assertTrue(ses.messages.stream().anyMatch(m -> m.contains(bad)), "the error survives a rebuild");
            assertFalse(ses.fatalProblems().isEmpty());
        }
    }

    @Test
    void byteOrderMarkIsIgnored() throws Exception {
        Session ses = session("bom.tre", "other.tre", true);
        assertTrue(ses.loadErrors.isEmpty());
        assertEquals(3, ses.work[0].leaves().size());
    }

    @Test
    void repeatedLabelsAndDisjointTreesAreReported() throws Exception {
        Session dup = session("dup.tre", "other.tre", true);
        assertTrue(dup.messages.stream().anyMatch(m -> m.contains("repeated tip labels 'A' (2 times)")));
        Session none = session("other.tre", "disjoint.tre", false);
        assertTrue(none.fatalProblems().stream().anyMatch(m -> m.contains("share no taxa")));
    }

    @Test
    void unknownNamesInTheAssociationTableAreListed() throws Exception {
        Settings s = new Settings();
        s.trees[0].path = res("rubus.tre");
        s.trees[1].path = res("peronospora.tre");
        s.associationFile = res("typo.csv");
        s.keepSharedOnly = false;
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        assertEquals(List.of("Ps_cesius_9", "Rubus_idaues"), ses.assocMissing, "the header row is not reported");
    }

    @Test
    void batchSkipsBadFilesAndKeepsTheRest(@TempDir Path dir) throws Exception {
        Session ses = session("astral.tre", "plastome.treefile", true);
        Path out = dir.resolve("b.pdf");
        Exporter.Batch b = Exporter.batch(ses, 1, List.of(Path.of(res("plastome.treefile")), Path.of(res("broken.tre")),
                Path.of(res("empty.tre")), Path.of(res("mb.con.tre"))), out, null);
        assertEquals(2, b.pages());
        assertEquals(2, b.skipped().size());
        assertTrue(b.skipped().get(0).startsWith("broken.tre"));
        assertTrue(Files.size(out) > 1000);
        assertTrue(b.summary().contains("\tskipped: the file is empty"));
        assertTrue(b.summary().split("\n")[0].contains("tree_in_file\tslot"));
    }

    // ---------------------------------------------------------------- support values

    @Test
    void astralAndMrBayesSupportIsFoundWithoutSettings() throws Exception {
        Session a = session("astral.tre", "plastome.treefile", true);
        assertEquals("pp1", a.stats[0].supportKeyUsed);
        assertEquals("LPP", a.stats[0].supportName);
        assertTrue(a.stats[0].collapsed > 0, "low local PP branches are collapsed");
        assertEquals("UFBoot", a.stats[1].supportName);
        assertEquals(70, a.stats[1].weak, 1e-9, "0.70 applied on the 0 to 100 scale");
        Session b = session("mb.con.tre", "plastome.treefile", true);
        assertEquals("prob", b.stats[0].supportKeyUsed);
        assertEquals("PP", b.stats[0].supportName);
    }

    @Test
    void bootstrapPercentagesAreNotReadAsProbabilities() throws Exception {
        Session ses = session("rubus.tre", "peronospora.tre", false);
        Session.Stats st = ses.stats[0];
        assertTrue(st.percent);
        assertEquals("BS", st.supportName);
        assertEquals(95, st.strong, 1e-9);
        assertEquals("branches with BS < 70 collapsed", ses.subtitle(0));
    }

    @Test
    void noSubtitleClaimsACollapseWithoutSupport() throws Exception {
        Session ses = session("other.tre", "dup.tre", true);
        assertFalse(ses.stats[0].hasSupport);
        assertEquals("", ses.subtitle(0));
        assertFalse(Methods.build(ses).methods().contains("collapsed ("));
    }

    // ---------------------------------------------------------------- figures and reports

    @Test
    void exportsMatchTheRequestedWidth(@TempDir Path dir) throws Exception {
        for (double w : new double[]{120, 174, 228}) {
            Session ses = new Session(Demo.settings(true));
            ses.loadAll();
            ses.rebuild(true);
            ses.s.figureWidthMm = w;
            Path pdf = dir.resolve("w.pdf");
            Exporter.export(ses, pdf);
            Matcher m = Pattern.compile("/MediaBox \\[0 0 ([\\d.]+) ").matcher(Files.readString(pdf, StandardCharsets.ISO_8859_1));
            assertTrue(m.find());
            assertEquals(w, Double.parseDouble(m.group(1)) / Renderer.MM, 0.6, "width " + w);
        }
    }

    @Test
    void safePaletteAvoidsColoursOfOtherMarks() {
        Session ses = new Session(Demo.settings(true));
        ses.loadAll();
        ses.rebuild(true);
        Preflight.applySafePalette(ses);
        Preflight.Report r = Preflight.check(ses);
        assertTrue(r.problems.stream().noneMatch(t -> t.startsWith("Colours that may be hard")), r.text());
        for (Settings.GroupStyle g : ses.s.groups) assertTrue(Set.of(Preflight.OKABE_ITO).contains(g.colour), g.name);
    }

    @Test
    void reconciliationReportsRangesAndTimeConsistency() throws Exception {
        Settings s = new Settings();
        s.trees[0].path = res("rubus.tre");
        s.trees[1].path = res("peronospora.tre");
        s.associationFile = res("typo.csv");
        s.keepSharedOnly = false;
        s.cophyloPermutations = 19;
        s.dtlPermutations = 19;
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        ses.runCophylo(null);
        Reconcile.Result r = ses.cophylo[0].recon;
        assertNotNull(r);
        assertTrue(r.samples >= 50);
        assertTrue(r.lo[0] <= r.cospeciations && r.cospeciations <= r.hi[0]);
        assertTrue(r.lo[2] <= r.transfers && r.transfers <= r.hi[2]);
        assertTrue(r.consistentSamples <= r.samples);
        if (r.consistentSamples > 0) assertTrue(r.shownConsistent);
        String rep = Cophylo.report(ses, ses.cophylo[0]);
        assertTrue(rep.contains("time consistency:"));
        assertFalse(rep.contains("not checked for consistency"));
    }

    @Test
    void speciesNamesAreItalicised() {
        assertEquals("*Solanum commersonii* PI243503", Taxa.italicNames("Solanum commersonii PI243503"));
        assertEquals("*Solanum brevicaule* subsp. *microdontum* 4", Taxa.italicNames("Solanum brevicaule subsp. microdontum 4"));
        assertEquals("*Solanum* sp. 12", Taxa.italicNames("Solanum sp. 12"));
        assertEquals("Okada 7303", Taxa.italicNames("Okada 7303"));
        assertEquals("*S. commersonii* Petota", Taxa.italicNames("S. commersonii Petota"));
        assertEquals("Ps idae 1", Taxa.italicNames("Ps idae 1"));
        assertEquals("*already* marked", Taxa.italicNames("*already* marked"));
    }

    @Test
    void titlesThatAreFileNamesAreNotUsedAsPhrases() throws Exception {
        Session ses = session("astral.tre", "plastome.treefile", true);
        String m = Methods.build(ses).methods();
        assertTrue(m.contains("tree A (astral.tre)"), m);
        assertFalse(m.contains("the astral"));
    }

    @Test
    void everySettingHasADescription() {
        java.util.Map<String, String[]> help = Cli.settingsHelp();
        String list = Cli.settingsList(new Settings(), "");
        for (String line : list.split("\n")) {
            String[] c = line.split("\t", -1);
            if (c.length < 4 || c[0].equals("key")) continue;
            assertNotNull(help.get(c[0]), "no description for " + c[0] + "; run tools/settings_help.py");
        }
        assertNull(help.get("noSuchSetting"));
    }
}
