package fi.helsinki.tangletree;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** The TangleTree mark: two facing cladograms joined by crossing curves, drawn in code at any size. */
final class Logo {
    private Logo() {}

    static BufferedImage image(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        paint(g, size);
        g.dispose();
        return img;
    }

    static void paint(Graphics2D g, double size) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double u = size / 100.0;
        g.setPaint(new GradientPaint(0, 0, new Color(0x1E3D4F), (float) size, (float) size, new Color(0x0F2230)));
        g.fill(new RoundRectangle2D.Double(2 * u, 2 * u, 96 * u, 96 * u, 22 * u, 22 * u));

        double[] ly = {24, 41, 59, 76};      // left tips (top to bottom)
        double[] ry = {24, 41, 59, 76};
        int[] perm = {2, 0, 3, 1};            // right row of each left tip
        Color[] col = {new Color(0x2EC4B6), new Color(0xE05FAE), new Color(0xF2A33A), new Color(0xC9D3DA)};
        float bw = (float) Math.max(1.0, 3.2 * u);
        double lt = 33, rt = 67;              // tip columns
        // connectors
        for (int i = 0; i < 4; i++) {
            double y1 = ly[i] * u, y2 = ry[perm[i]] * u;
            g.setColor(col[i]);
            g.setStroke(new BasicStroke((float) Math.max(1.0, 3.6 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new CubicCurve2D.Double((lt + 4) * u, y1, 50 * u, y1, 50 * u, y2, (rt - 4) * u, y2));
        }
        g.setColor(new Color(0xF4F7F9));
        g.setStroke(new BasicStroke(bw, BasicStroke.CAP_SQUARE, BasicStroke.JOIN_MITER));
        // left tree ((1,2),(3,4)) rooted at x=10
        tree(g, u, new double[]{lt, 24, 18, 10}, ly, 1);
        // right tree mirrored ((1,(2,3)),4)
        double[] x = {rt, 76, 84, 90};
        line(g, u, x[1], ry[1], x[1], ry[2]);
        line(g, u, x[0], ry[1], x[1], ry[1]);
        line(g, u, x[0], ry[2], x[1], ry[2]);
        double m12 = (ry[1] + ry[2]) / 2;
        line(g, u, x[2], ry[0], x[2], m12);
        line(g, u, x[0], ry[0], x[2], ry[0]);
        line(g, u, x[1], m12, x[2], m12);
        double m0 = (ry[0] + m12) / 2;
        line(g, u, x[3], m0, x[3], ry[3]);
        line(g, u, x[2], m0, x[3], m0);
        line(g, u, x[0], ry[3], x[3], ry[3]);
        // tip dots
        for (int i = 0; i < 4; i++) {
            double r = 3.4 * u;
            g.setColor(col[i]);
            g.fill(new Ellipse2D.Double(lt * u - r, ly[i] * u - r, 2 * r, 2 * r));
            int j = 0;
            for (int k = 0; k < 4; k++) if (perm[k] == i) j = k;
            g.setColor(col[j]);
            g.fill(new Ellipse2D.Double(rt * u - r, ry[i] * u - r, 2 * r, 2 * r));
        }
    }

    private static void tree(Graphics2D g, double u, double[] x, double[] y, int dummy) {
        double m01 = (y[0] + y[1]) / 2, m23 = (y[2] + y[3]) / 2;
        line(g, u, x[1], y[0], x[1], y[1]);
        line(g, u, x[1], y[0], x[0], y[0]);
        line(g, u, x[1], y[1], x[0], y[1]);
        line(g, u, x[1], y[2], x[1], y[3]);
        line(g, u, x[1], y[2], x[0], y[2]);
        line(g, u, x[1], y[3], x[0], y[3]);
        line(g, u, x[3], m01, x[3], m23);
        line(g, u, x[3], m01, x[1], m01);
        line(g, u, x[3], m23, x[1], m23);
    }

    private static void line(Graphics2D g, double u, double x1, double y1, double x2, double y2) {
        g.draw(new Line2D.Double(x1 * u, y1 * u, x2 * u, y2 * u));
    }
}
