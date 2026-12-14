package fi.helsinki.tangletree;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import javax.swing.Icon;

/** Small vector icons for the toolbar, drawn with Java2D so they stay sharp on any screen. */
final class Icons {
    private Icons() {
    }

    enum Kind {
        UNTANGLE, ZOOM_IN, ZOOM_OUT, FIT, ROTATE, FLIP, ROOT, COLLAPSE, DELETE, SHADE, PHYLOGRAM, CLADOGRAM,
        WIDER, NARROWER, TALLER, SHORTER, EXPORT, LADDERIZE, UNDO, REDO
    }

    static final Color INK = new Color(0x2B3A46);
    private static final Color ACCENT = new Color(0x2166AC);
    private static final Color RED = new Color(0xB2182B);

    static Icon of(Kind k) {
        return new Icon() {
            @Override public int getIconWidth() { return 20; }
            @Override public int getIconHeight() { return 20; }

            @Override
            public void paintIcon(Component c, Graphics g0, int x, int y) {
                Graphics2D g = (Graphics2D) g0.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.translate(x, y);
                Color ink = c != null && !c.isEnabled() ? new Color(0xAAAAAA) : INK;
                Color acc = c != null && !c.isEnabled() ? new Color(0xBBBBBB) : ACCENT;
                g.setColor(ink);
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                draw(g, k, ink, acc, c != null && !c.isEnabled() ? new Color(0xBBBBBB) : RED);
                g.dispose();
            }
        };
    }

    private static void tree(Graphics2D g, double x0, double y0, double w, double h) {
        // a small rooted tree of three tips, root at the left
        double xm = x0 + w * 0.45, x1 = x0 + w;
        double ya = y0, yb = y0 + h / 2, yc = y0 + h;
        g.draw(new Line2D.Double(x0, (ya + (yb + yc) / 2) / 2, xm - w * 0.2, (ya + (yb + yc) / 2) / 2));
        g.draw(new Line2D.Double(xm - w * 0.2, ya, xm - w * 0.2, (yb + yc) / 2));
        g.draw(new Line2D.Double(xm - w * 0.2, ya, x1, ya));
        g.draw(new Line2D.Double(xm - w * 0.2, (yb + yc) / 2, xm, (yb + yc) / 2));
        g.draw(new Line2D.Double(xm, yb, xm, yc));
        g.draw(new Line2D.Double(xm, yb, x1, yb));
        g.draw(new Line2D.Double(xm, yc, x1, yc));
    }

    private static void arrowHead(Graphics2D g, double x, double y, double dx, double dy) {
        double len = Math.hypot(dx, dy), ux = dx / len, uy = dy / len, s = 3.6;
        Path2D p = new Path2D.Double();
        p.moveTo(x, y);
        p.lineTo(x - s * ux - s * 0.8 * uy, y - s * uy + s * 0.8 * ux);
        p.lineTo(x - s * ux + s * 0.8 * uy, y - s * uy - s * 0.8 * ux);
        p.closePath();
        g.fill(p);
    }

    private static void doubleArrow(Graphics2D g, double x0, double y0, double x1, double y1, boolean inwards) {
        g.draw(new Line2D.Double(x0, y0, x1, y1));
        double dx = x1 - x0, dy = y1 - y0;
        if (inwards) {
            arrowHead(g, (x0 + x1) / 2 - dx * 0.08, (y0 + y1) / 2 - dy * 0.08, -dx, -dy);
            arrowHead(g, (x0 + x1) / 2 + dx * 0.08, (y0 + y1) / 2 + dy * 0.08, dx, dy);
        } else {
            arrowHead(g, x1, y1, dx, dy);
            arrowHead(g, x0, y0, -dx, -dy);
        }
    }

