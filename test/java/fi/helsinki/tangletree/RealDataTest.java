package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Two published datasets as regression tests (examples/real): the Solanum nuclear and plastome trees of
 * Gagnon et al. (2022, Dryad doi:10.5061/dryad.2v6wwpzpt) and the Heuchera nuclear, plastid and
 * mitochondrial trees of Folk et al. (2017, Dryad doi:10.5061/dryad.cd546). Both are CC0.
 */
class RealDataTest {

    private static Session project(String name) throws Exception {
        Path p = Path.of(RealDataTest.class.getResource("/realdata/" + name).toURI());
        Session ses = new Session(Settings.load(p));
        ses.loadAll();
        assertTrue(ses.loadErrors.isEmpty(), ses.loadErrors.toString());
        ses.rebuild(false);
        assertTrue(ses.fatalProblems().isEmpty(), ses.fatalProblems().toString());
        return ses;
    }

    private static String row(String table, String start, String branches) {
        for (String l : table.split("\\R")) if (l.startsWith(start) && l.contains("\t" + branches + "\t")) return l;
        throw new AssertionError("no row " + start + " / " + branches + " in\n" + table);
    }

    @Test
    void solanumSharedTaxa() throws Exception {
        Session ses = project("gagnon2022/gagnon_shared.tangle");
        assertEquals(25, ses.work[0].leaves().size(), "the misspelt S. linneanum is joined through the mapping table");
        assertEquals(26, ses.work[1].leaves().size(), "two accessions of S. etuberosum");
        assertEquals(26, ses.crossings[0]);
        String r = row(Compare.table(ses), "Nuclear", "all branches");
        assertTrue(r.contains("\t24\t") && r.contains("\t0.429\t") && r.contains("\t0.282\t") && r.contains("\t0.200\t"), r);
    }

    @Test
    void solanumAllTips() throws Exception {
        Session ses = project("gagnon2022/gagnon_alltips.tangle");
        assertEquals(40, ses.work[0].leaves().size());
        assertEquals(151, ses.work[1].leaves().size());
        assertEquals(25, ses.crossings[0]);
    }

    @Test
    void heucheraThreeGenomes() throws Exception {
        Session ses = project("folk2017/folk_threeway.tangle");
        assertEquals(70, ses.work[0].leaves().size());
        assertEquals(71, ses.work[1].leaves().size());
        assertEquals(67, ses.work[2].leaves().size());
        assertEquals(222, ses.crossings[0]);
        assertEquals(75, ses.crossings[1]);
        String t = Compare.table(ses);
        String np = row(t, "Nuclear (targeted loci, ML)\tPlastid", "all branches");
        String pm = row(t, "Plastid (one IR, ML)\tMitochondrion", "all branches");
        assertTrue(np.contains("\t0.866\t") && np.contains("\t0.476\t"), np);
        assertTrue(pm.contains("\t0.719\t") && pm.contains("\t0.275\t"), pm);
    }

    private static Cophylo.Result cophylo(String name) throws Exception {
        Session ses = project(name);
        ses.s.cophyloPermutations = 99;
        ses.s.dtlPermutations = 19;
        return Cophylo.run(ses, 0, null);
    }

    private static void rel(double expected, double actual, String what) {
        assertTrue(Math.abs(expected - actual) <= 1e-6 * Math.abs(expected), what + ": expected " + expected + " but was " + actual);
    }

    /** Weiblen and Bush (2002) figs and pollinating fig wasps; reference values from ape 5.8.1 and paco 0.5.0 (examples/real/cophylo_check_in_R.R). */
    @Test
    void figsAndFigWaspsMatchR() throws Exception {
        Cophylo.Result r = cophylo("weiblen2002/ficus_ceratosolen.tangle");
        assertEquals(16, r.data.links.length);
        rel(32585.0156, r.parafit.global, "ParaFitGlobal");
        rel(59.6539, r.paco.m2, "PACo m2");
        assertEquals(18, r.recon.cost, 1e-9);
    }

    /** Hafner and Nadler (1988) pocket gophers and chewing lice; reference values as above. */
    @Test
    void gophersAndLiceMatchR() throws Exception {
        Cophylo.Result r = cophylo("hafner1988/gopher_louse.tangle");
        assertEquals(10, r.data.links.length);
        rel(6959.2, r.parafit.global, "ParaFitGlobal");
        rel(39.2564, r.paco.m2, "PACo m2");
        assertEquals(10, r.recon.cost, 1e-9);
    }
}
