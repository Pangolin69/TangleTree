package fi.helsinki.tangletree;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.Deflater;

/** Painter implementations: Java2D (screen, PNG, TIFF), SVG and PDF. */
final class Outputs {
    private Outputs() {}

    static String num(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) return String.valueOf((long) Math.rint(v));
        String s = String.format(Locale.ROOT, "%.3f", v);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    // ------------------------------------------------------------------ Java2D
    static final class G2 implements Painter {
        final Graphics2D g;

        G2(Graphics2D g) {
            this.g = g;
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        }

        private void stroke(double w, int cap, float[] dash) {
            int c = cap == CAP_ROUND ? BasicStroke.CAP_ROUND : cap == CAP_SQUARE ? BasicStroke.CAP_SQUARE : BasicStroke.CAP_BUTT;
            g.setStroke(new BasicStroke((float) w, c, BasicStroke.JOIN_ROUND, 10f, dash, 0f));
        }

        @Override
        public void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash) {
            g.setColor(c);
            stroke(w, cap, dash);
            g.draw(new Line2D.Double(x1, y1, x2, y2));
        }

        @Override
        public void shape(Shape s, Color stroke, double w, int cap, Color fill) {
            if (fill != null) {
                g.setColor(fill);
                g.fill(s);
            }
            if (stroke != null) {
                g.setColor(stroke);
                stroke(w, cap, null);
                g.draw(s);
            }
        }

