package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/** Writes the figure as PNG, TIFF, SVG or PDF, cropped tightly with a small pad (like bbox_inches="tight"). */
final class Exporter {
    static final double PAD = 3.6; // 0.05 in

    private Exporter() {}

    static final class Frame {
        Painter.DisplayList dl;
        /** Size of the drawing in its own units (points) and where it starts. */
        double w, h, offX, offY;
        /** Factor that brings a drawing wider than the requested figure width down to that width (1 when it fits). */
        double scale = 1;
    }

    static Frame frame(Session ses) {
        Renderer r = new Renderer(ses, null);
        Frame f = new Frame();
        f.dl = r.render();
        Rectangle2D b = f.dl.bounds();
        f.w = b.getWidth() + 2 * PAD;
        f.h = b.getHeight() + 2 * PAD;
        f.offX = PAD - b.getX();
        f.offY = PAD - b.getY();
        double target = ses.s.figureWidthMm * Renderer.MM;
        if (ses.s.figureWidthMm > 0 && f.w > target * 1.0005) f.scale = target / f.w;
        return f;
    }

    static void export(Session ses, Path out) throws IOException {
        String name = out.getFileName().toString().toLowerCase(Locale.ROOT);
        Frame f = frame(ses);
        Settings s = ses.s;
        if (name.endsWith(".svg")) {
            Outputs.Svg svg = new Outputs.Svg(s.svgTextAsPaths);
            f.dl.replay(svg);
            Files.writeString(out, svg.document(f.w, f.h, f.offX, f.offY, s.transparentBackground ? null : Color.WHITE, f.scale), StandardCharsets.UTF_8);
        } else if (name.endsWith(".pdf")) {
            Outputs.Pdf pdf = new Outputs.Pdf(Color.WHITE, s.pdfEmbedFonts);
            f.dl.replay(pdf);
            pdf.endPage(f.w, f.h, f.offX, f.offY, f.scale);
            Files.write(out, pdf.document());
        } else if (name.endsWith(".tif") || name.endsWith(".tiff")) {
            writeRaster(raster(f, s.dpi, false), "tif", s.dpi, out);
        } else {
            writeRaster(raster(f, s.dpi, s.transparentBackground), "png", s.dpi, out);
        }
    }

    /**
     * Draws the project once for every tree in the given files, each tree put in turn in one slot,
     * as the pages of one PDF. Returns a tab-separated summary with the distances between the
     * replaced tree and its neighbour.
     */
    /** A batch run: the summary table and the files (or trees) that could not be drawn. */
    record Batch(String summary, int pages, List<String> skipped) {}

    static Batch batch(Session ses, int slot, List<Path> files, Path out, java.util.function.Consumer<String> log) throws IOException {
        Settings s = ses.s;
        String keepTitle = s.trees[slot].title, keepPath = s.trees[slot].path;
        Tree keepRaw = ses.raw[slot];
        char letter = Settings.LETTERS.charAt(slot);
        StringBuilder sum = new StringBuilder("page\tfile\ttree_in_file\tslot\tcompared_with\tshared_taxa\tRF\tnRF\tnIRF\tnCID\tquartet_distance\tcrossings\tstatus\n");
        Outputs.Pdf pdf = new Outputs.Pdf(Color.WHITE, s.pdfEmbedFonts);
        List<String> skipped = new java.util.ArrayList<>();
        int page = 0;
        try {
            for (Path p : files) {
                List<Tree> trees;
                try {
                    String text = Session.readText(p.toString());
                    if (text.isBlank()) throw new IOException("the file is empty");
                    trees = NewickIO.parseAny(text);
                    if (trees.isEmpty()) throw new IOException("no tree found");
                } catch (IOException | RuntimeException e) {
                    String why = e.getMessage() == null ? e.toString() : e.getMessage();
                    skipped.add(p.getFileName() + ": " + why);
                    sum.append("\t").append(p.getFileName()).append("\t\t").append(letter).append("\t\t\t\t\t\t\t\t\t")
                            .append("skipped: ").append(why.replace('\t', ' ').replace('\n', ' ')).append('\n');
                    if (log != null) log.accept("skipped " + p.getFileName() + ": " + why);
                    continue;
                }
                String nm = p.getFileName().toString().replaceFirst("\\.[^.]+$", "");
                for (int i = 0; i < trees.size(); i++) {
                    Tree t = trees.get(i);
                    t.labelsToAttributes();
                    ses.raw[slot] = t;
                    s.trees[slot].path = p.toString();
                    s.trees[slot].title = trees.size() > 1 ? nm + " #" + (i + 1) : nm;
                    ses.rebuild(true);
                    List<Integer> d = ses.drawn();
                    int at = d.indexOf(slot), other = at > 0 ? d.get(at - 1) : at >= 0 && at + 1 < d.size() ? d.get(at + 1) : -1;
                    if (at < 0 || other < 0) {
                        String why = "no taxa shared with the other trees";
                        skipped.add(p.getFileName() + (trees.size() > 1 ? " #" + (i + 1) : "") + ": " + why);
                        sum.append("\t").append(p.getFileName()).append('\t').append(i + 1).append('\t').append(letter)
                                .append("\t\t0\t\t\t\t\t\t\tskipped: ").append(why).append('\n');
                        continue;
                    }
                    Frame f = frame(ses);
                    f.dl.replay(pdf);
                    pdf.endPage(f.w, f.h, f.offX, f.offY, f.scale);
                    page++;
                    sum.append(page).append('\t').append(p.getFileName()).append('\t').append(i + 1).append('\t').append(letter).append('\t');
                    Compare.Metrics m = Compare.metrics(ses, other, slot, false);
                    int k = Math.min(at, d.indexOf(other));
                    sum.append(Settings.LETTERS.charAt(other)).append('\t').append(m.taxa).append('\t').append(Double.isNaN(m.rf) ? "NA" : String.valueOf(Math.round(m.rf)))
                            .append('\t').append(fmt(m.nrf)).append('\t').append(fmt(m.nirf)).append('\t').append(fmt(m.ncid)).append('\t').append(fmt(m.quartet))
                            .append('\t').append(ses.crossings[k]).append("\tdrawn\n");
                    if (log != null) log.accept(page + ": " + s.trees[slot].title);
                }
            }
        } finally {
            ses.raw[slot] = keepRaw;
            s.trees[slot].title = keepTitle;
            s.trees[slot].path = keepPath;
            ses.rebuild(true);
        }
        if (page == 0) throw new IOException("no page could be drawn" + (skipped.isEmpty() ? "" : ":\n  " + String.join("\n  ", skipped)));
        Files.write(out, pdf.document());
        return new Batch(sum.toString(), page, skipped);
    }

