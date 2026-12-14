package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class IlsTest {
    @Test
    void readsTreesPyTableAndFormatsLabels() throws Exception {
        Ils.Table t = Ils.parse(Demo.resource("fig7_ils_table.csv"));
        assertEquals(4, t.rows.size(), "only branches absent from the nuclear tree are tested");
        assertEquals(1, t.skipped);
        assertEquals(3, t.valueColumns.size());
        Settings s = new Settings();
        Settings.Annotation rare = s.ilsAnnotation(1, t.rows.get(0).taxa(), t.rows.get(0).percent(), t.rows.get(0).flagged());
        assertEquals("≤0.13%", rare.text);
        assertEquals(s.ilsRareColour, rare.colour);
        Settings.Annotation ils = s.ilsAnnotation(1, t.rows.get(1).taxa(), t.rows.get(1).percent(), t.rows.get(1).flagged());
        assertEquals("≥8.8%", ils.text);
        assertEquals("compatible with ILS", ils.legend);
    }

    @Test
    void classifiesByThresholdWithoutFlagsAndReadsProportions() {
        Ils.Table t = Ils.parse("taxa\tfreq_x1\tfreq_x2\nA;B\t0.004\t0.002\nC;D\t0.20\t0.31\n");
        assertEquals(2, t.rows.size());
        Settings s = new Settings();
        assertEquals("≤0.40%", s.ilsAnnotation(0, "A;B", t.rows.get(0).percent(), t.rows.get(0).flagged()).text);
        assertEquals("≥20.0%", s.ilsAnnotation(0, "C;D", t.rows.get(1).percent(), t.rows.get(1).flagged()).text);
    }

    @Test
    void demoBranchesAreFoundAndLabelled() {
        Session ses = new Session(Demo.settings(false));
        ses.loadAll();
        ses.rebuild(true);
        assertEquals(4, ses.ilsFound[1]);
        assertEquals(4, ses.ilsAnnotations.size());
    }
}