        @Override
        public void circle(double cx, double cy, double r, Color fill, Color stroke, double w) {
            shape(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), stroke, w, CAP_BUTT, fill);
        }

        @Override
        public void rect(double x, double y, double w, double h, Color fill) {
            g.setColor(fill);
            g.fill(new Rectangle2D.Double(x, y, w, h));
        }

        @Override
        public void gradientRect(double x, double y, double w, double h, Color c, double a0, double a1) {
            Color c0 = new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * a0));
            Color c1 = new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(255 * a1));
            java.awt.Paint old = g.getPaint();
            g.setPaint(new GradientPaint((float) x, 0f, c0, (float) (x + w), 0f, c1));
            g.fill(new Rectangle2D.Double(x, y, w, h));
            g.setPaint(old);
        }

        @Override
        public void text(String s, double x, double y, Font f, Color c, int ha) {
            double w = Fonts.width(s, f);
            g.setColor(c);
            g.setFont(f);
            g.drawString(s, (float) (x - w * (ha + 1) / 2.0), (float) y);
        }
    }

    // ------------------------------------------------------------------ SVG
    static final class Svg implements Painter {
        final StringBuilder body = new StringBuilder();
        final StringBuilder defs = new StringBuilder();
        final boolean textAsPaths;
        int gradients;

        Svg(boolean textAsPaths) {
            this.textAsPaths = textAsPaths;
        }

        private int open;

        @Override
        public void begin(String id) {
            String safe = id.replaceAll("[^A-Za-z0-9_-]", "_");
            body.append("<g id=\"").append(safe).append("\" inkscape:groupmode=\"layer\" inkscape:label=\"")
                    .append(id.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;")).append("\">\n");
            open++;
        }

        @Override
        public void end() {
            if (open == 0) return;
            body.append("</g>\n");
            open--;
        }

        static String col(Color c) {
            return String.format(Locale.ROOT, "#%06x", c.getRGB() & 0xFFFFFF);
        }

        private static String opacity(String attr, Color c) {
            return c.getAlpha() == 255 ? "" : " " + attr + "=\"" + num(c.getAlpha() / 255.0) + "\"";
        }

        private static String strokeAttrs(Color c, double w, int cap, float[] dash) {
            StringBuilder sb = new StringBuilder();
            sb.append(" stroke=\"").append(col(c)).append('"').append(opacity("stroke-opacity", c));
            sb.append(" stroke-width=\"").append(num(w)).append('"');
            sb.append(" stroke-linecap=\"").append(cap == CAP_ROUND ? "round" : cap == CAP_SQUARE ? "square" : "butt").append('"');
            if (dash != null) {
                sb.append(" stroke-dasharray=\"");
                for (int i = 0; i < dash.length; i++) sb.append(i > 0 ? " " : "").append(num(dash[i]));
                sb.append('"');
            }
            return sb.toString();
        }

        static String pathData(Shape s) {
            StringBuilder d = new StringBuilder();
            double[] c = new double[6];
            for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
                switch (it.currentSegment(c)) {
                    case PathIterator.SEG_MOVETO -> d.append('M').append(num(c[0])).append(' ').append(num(c[1]));
                    case PathIterator.SEG_LINETO -> d.append('L').append(num(c[0])).append(' ').append(num(c[1]));
                    case PathIterator.SEG_QUADTO -> d.append('Q').append(num(c[0])).append(' ').append(num(c[1])).append(' ')
                            .append(num(c[2])).append(' ').append(num(c[3]));
                    case PathIterator.SEG_CUBICTO -> d.append('C').append(num(c[0])).append(' ').append(num(c[1])).append(' ')
                            .append(num(c[2])).append(' ').append(num(c[3])).append(' ').append(num(c[4])).append(' ').append(num(c[5]));
                    case PathIterator.SEG_CLOSE -> d.append('Z');
                    default -> { }
                }
            }
            return d.toString();
        }

        @Override
        public void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash) {
            body.append("<line x1=\"").append(num(x1)).append("\" y1=\"").append(num(y1)).append("\" x2=\"").append(num(x2))
                    .append("\" y2=\"").append(num(y2)).append('"').append(strokeAttrs(c, w, cap, dash)).append("/>\n");
        }

        @Override
        public void shape(Shape s, Color stroke, double w, int cap, Color fill) {
            body.append("<path d=\"").append(pathData(s)).append('"');
            if (fill != null) body.append(" fill=\"").append(col(fill)).append('"').append(opacity("fill-opacity", fill));
            else body.append(" fill=\"none\"");
            if (stroke != null) body.append(strokeAttrs(stroke, w, cap, null));
            body.append("/>\n");
        }

        @Override
        public void circle(double cx, double cy, double r, Color fill, Color stroke, double w) {
            body.append("<circle cx=\"").append(num(cx)).append("\" cy=\"").append(num(cy)).append("\" r=\"").append(num(r)).append('"');
            body.append(fill != null ? " fill=\"" + col(fill) + "\"" + opacity("fill-opacity", fill) : " fill=\"none\"");
            if (stroke != null) body.append(strokeAttrs(stroke, w, CAP_BUTT, null));
            body.append("/>\n");
        }

        @Override
        public void rect(double x, double y, double w, double h, Color fill) {
            body.append("<rect x=\"").append(num(x)).append("\" y=\"").append(num(y)).append("\" width=\"").append(num(w))
                    .append("\" height=\"").append(num(h)).append("\" fill=\"").append(col(fill)).append('"')
                    .append(opacity("fill-opacity", fill)).append("/>\n");
        }

        @Override
        public void gradientRect(double x, double y, double w, double h, Color c, double a0, double a1) {
            String id = "g" + (gradients++);
            defs.append("<linearGradient id=\"").append(id).append("\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"0\">")
                    .append("<stop offset=\"0\" stop-color=\"").append(col(c)).append("\" stop-opacity=\"").append(num(a0)).append("\"/>")
                    .append("<stop offset=\"1\" stop-color=\"").append(col(c)).append("\" stop-opacity=\"").append(num(a1)).append("\"/>")
                    .append("</linearGradient>\n");
            body.append("<rect x=\"").append(num(x)).append("\" y=\"").append(num(y)).append("\" width=\"").append(num(w))
                    .append("\" height=\"").append(num(h)).append("\" fill=\"url(#").append(id).append(")\"/>\n");
        }

        @Override
        public void text(String s, double x, double y, Font f, Color c, int ha) {
            if (textAsPaths) {
                double w = Fonts.width(s, f);
                shape(Fonts.outline(s, f, x - w * (ha + 1) / 2.0, y), null, 0, CAP_BUTT, c);
                return;
            }
            body.append("<text x=\"").append(num(x)).append("\" y=\"").append(num(y)).append('"')
                    .append(" font-family=\"").append(esc(f.getFamily())).append(", Arial, Helvetica, sans-serif\"")
                    .append(" font-size=\"").append(num(f.getSize2D())).append('"');
            if (f.isBold()) body.append(" font-weight=\"bold\"");
            if (f.isItalic()) body.append(" font-style=\"italic\"");
            if (ha == 0) body.append(" text-anchor=\"middle\"");
            else if (ha == 1) body.append(" text-anchor=\"end\"");
            body.append(" fill=\"").append(col(c)).append('"').append(opacity("fill-opacity", c)).append('>')
                    .append(esc(s)).append("</text>\n");
        }

        static String esc(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
        }

        String document(double w, double h, double offX, double offY, Color background) {
            return document(w, h, offX, offY, background, 1);
        }

        /** The SVG; with scale below 1 the page is that much smaller and the drawing is scaled to fit it. */
        String document(double w, double h, double offX, double offY, Color background, double scale) {
            StringBuilder sb = new StringBuilder();
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
            sb.append("<!-- Created with TangleTree ").append(TangleTree.VERSION).append(" -->\n");
            sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:inkscape=\"http://www.inkscape.org/namespaces/inkscape\" width=\"").append(num(w * scale)).append("pt\" height=\"").append(num(h * scale))
                    .append("pt\" viewBox=\"0 0 ").append(num(w)).append(' ').append(num(h)).append("\">\n");
            if (defs.length() > 0) sb.append("<defs>\n").append(defs).append("</defs>\n");
            if (background != null) sb.append("<rect width=\"100%\" height=\"100%\" fill=\"").append(col(background)).append("\"/>\n");
            sb.append("<g transform=\"translate(").append(num(offX)).append(' ').append(num(offY)).append(")\">\n");
            sb.append(body).append("</g>\n</svg>\n");
            return sb.toString();
        }
    }

    // ------------------------------------------------------------------ PDF
    /**
     * Minimal single-page PDF writer. Text uses embedded TrueType fonts (Type0, Identity-H, with a
     * ToUnicode map so it stays searchable and editable) when the font file can be found; otherwise
     * text is written as glyph outlines.
     */
    static final class Pdf implements Painter {
        final StringBuilder cs = new StringBuilder();
        final Map<String, String> extG = new LinkedHashMap<>();
        final Map<String, String> shadings = new LinkedHashMap<>();
        final Color background;
        final boolean embed;
        /** Embedded fonts by "family|style": resource name, face and glyphs used (gid to text). */
        final Map<String, EmbeddedFont> fonts = new LinkedHashMap<>();
        final java.util.Set<String> failed = new java.util.HashSet<>();

        static final class EmbeddedFont {
            String name;
            FontFiles.Face face;
            final java.util.TreeMap<Integer, String> glyphs = new java.util.TreeMap<>();
            final java.util.TreeMap<Integer, Integer> widths = new java.util.TreeMap<>();
        }

        Pdf(Color background) {
            this(background, false);
        }

        Pdf(Color background, boolean embed) {
            this.background = background;
            this.embed = embed;
        }

        private String gs(double a) {
            String key = num(a);
            String name = extG.get(key);
            if (name == null) {
                name = "GS" + extG.size();
                extG.put(key, name);
            }
            return name;
        }

        private void colour(Color c, boolean stroke) {
            cs.append(num(c.getRed() / 255.0)).append(' ').append(num(c.getGreen() / 255.0)).append(' ')
                    .append(num(c.getBlue() / 255.0)).append(stroke ? " RG\n" : " rg\n");
        }

        private void begin(Color stroke, Color fill) {
            cs.append("q\n");
            double a = 1;
            if (stroke != null) a = Math.min(a, stroke.getAlpha() / 255.0);
            if (fill != null) a = Math.min(a, fill.getAlpha() / 255.0);
            if (a < 1) cs.append('/').append(gs(a)).append(" gs\n");
            if (stroke != null) colour(stroke, true);
            if (fill != null) colour(fill, false);
        }

        private void strokeStyle(double w, int cap, float[] dash) {
            cs.append(num(w)).append(" w ").append(cap).append(" J 1 j\n");
            if (dash != null) {
                cs.append('[');
                for (int i = 0; i < dash.length; i++) cs.append(i > 0 ? " " : "").append(num(dash[i]));
                cs.append("] 0 d\n");
            }
        }

        private void path(Shape s) {
            double[] c = new double[6];
            double cx = 0, cy = 0;
            for (PathIterator it = s.getPathIterator(null); !it.isDone(); it.next()) {
                switch (it.currentSegment(c)) {
                    case PathIterator.SEG_MOVETO -> {
                        cs.append(num(c[0])).append(' ').append(num(c[1])).append(" m\n");
                        cx = c[0];
                        cy = c[1];
                    }
                    case PathIterator.SEG_LINETO -> {
                        cs.append(num(c[0])).append(' ').append(num(c[1])).append(" l\n");
                        cx = c[0];
                        cy = c[1];
                    }
                    case PathIterator.SEG_QUADTO -> {
                        double x1 = cx + 2.0 / 3 * (c[0] - cx), y1 = cy + 2.0 / 3 * (c[1] - cy);
                        double x2 = c[2] + 2.0 / 3 * (c[0] - c[2]), y2 = c[3] + 2.0 / 3 * (c[1] - c[3]);
                        cs.append(num(x1)).append(' ').append(num(y1)).append(' ').append(num(x2)).append(' ').append(num(y2))
                                .append(' ').append(num(c[2])).append(' ').append(num(c[3])).append(" c\n");
                        cx = c[2];
                        cy = c[3];
                    }
                    case PathIterator.SEG_CUBICTO -> {
                        cs.append(num(c[0])).append(' ').append(num(c[1])).append(' ').append(num(c[2])).append(' ').append(num(c[3]))
                                .append(' ').append(num(c[4])).append(' ').append(num(c[5])).append(" c\n");
                        cx = c[4];
                        cy = c[5];
                    }
                    case PathIterator.SEG_CLOSE -> cs.append("h\n");
                    default -> { }
                }
            }
        }

        @Override
        public void line(double x1, double y1, double x2, double y2, Color c, double w, int cap, float[] dash) {
            begin(c, null);
            strokeStyle(w, cap, dash);
            cs.append(num(x1)).append(' ').append(num(y1)).append(" m ").append(num(x2)).append(' ').append(num(y2)).append(" l S\nQ\n");
        }

        @Override
        public void shape(Shape s, Color stroke, double w, int cap, Color fill) {
            begin(stroke, fill);
            if (stroke != null) strokeStyle(w, cap, null);
            path(s);
            boolean eo = s.getPathIterator(null).getWindingRule() == PathIterator.WIND_EVEN_ODD;
            if (fill != null && stroke != null) cs.append(eo ? "B*\n" : "B\n");
            else if (fill != null) cs.append(eo ? "f*\n" : "f\n");
            else cs.append("S\n");
            cs.append("Q\n");
        }

        @Override
        public void circle(double cx, double cy, double r, Color fill, Color stroke, double w) {
            shape(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r), stroke, w, CAP_BUTT, fill);
        }

        @Override
        public void rect(double x, double y, double w, double h, Color fill) {
            begin(null, fill);
            cs.append(num(x)).append(' ').append(num(y)).append(' ').append(num(w)).append(' ').append(num(h)).append(" re f\nQ\n");
        }

        @Override
        public void gradientRect(double x, double y, double w, double h, Color c, double a0, double a1) {
            Color bg = background == null ? Color.WHITE : background;
            String c0 = blend(c, bg, a0), c1 = blend(c, bg, a1);
            String name = "Sh" + shadings.size();
            shadings.put(name, "<< /ShadingType 2 /ColorSpace /DeviceRGB /Coords [" + num(x) + " 0 " + num(x + w) + " 0]"
                    + " /Function << /FunctionType 2 /Domain [0 1] /C0 [" + c0 + "] /C1 [" + c1 + "] /N 1 >> /Extend [false false] >>");
            cs.append("q\n").append(num(x)).append(' ').append(num(y)).append(' ').append(num(w)).append(' ').append(num(h))
                    .append(" re W n\n/").append(name).append(" sh\nQ\n");
        }

        private static String blend(Color c, Color bg, double a) {
            return num((c.getRed() * a + bg.getRed() * (1 - a)) / 255.0) + " " + num((c.getGreen() * a + bg.getGreen() * (1 - a)) / 255.0)
                    + " " + num((c.getBlue() * a + bg.getBlue() * (1 - a)) / 255.0);
        }

        private EmbeddedFont fontFor(Font f) {
            String key = f.getFamily(java.util.Locale.ENGLISH) + "|" + f.getStyle();
            if (failed.contains(key)) return null;
            EmbeddedFont ef = fonts.get(key);
            if (ef != null) return ef;
            FontFiles.Face face = FontFiles.find(f.getFamily(java.util.Locale.ENGLISH), f.getStyle());
            if (face == null) {
                failed.add(key);
                return null;
            }
            ef = new EmbeddedFont();
            ef.name = "F" + fonts.size();
            ef.face = face;
            fonts.put(key, ef);
            return ef;
        }

        @Override
        public void text(String s, double x, double y, Font f, Color c, int ha) {
            double w = Fonts.width(s, f);
            double x0 = x - w * (ha + 1) / 2.0;
            EmbeddedFont ef = embed ? fontFor(f) : null;
            if (ef != null && ef.face.font().canDisplayUpTo(s) == -1) {
                Font sized = ef.face.font().deriveFont(1000f);
                java.awt.font.GlyphVector gv = sized.createGlyphVector(Fonts.FRC, s);
                StringBuilder hex = new StringBuilder();
                for (int i = 0; i < gv.getNumGlyphs(); i++) {
                    int gid = gv.getGlyphCode(i);
                    int ci = gv.getGlyphCharIndex(i);
                    ef.glyphs.putIfAbsent(gid, s.substring(ci, Math.min(s.length(), ci + 1)));
                    ef.widths.putIfAbsent(gid, Math.round(gv.getGlyphMetrics(i).getAdvance()));
                    hex.append(String.format(java.util.Locale.ROOT, "%04X", gid));
                }
                begin(null, c);
                cs.append("BT /").append(ef.name).append(' ').append(num(f.getSize2D())).append(" Tf 1 0 0 -1 ")
                        .append(num(x0)).append(' ').append(num(y)).append(" Tm <").append(hex).append("> Tj ET\nQ\n");
                return;
            }
            shape(Fonts.outline(s, f, x0, y), null, 0, CAP_BUTT, c);
        }

        /** Finished pages: content, width and height. */
        private final List<Object[]> pages = new ArrayList<>();

        /** Closes the current page; drawing afterwards goes on a new page of the same document. */
        void endPage(double w, double h, double offX, double offY) {
            endPage(w, h, offX, offY, 1);
        }

        /** Closes the page; with scale below 1 the page is that much smaller and the drawing is scaled to fit it. */
        void endPage(double w, double h, double offX, double offY, double scale) {
            StringBuilder content = new StringBuilder();
            content.append(num(scale)).append(" 0 0 ").append(num(-scale)).append(" 0 ").append(num(h * scale)).append(" cm\n");
            if (background != null) {
                content.append(num(background.getRed() / 255.0)).append(' ').append(num(background.getGreen() / 255.0)).append(' ')
                        .append(num(background.getBlue() / 255.0)).append(" rg 0 0 ").append(num(w)).append(' ').append(num(h)).append(" re f\n");
            }
            content.append("1 0 0 1 ").append(num(offX)).append(' ').append(num(offY)).append(" cm\n");
            content.append(cs);
            pages.add(new Object[]{content.toString(), w * scale, h * scale});
            cs.setLength(0);
        }

        byte[] document(double w, double h, double offX, double offY) {
            endPage(w, h, offX, offY);
            return document();
        }

        /** The document with every page ended so far. */
        byte[] document() {
            List<byte[]> objs = new ArrayList<>();
            // 1 catalog, 2 pages, 3 info, then fonts, then a page and its content per page
            objs.add(null);
            objs.add(null);
            objs.add(bytes("<< /Producer (TangleTree " + TangleTree.VERSION + ") /Creator (TangleTree) >>"));
            StringBuilder fontRes = new StringBuilder();
            for (EmbeddedFont ef : fonts.values()) {
                try {
                    byte[] file = java.nio.file.Files.readAllBytes(ef.face.file().toPath());
                    int fileObj = objs.size() + 1;
                    objs.add(stream("/Length1 " + file.length, file));
                    String psName = ef.face.font().getPSName().replaceAll("[^A-Za-z0-9+-]", "");
                    java.awt.font.LineMetrics lm = ef.face.font().deriveFont(1000f).getLineMetrics("Hg", Fonts.FRC);
                    boolean italic = (ef.face.font().getFontName(java.util.Locale.ENGLISH).toLowerCase(java.util.Locale.ROOT).contains("italic"));
                    int descObj = objs.size() + 1;
                    objs.add(bytes("<< /Type /FontDescriptor /FontName /" + psName + " /Flags " + (italic ? 96 : 32)
                            + " /FontBBox [-600 -300 1600 1000] /ItalicAngle " + (italic ? -12 : 0) + " /Ascent " + Math.round(lm.getAscent())
                            + " /Descent " + -Math.round(lm.getDescent()) + " /CapHeight 700 /StemV 80 /FontFile2 " + fileObj + " 0 R >>"));
                    StringBuilder wArr = new StringBuilder("[");
                    for (Map.Entry<Integer, Integer> e : ef.widths.entrySet()) wArr.append(e.getKey()).append(" [").append(e.getValue()).append("] ");
                    wArr.append(']');
                    int cidObj = objs.size() + 1;
                    objs.add(bytes("<< /Type /Font /Subtype /CIDFontType2 /BaseFont /" + psName
                            + " /CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor " + descObj
                            + " 0 R /CIDToGIDMap /Identity /DW 1000 /W " + wArr + " >>"));
                    int toUni = objs.size() + 1;
                    objs.add(stream("", toUnicode(ef).getBytes(StandardCharsets.ISO_8859_1)));
                    int type0 = objs.size() + 1;
                    objs.add(bytes("<< /Type /Font /Subtype /Type0 /BaseFont /" + psName + " /Encoding /Identity-H /DescendantFonts [" + cidObj
                            + " 0 R] /ToUnicode " + toUni + " 0 R >>"));
                    fontRes.append(" /").append(ef.name).append(' ').append(type0).append(" 0 R");
                } catch (IOException e) {
                    // a font that cannot be read leaves its text missing; this should not happen as files were checked
                }
            }
            StringBuilder res = new StringBuilder("<< /ProcSet [/PDF /Text]");
            if (fontRes.length() > 0) res.append(" /Font <<").append(fontRes).append(" >>");
            if (!extG.isEmpty()) {
                res.append(" /ExtGState <<");
                for (Map.Entry<String, String> e : extG.entrySet())
                    res.append(" /").append(e.getValue()).append(" << /Type /ExtGState /CA ").append(e.getKey()).append(" /ca ").append(e.getKey()).append(" >>");
                res.append(" >>");
            }
            if (!shadings.isEmpty()) {
                res.append(" /Shading <<");
                for (Map.Entry<String, String> e : shadings.entrySet()) res.append(" /").append(e.getKey()).append(' ').append(e.getValue());
                res.append(" >>");
            }
            res.append(" >>");
            StringBuilder kids = new StringBuilder();
            for (Object[] pg : pages) {
                int contentObj = objs.size() + 1;
                objs.add(stream("", ((String) pg[0]).getBytes(StandardCharsets.ISO_8859_1)));
                int pageObj = objs.size() + 1;
                objs.add(bytes("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + num((double) pg[1]) + " " + num((double) pg[2]) + "] /Resources "
                        + res + " /Contents " + contentObj + " 0 R >>"));
                kids.append(pageObj).append(" 0 R ");
            }
            objs.set(0, bytes("<< /Type /Catalog /Pages 2 0 R >>"));
            objs.set(1, bytes("<< /Type /Pages /Kids [" + kids.toString().strip() + "] /Count " + pages.size() + " >>"));

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            long[] off = new long[objs.size() + 1];
            write(out, "%PDF-1.4\n%âãÏÓ\n");
            for (int i = 0; i < objs.size(); i++) {
                off[i + 1] = out.size();
                write(out, (i + 1) + " 0 obj\n");
                byte[] b = objs.get(i);
                out.write(b, 0, b.length);
                write(out, "\nendobj\n");
            }
            long xref = out.size();
            StringBuilder x = new StringBuilder("xref\n0 " + (objs.size() + 1) + "\n0000000000 65535 f \n");
            for (int i = 1; i <= objs.size(); i++) x.append(String.format(Locale.ROOT, "%010d 00000 n \n", off[i]));
            x.append("trailer\n<< /Size ").append(objs.size() + 1).append(" /Root 1 0 R /Info 3 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
            write(out, x.toString());
            return out.toByteArray();
        }

        private static String toUnicode(EmbeddedFont ef) {
            StringBuilder sb = new StringBuilder();
            sb.append("/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n")
                    .append("/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n");
            List<Map.Entry<Integer, String>> e = new ArrayList<>(ef.glyphs.entrySet());
            for (int i = 0; i < e.size(); i += 100) {
                List<Map.Entry<Integer, String>> chunk = e.subList(i, Math.min(e.size(), i + 100));
                sb.append(chunk.size()).append(" beginbfchar\n");
                for (Map.Entry<Integer, String> g : chunk) {
                    StringBuilder u = new StringBuilder();
                    for (char ch : g.getValue().toCharArray()) u.append(String.format(Locale.ROOT, "%04X", (int) ch));
                    sb.append(String.format(Locale.ROOT, "<%04X> <%s>\n", g.getKey(), u));
                }
                sb.append("endbfchar\n");
            }
            sb.append("endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n");
            return sb.toString();
        }

        private static byte[] bytes(String s) {
            return s.getBytes(StandardCharsets.ISO_8859_1);
        }

        private static byte[] stream(String extra, byte[] raw) {
            Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
            d.setInput(raw);
            d.finish();
            ByteArrayOutputStream z = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            while (!d.finished()) z.write(buf, 0, d.deflate(buf));
            d.end();
            byte[] data = z.toByteArray();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            write(o, "<< /Length " + data.length + " /Filter /FlateDecode " + extra + " >>\nstream\n");
            o.write(data, 0, data.length);
            write(o, "\nendstream");
            return o.toByteArray();
        }

        private static void write(ByteArrayOutputStream o, String s) {
            byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
            o.write(b, 0, b.length);
        }
    }
}