    private static String fmt(double v) {
        return Double.isNaN(v) ? "NA" : String.format(Locale.ROOT, "%.4f", v);
    }

    static BufferedImage raster(Frame f, int dpi, boolean transparent) {
        double sc = dpi / 72.0 * f.scale;
        int w = (int) Math.ceil(f.w * sc), h = (int) Math.ceil(f.h * sc);
        BufferedImage img = new BufferedImage(w, h, transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        if (!transparent) {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
        }
        g.scale(sc, sc);
        g.translate(f.offX, f.offY);
        f.dl.replay(new Outputs.G2(g));
        g.dispose();
        return img;
    }

    static void writeRaster(BufferedImage img, String fmt, int dpi, Path out) throws IOException {
        Iterator<ImageWriter> it = ImageIO.getImageWritersByFormatName(fmt);
        if (!it.hasNext()) throw new IOException("no " + fmt + " writer in this Java runtime");
        ImageWriter w = it.next();
        ImageWriteParam param = w.getDefaultWriteParam();
        if (fmt.equals("tif") && param.canWriteCompressed()) {
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionType("LZW");
        }
        IIOMetadata md = w.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(img), param);
        try {
            if (fmt.equals("png")) {
                // the JDK maps the standard pixel-size tag to pHYs wrongly, so write pHYs natively
                IIOMetadataNode root = new IIOMetadataNode("javax_imageio_png_1.0");
                IIOMetadataNode phys = new IIOMetadataNode("pHYs");
                String ppm = Integer.toString((int) Math.round(dpi / 0.0254));
                phys.setAttribute("pixelsPerUnitXAxis", ppm);
                phys.setAttribute("pixelsPerUnitYAxis", ppm);
                phys.setAttribute("unitSpecifier", "meter");
                root.appendChild(phys);
                md.mergeTree("javax_imageio_png_1.0", root);
                throw new IllegalStateException("done");
            }
            double mmPerPx = 25.4 / dpi;
            IIOMetadataNode root = new IIOMetadataNode("javax_imageio_1.0");
            IIOMetadataNode dim = new IIOMetadataNode("Dimension");
            IIOMetadataNode hs = new IIOMetadataNode("HorizontalPixelSize");
            hs.setAttribute("value", Double.toString(mmPerPx));
            IIOMetadataNode vs = new IIOMetadataNode("VerticalPixelSize");
            vs.setAttribute("value", Double.toString(mmPerPx));
            dim.appendChild(hs);
            dim.appendChild(vs);
            root.appendChild(dim);
            md.mergeTree("javax_imageio_1.0", root);
        } catch (IllegalStateException done) {
            // png handled
        } catch (Exception ignored) {
            // resolution tag is optional
        }
        Files.deleteIfExists(out);
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(out.toFile())) {
            w.setOutput(ios);
            w.write(null, new IIOImage(img, null, md), param);
        } finally {
            w.dispose();
        }
    }
}
