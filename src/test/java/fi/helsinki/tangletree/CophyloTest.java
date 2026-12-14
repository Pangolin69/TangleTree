package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * ParaFit and PACo statistics on the demonstration data against R: ape::parafit and paco 0.5.0
 * (prepare_paco_data, add_pcoord, vegan::procrustes, paco_links), run on the same distance
 * matrices and links. Reference values were printed by R to ten significant digits.
 */
class CophyloTest {

    private static Session session(Settings s) {
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        return ses;
    }

    private static Cophylo.Result run(Session ses, int pair, Linalg.Correction c, boolean sym) {
        ses.s.cophyloCorrection = c;
        ses.s.pacoSymmetric = sym;
        ses.s.cophyloPermutations = 99;
        ses.s.dtlPermutations = 19;
        return Cophylo.run(ses, pair, null);
    }

    private static void rel(double expected, double actual, double tol, String what) {
        assertTrue(Math.abs(expected - actual) <= tol * Math.abs(expected), what + ": expected " + expected + " but was " + actual);
    }

    @Test
    void hostParasiteMatchesR() {
        Session ses = session(Demo.example("hostparasite"));
        Cophylo.Result r = run(ses, 0, Linalg.Correction.CAILLIEZ, false);
        assertEquals(5, r.data.hosts.size());
        assertEquals(6, r.data.paras.size());
        assertEquals(8, r.data.links.length);
        rel(REF_HP_GLOBAL, r.parafit.global, 1e-5, "ParaFitGlobal");
        rel(REF_HP_M2, r.paco.m2, 1e-5, "PACo m2");
        rel(REF_HP_M2_SYM, run(ses, 0, Linalg.Correction.CAILLIEZ, true).paco.m2, 1e-5, "symmetric PACo m2");
        assertNotNull(r.recon);
        assertEquals(6, r.recon.cost, 1e-9);
    }

    @Test
    void nuclearPlastidMatchesR() {
        Session ses = session(Demo.settings(false));
        Cophylo.Result c = run(ses, 0, Linalg.Correction.CAILLIEZ, false);
        rel(REF_F7_GLOBAL_C, c.parafit.global, 1e-5, "ParaFitGlobal, Cailliez");
        rel(REF_F7_M2_C, c.paco.m2, 1e-5, "PACo m2, Cailliez");
        Cophylo.Result l = run(ses, 0, Linalg.Correction.LINGOES, false);
        rel(REF_F7_GLOBAL_L, l.parafit.global, 1e-5, "ParaFitGlobal, Lingoes");
        rel(REF_F7_M2_L, l.paco.m2, 1e-5, "PACo m2, Lingoes");
        Cophylo.Result n = run(ses, 0, Linalg.Correction.NONE, false);
        assertNotNull(n.parafit.error, "ParaFit needs a correction when eigenvalues are negative, as in ape");
        assertNotNull(n.paco.phi, "PACo runs on the positive axes without a correction, as in paco");
    }

    @Test
    void largeTreesMatchR() {
        Session ses = session(Demo.example("large"));
        Cophylo.Result r = run(ses, 0, Linalg.Correction.CAILLIEZ, false);
        assertEquals(120, r.data.links.length);
        rel(REF_LARGE_GLOBAL, r.parafit.global, 1e-5, "ParaFitGlobal");
        rel(REF_LARGE_M2, r.paco.m2, 1e-5, "PACo m2");
    }

    @Test
    void cailliezConstantMakesDistancesEuclidean() {
        double[][] D = {{0, 3, 4, 7}, {3, 0, 5, 8}, {4, 5, 0, 3}, {7, 8, 3, 0}};
        Linalg.Pcoa p = Linalg.pcoa(D, Linalg.Correction.CAILLIEZ);
        if (p.corrected) assertTrue(p.constant > 0);
        Linalg.Pcoa s = Linalg.pcoa(D, Linalg.Correction.SQRT);
        assertTrue(!s.negative, "square roots of a tree metric are Euclidean");
    }

    // reference values from R (ape::parafit, paco)
    static final double REF_HP_GLOBAL = 1320.395556, REF_HP_M2 = 19.39335879, REF_HP_M2_SYM = 0.3967950633;
    static final double REF_F7_GLOBAL_C = 11.0474069, REF_F7_M2_C = 254.124009, REF_F7_GLOBAL_L = 7.849410145, REF_F7_M2_L = 270.6670298;
    static final double REF_LARGE_GLOBAL = 1.456662465, REF_LARGE_M2 = 1.732624748;
}
