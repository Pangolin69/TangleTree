package fi.helsinki.tangletree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import org.junit.jupiter.api.Test;

/** Formatting set by clicking: storage, precedence and its effect on the drawn trees. */
class StyleTest {

    @Test
    void roundTripsThroughText() {
        Style s = new Style();
        s.colour = new Color(0x123456);
        s.font = "DejaVu Serif";
        s.size = 9.5;
        s.bold = true;
        s.italic = false;
        s.width = 2;
        s.dashed = true;
        s.hidden = true;
        s.clade = true;
        s.text = "a;b=c *it*";
        Style t = Style.parse(s.toString());
        assertEquals(s.toString(), t.toString());
        assertEquals("a;b=c *it*", t.text);
    }

    @Test
    void specificWinsOverGeneral() {
        Settings st = new Settings();
        Style all = new Style();
        all.colour = Color.RED;
        all.size = 7;
        st.styles.put(Style.key(Style.Part.TIP, -1, null), all);
        Style one = new Style();
        one.colour = Color.BLUE;
        st.styles.put(Style.key(Style.Part.TIP, 1, "x"), one);
        Style r = st.style(Style.Part.TIP, 1, "x");
        assertEquals(Color.BLUE, r.colour);
        assertEquals(7, r.size, 1e-9);
        assertEquals(Color.RED, st.style(Style.Part.TIP, 0, "y").colour);
        assertNull(st.style(Style.Part.BRANCH, 0, "y"));
    }

    @Test
    void stylesAndDeletedNodesSurviveSavingAndRebuild() {
        Settings s = Demo.settings(false);
        Session ses = new Session(s);
        ses.loadAll();
        ses.rebuild(true);
        Node two = null;
        for (Node n : ses.work[0].internalNodes()) if (n.leafCount() == 2 && n.parent != null) two = n;
        int before = ses.work[0].internalNodes().size();
        s.trees[0].collapseClades = Style.clade(two);
        Style h = new Style();
        h.hidden = true;
        s.styles.put(Style.key(Style.Part.LINK, 0, null), h);
        Settings c = s.copy();
        assertEquals(1, c.styles.size());
        Session s2 = new Session(c);
        s2.loadAll();
        s2.rebuild(true);
        assertEquals(before - 1, s2.work[0].internalNodes().size());
        Renderer r = new Renderer(s2, null);
        r.render();
        assertFalse(r.picks.isEmpty());
        assertTrue(r.picks.stream().anyMatch(p -> p.part() == Style.Part.LINK), "hidden connectors can still be clicked");
    }
}
