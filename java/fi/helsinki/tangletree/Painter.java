package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.Font;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.LineMetrics;
import java.awt.geom.AffineTransform;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Drawing target in points (1/72 inch), y downwards. Implemented for screen/PNG, SVG and PDF. */
interface Painter {
    int CAP_BUTT = 0, CAP_ROUND = 1, CAP_SQUARE = 2;

    void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash);

    /** Stroke and/or fill an arbitrary shape (null colour = skip). */
    void shape(Shape s, Color stroke, double w, int cap, Color fill);

    void circle(double cx, double cy, double r, Color fill, Color stroke, double w);

    void rect(double x, double y, double w, double h, Color fill);

    /** Rectangle filled with colour c whose opacity runs from alphaLeft (x) to alphaRight (x + w). */
    void gradientRect(double x, double y, double w, double h, Color c, double alphaLeft, double alphaRight);

    /** Starts a named layer (an SVG group); outputs without layers ignore it. */
    default void begin(String id) { }

    /** Ends the layer begun last. */
    default void end() { }

    /** Text with its baseline at y; ha: -1 left, 0 centre, 1 right of x. */
    void text(String s, double x, double y, Font f, Color c, int ha);

    /** Shared text metrics so that every output lays out identically. */
    final class Fonts {
        static final FontRenderContext FRC = new FontRenderContext(new AffineTransform(), true, true);

        static Font font(String family, int style, double size) {
            return new Font(family, style, 1).deriveFont((float) size);
        }

        static double width(String s, Font f) {
            if (s == null || s.isEmpty()) return 0;
            return f.getStringBounds(s, FRC).getWidth();
        }

        static double ascent(Font f) {
            return f.getLineMetrics("Hg", FRC).getAscent();
        }

        static double descent(Font f) {
            return f.getLineMetrics("Hg", FRC).getDescent();
        }

        /** Baseline for text vertically centred on y (matplotlib va="center"). */
        static double centreBaseline(Font f, double y) {
            LineMetrics lm = f.getLineMetrics("Hg", FRC);
            return y + (lm.getAscent() - lm.getDescent()) / 2;
        }

        static Shape outline(String s, Font f, double x, double y) {
            return f.createGlyphVector(FRC, s).getOutline((float) x, (float) y);
        }
    }

    /** Records drawing operations and their bounds so the figure can be cropped and replayed. */
    final class DisplayList implements Painter {
        final List<Consumer<Painter>> ops = new ArrayList<>();
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;

        private void grow(double x0, double y0, double x1, double y1) {
            minX = Math.min(minX, Math.min(x0, x1));
            minY = Math.min(minY, Math.min(y0, y1));
            maxX = Math.max(maxX, Math.max(x0, x1));
            maxY = Math.max(maxY, Math.max(y0, y1));
        }

        Rectangle2D bounds() {
            if (minX > maxX) return new Rectangle2D.Double(0, 0, 10, 10);
            return new Rectangle2D.Double(minX, minY, maxX - minX, maxY - minY);
        }

        void replay(Painter p) {
            for (Consumer<Painter> op : ops) op.accept(p);
        }

        @Override
        public void begin(String id) {
            ops.add(p -> p.begin(id));
        }

        @Override
        public void end() {
            ops.add(Painter::end);
        }

        @Override
        public void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash) {
            grow(x1 - w / 2, y1 - w / 2, x2 + w / 2, y2 + w / 2);
            ops.add(p -> p.line(x1, y1, x2, y2, c, w, cap, dash));
        }

        @Override
        public void shape(Shape s, Color stroke, double w, int cap, Color fill) {
            Rectangle2D b = s.getBounds2D();
            double h = stroke == null ? 0 : w / 2;
            grow(b.getMinX() - h, b.getMinY() - h, b.getMaxX() + h, b.getMaxY() + h);
            ops.add(p -> p.shape(s, stroke, w, cap, fill));
        }

        @Override
        public void circle(double cx, double cy, double r, Color fill, Color stroke, double w) {
            double e = r + (stroke == null ? 0 : w / 2);
            grow(cx - e, cy - e, cx + e, cy + e);
            ops.add(p -> p.circle(cx, cy, r, fill, stroke, w));
        }

        @Override
        public void rect(double x, double y, double w, double h, Color fill) {
            grow(x, y, x + w, y + h);
            ops.add(p -> p.rect(x, y, w, h, fill));
        }

        @Override
        public void gradientRect(double x, double y, double w, double h, Color c, double a0, double a1) {
            grow(x, y, x + w, y + h);
            ops.add(p -> p.gradientRect(x, y, w, h, c, a0, a1));
        }

        @Override
        public void text(String s, double x, double y, Font f, Color c, int ha) {
            if (s == null || s.isEmpty()) return;
            double w = Fonts.width(s, f);
            double x0 = x - w * (ha + 1) / 2.0;
            grow(x0, y - Fonts.ascent(f), x0 + w, y + Fonts.descent(f));
            ops.add(p -> p.text(s, x, y, f, c, ha));
        }
    }
}