    private static void draw(Graphics2D g, Kind k, Color ink, Color acc, Color red) {
        switch (k) {
            case UNTANGLE -> {
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(2, 4, 8, 16));
                g.draw(new Line2D.Double(2, 16, 8, 4));
                g.draw(new Line2D.Double(9.5, 10, 11.5, 10));
                arrowHead(g, 12.8, 10, 1, 0);
                g.setColor(acc);
                g.draw(new Line2D.Double(14, 4, 18, 4));
                g.draw(new Line2D.Double(14, 10, 18, 10));
                g.draw(new Line2D.Double(14, 16, 18, 16));
            }
            case ZOOM_IN, ZOOM_OUT -> {
                g.draw(new Ellipse2D.Double(3, 3, 10, 10));
                g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(12, 12, 17, 17));
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(5.5, 8, 10.5, 8));
                if (k == Kind.ZOOM_IN) g.draw(new Line2D.Double(8, 5.5, 8, 10.5));
            }
            case FIT -> {
                g.draw(new Line2D.Double(3, 7, 3, 3));
                g.draw(new Line2D.Double(3, 3, 7, 3));
                g.draw(new Line2D.Double(13, 3, 17, 3));
                g.draw(new Line2D.Double(17, 3, 17, 7));
                g.draw(new Line2D.Double(17, 13, 17, 17));
                g.draw(new Line2D.Double(17, 17, 13, 17));
                g.draw(new Line2D.Double(7, 17, 3, 17));
                g.draw(new Line2D.Double(3, 17, 3, 13));
                g.setColor(acc);
                g.fill(new Rectangle2D.Double(7, 7, 6, 6));
            }
            case ROTATE -> {
                g.draw(new Arc2D.Double(3, 3, 14, 14, 110, 260, Arc2D.OPEN));
                double a = Math.toRadians(110);
                double ex = 10 + 7 * Math.cos(a), ey = 10 - 7 * Math.sin(a);
                arrowHead(g, ex + 0.6, ey + 0.1, 3, -1.2);
                g.setColor(acc);
                g.draw(new Line2D.Double(7, 8, 13, 8));
                g.draw(new Line2D.Double(7, 12, 13, 12));
            }
            case FLIP -> {
                g.setColor(acc);
                g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{2f, 2f}, 0f));
                g.draw(new Line2D.Double(2, 10, 18, 10));
                g.setColor(ink);
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D up = new Path2D.Double();
                up.moveTo(5, 8);
                up.lineTo(10, 2.5);
                up.lineTo(15, 8);
                up.closePath();
                g.draw(up);
                Path2D dn = new Path2D.Double();
                dn.moveTo(5, 12);
                dn.lineTo(10, 17.5);
                dn.lineTo(15, 12);
                dn.closePath();
                g.fill(dn);
            }
            case ROOT -> {
                tree(g, 6, 3.5, 12, 13);
                g.setColor(red);
                g.fill(new Ellipse2D.Double(1, 7.5, 5.5, 5.5));
            }
            case COLLAPSE -> {
                g.draw(new Line2D.Double(2, 10, 7, 10));
                Path2D t = new Path2D.Double();
                t.moveTo(7, 10);
                t.lineTo(18, 3.5);
                t.lineTo(18, 16.5);
                t.closePath();
                g.setColor(new Color(acc.getRed(), acc.getGreen(), acc.getBlue(), 90));
                g.fill(t);
                g.setColor(ink);
                g.draw(t);
            }
            case DELETE -> {
                g.setColor(red);
                g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(new Line2D.Double(5, 5, 15, 15));
                g.draw(new Line2D.Double(15, 5, 5, 15));
            }
            case SHADE -> {
                for (int i = 0; i < 14; i++) {
                    g.setColor(new Color(0xC2, 0x41, 0x8F, (int) (200 - i * 13)));
                    g.fill(new Rectangle2D.Double(4 + i, 4, 1.05, 12));
                }
                g.setColor(ink);
                tree(g, 1.5, 5, 9, 10);
            }
            case PHYLOGRAM -> {
                g.draw(new Line2D.Double(2, 10, 5, 10));
                g.draw(new Line2D.Double(5, 5, 5, 15));
                g.draw(new Line2D.Double(5, 5, 17, 5));
                g.draw(new Line2D.Double(5, 15, 9, 15));
                g.draw(new Line2D.Double(9, 12, 9, 18));
                g.draw(new Line2D.Double(9, 12, 14, 12));
                g.draw(new Line2D.Double(9, 18, 18, 18));
            }
            case CLADOGRAM -> {
                g.draw(new Line2D.Double(2, 10, 5, 10));
                g.draw(new Line2D.Double(5, 5, 5, 15));
                g.draw(new Line2D.Double(5, 5, 18, 5));
                g.draw(new Line2D.Double(5, 15, 11, 15));
                g.draw(new Line2D.Double(11, 12, 11, 18));
                g.draw(new Line2D.Double(11, 12, 18, 12));
                g.draw(new Line2D.Double(11, 18, 18, 18));
            }
            case WIDER -> {
                g.draw(new Line2D.Double(1.5, 4, 1.5, 16));
                g.draw(new Line2D.Double(18.5, 4, 18.5, 16));
                doubleArrow(g, 4.5, 10, 15.5, 10, false);
            }
            case NARROWER -> {
                g.draw(new Line2D.Double(9, 4, 9, 16));
                g.draw(new Line2D.Double(11, 4, 11, 16));
                g.draw(new Line2D.Double(1.5, 10, 7, 10));
                arrowHead(g, 7.5, 10, 1, 0);
                g.draw(new Line2D.Double(13, 10, 18.5, 10));
                arrowHead(g, 12.5, 10, -1, 0);
            }
            case TALLER -> {
                g.draw(new Line2D.Double(4, 1.5, 16, 1.5));
                g.draw(new Line2D.Double(4, 18.5, 16, 18.5));
                doubleArrow(g, 10, 4.5, 10, 15.5, false);
            }
            case SHORTER -> {
                g.draw(new Line2D.Double(4, 9, 16, 9));
                g.draw(new Line2D.Double(4, 11, 16, 11));
                g.draw(new Line2D.Double(10, 1.5, 10, 7));
                arrowHead(g, 10, 7.5, 0, 1);
                g.draw(new Line2D.Double(10, 13, 10, 18.5));
                arrowHead(g, 10, 12.5, 0, -1);
            }
            case EXPORT -> {
                g.draw(new Line2D.Double(3, 12, 3, 17));
                g.draw(new Line2D.Double(3, 17, 17, 17));
                g.draw(new Line2D.Double(17, 17, 17, 12));
                g.setColor(acc);
                g.draw(new Line2D.Double(10, 13, 10, 3));
                arrowHead(g, 10, 2.5, 0, -1);
            }
            case UNDO, REDO -> {
                java.awt.geom.AffineTransform at = g.getTransform();
                if (k == Kind.REDO) {
                    g.translate(20, 0);
                    g.scale(-1, 1);
                }
                Path2D p = new Path2D.Double();
                p.moveTo(5, 8);
                p.lineTo(12, 8);
                p.curveTo(18, 8, 18, 16, 12, 16);
                p.lineTo(7, 16);
                g.draw(p);
                arrowHead(g, 2.5, 8, -1, 0);
                g.setTransform(at);
            }
            case LADDERIZE -> {
                g.draw(new Line2D.Double(3, 4, 17, 4));
                g.draw(new Line2D.Double(6, 8, 17, 8));
                g.draw(new Line2D.Double(9, 12, 17, 12));
                g.draw(new Line2D.Double(12, 16, 17, 16));
                g.draw(new Line2D.Double(3, 4, 3, 6));
                g.draw(new Line2D.Double(3, 6, 6, 6));
                g.draw(new Line2D.Double(6, 6, 6, 10));
                g.draw(new Line2D.Double(6, 10, 9, 10));
                g.draw(new Line2D.Double(9, 10, 9, 14));
                g.draw(new Line2D.Double(9, 14, 12, 14));
                g.draw(new Line2D.Double(12, 14, 12, 16));
            }
        }
    }
}
