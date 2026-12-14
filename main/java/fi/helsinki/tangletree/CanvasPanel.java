package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.function.BiConsumer;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/** Live preview of the figure. Click a node to select it, right-click for the node menu, Ctrl+wheel to zoom. */
final class CanvasPanel extends JPanel implements Scrollable {
    private Painter.DisplayList dl;
    private List<Renderer.Hit> hits = List.of();
    private List<Renderer.Pick> picks = List.of();
    private Renderer.Pick hover;
    /** selected elements, by part, tree and id, so the selection survives redrawing */
    final java.util.LinkedHashSet<String> selection = new java.util.LinkedHashSet<>();
    BiConsumer<Renderer.Pick, MouseEvent> onPick = (p, e) -> { };
    java.util.function.Consumer<Renderer.Pick> onEdit = p -> { };
    Runnable onDelete = () -> { }, onEscape = () -> { };

    /** Called when an element has been dragged: the move in figure points and, for arrows, which end (0 for the whole arrow). */
    interface Drop {
        void drop(Renderer.Pick p, double dx, double dy, int handle);
    }

    Drop onDrop = (p, dx, dy, h) -> { };
    private Renderer.Pick dragPick;
    private int dragHandle, pressX, pressY;
    private double dragDx, dragDy;
    private boolean dragging;

    static boolean draggable(Renderer.Pick p) {
        return switch (p.part()) {
            case TITLE, SUBTITLE, ANNOTATION, LEGEND, FREE -> true;
            case TIP, BRANCH, NODE -> p.node() != null && p.node().parent != null;
            default -> false;
        };
    }

    private static boolean vertical(Renderer.Pick p) {
        return p.part() == Style.Part.TIP || p.part() == Style.Part.BRANCH || p.part() == Style.Part.NODE;
    }

    double[] toFigure(int mx, int my) {
        return new double[]{(mx - originX()) / zoom - offX, (my - originY()) / zoom - offY};
    }

    /** Top-left corner of the drawn figure, in figure points. */
    double[] figureCorner() {
        return new double[]{Exporter.PAD - offX, Exporter.PAD - offY};
    }
    private double offX, offY, figW = 100, figH = 100;
    double zoom = 1.6;
    boolean fit = true;
    Node selected;
    int selectedTree = -1;
    BiConsumer<Renderer.Hit, MouseEvent> onClick = (h, e) -> { };
    Runnable onZoom = () -> { };
    java.util.function.Consumer<Renderer.Hit> onHover = h -> { };

    CanvasPanel() {
        setBackground(new Color(0xE9ECEF));
        MouseAdapter m = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                Renderer.Pick p = pickAt(e.getX(), e.getY());
                if (p != null && e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    onEdit.accept(p);
                    return;
                }
                onPick.accept(p, e);
                dragPick = null;
                dragging = false;
                if (p != null && SwingUtilities.isLeftMouseButton(e) && !e.isShiftDown() && draggable(p)) {
                    dragPick = p;
                    pressX = e.getX();
                    pressY = e.getY();
                    dragHandle = 0;
                    if (p.ref() instanceof Settings.Free f && f.kind == Settings.Free.Kind.ARROW) {
                        double[] fp = toFigure(e.getX(), e.getY());
                        double tol = 4 / zoom + 1.5;
                        if (Math.hypot(fp[0] - f.x, fp[1] - f.y) < tol) dragHandle = 1;
                        else if (Math.hypot(fp[0] - f.x2, fp[1] - f.y2) < tol) dragHandle = 2;
                    }
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragPick == null) return;
                if (!dragging && Math.hypot(e.getX() - pressX, e.getY() - pressY) < 4) return;
                dragging = true;
                dragDx = vertical(dragPick) ? 0 : (e.getX() - pressX) / zoom;
                dragDy = (e.getY() - pressY) / zoom;
                setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.MOVE_CURSOR));
                repaint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (dragPick != null && dragging) {
                    Renderer.Pick p = dragPick;
                    double dx = dragDx, dy = dragDy;
                    int h = dragHandle;
                    dragPick = null;
                    dragging = false;
                    repaint();
                    onDrop.drop(p, dx, dy, h);
                }
                dragPick = null;
                dragging = false;
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                if (e.isControlDown() || e.isMetaDown()) {
                    setZoom(zoom * (e.getWheelRotation() < 0 ? 1.12 : 1 / 1.12));
                } else {
                    getParent().dispatchEvent(SwingUtilities.convertMouseEvent(CanvasPanel.this, e, getParent()));
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                Renderer.Hit h = hitAt(e.getX(), e.getY());
                Renderer.Pick p = pickAt(e.getX(), e.getY());
                setCursor(java.awt.Cursor.getPredefinedCursor(p != null || h != null ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
                if (p != hover) {
                    hover = p;
                    setToolTipText(p == null ? null : "<html><b>" + esc(p.what()) + "</b></html>");
                    repaint();
                }
                onHover.accept(h);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = null;
                repaint();
                onHover.accept(null);
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        addMouseWheelListener(m);
        setFocusable(true);
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_DELETE || e.getKeyCode() == KeyEvent.VK_BACK_SPACE) {
                    onDelete.run();
                    e.consume();
                } else if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    onEscape.run();
                    e.consume();
                }
            }
        });
        javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
    }

    private static String esc(String t) {
        return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String keyOf(Renderer.Pick p) {
        return p.part() + "\u0000" + p.tree() + "\u0000" + p.id();
    }

    /** The selected elements as currently drawn. */
    List<Renderer.Pick> selectedPicks() {
        java.util.Map<String, Renderer.Pick> first = new java.util.LinkedHashMap<>();
        for (Renderer.Pick p : picks) if (selection.contains(keyOf(p))) first.putIfAbsent(keyOf(p), p);
        return new java.util.ArrayList<>(first.values());
    }

    private Renderer.Hit hitFor(Renderer.Pick p) {
        for (Renderer.Hit h : hits) if (h.node() == p.node()) return h;
        return null;
    }

    private static final List<Style.Part> PRIORITY = List.of(Style.Part.TIP, Style.Part.ANNOTATION, Style.Part.SUPPORT, Style.Part.TITLE,
            Style.Part.SUBTITLE, Style.Part.LEGEND, Style.Part.EVENT, Style.Part.DOT, Style.Part.NODE, Style.Part.BRANCH, Style.Part.LINK);

    Renderer.Pick pickAt(int mx, int my) {
        double fx = (mx - originX()) / zoom - offX, fy = (my - originY()) / zoom - offY;
        Renderer.Pick best = null;
        int bp = Integer.MAX_VALUE;
        // at small zoom, give lines and dots a little more room
        double slack = Math.max(0, 3 / zoom - 1.5);
        for (Renderer.Pick p : picks) {
            Shape a = p.area();
            boolean in = a.contains(fx, fy) || slack > 0 && a.intersects(fx - slack, fy - slack, 2 * slack, 2 * slack);
            if (!in) continue;
            int pr = PRIORITY.indexOf(p.part());
            if (pr <= bp) {
                bp = pr;
                best = p;
            }
        }
        return best;
    }

    void setFigure(Painter.DisplayList dl, List<Renderer.Hit> hits, List<Renderer.Pick> picks) {
        this.picks = picks;
        hover = null;
        setFigure(dl, hits);
    }

    void setFigure(Painter.DisplayList dl, List<Renderer.Hit> hits) {
        this.dl = dl;
        this.hits = hits;
        Rectangle2D b = dl.bounds();
        figW = b.getWidth() + 2 * Exporter.PAD;
        figH = b.getHeight() + 2 * Exporter.PAD;
        offX = Exporter.PAD - b.getX();
        offY = Exporter.PAD - b.getY();
        if (fit) fitWidth();
        revalidate();
        repaint();
    }

    void fitWidth() {
        if (getParent() instanceof JViewport vp && vp.getWidth() > 50) {
            double z = Math.min((vp.getWidth() - 30) / figW, (vp.getHeight() - 30) / figH);
            zoom = Math.max(0.2, z);
        }
        revalidate();
        repaint();
        onZoom.run();
    }

    void setZoom(double z) {
        fit = false;
        zoom = Math.max(0.2, Math.min(12, z));
        revalidate();
        repaint();
        onZoom.run();
    }

    private double originX() {
        return Math.max(15, (getWidth() - figW * zoom) / 2);
    }

    private double originY() {
        return 15;
    }

    private Renderer.Hit hitAt(int mx, int my) {
        double fx = (mx - originX()) / zoom - offX, fy = (my - originY()) / zoom - offY;
        Renderer.Hit best = null;
        double bd = 7 / zoom + 2;
        for (Renderer.Hit h : hits) if (h.label() != null && h.label().contains(fx, fy)) return h;
        for (Renderer.Hit h : hits) {
            double d = Math.hypot(h.x() - fx, h.y() - fy);
            if (d < bd) {
                bd = d;
                best = h;
            }
        }
        return best;
    }

    /** Screen position of a point of the figure. */
    java.awt.Point toScreen(double fx, double fy) {
        return new java.awt.Point((int) Math.round(originX() + (fx + offX) * zoom), (int) Math.round(originY() + (fy + offY) * zoom));
    }

    List<Renderer.Pick> picks() {
        return picks;
    }

    private Shape grow(Shape a) {
        if (a instanceof Rectangle2D r) return new Rectangle2D.Double(r.getX() - 1, r.getY() - 0.8, r.getWidth() + 2, r.getHeight() + 1.6);
        return a;
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension((int) (figW * zoom + 30), (int) (figH * zoom + 30));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        double ox = originX(), oy = originY();
        g.setColor(new Color(0, 0, 0, 30));
        g.fillRect((int) ox + 3, (int) oy + 3, (int) (figW * zoom), (int) (figH * zoom));
        g.setColor(Color.WHITE);
        g.fillRect((int) ox, (int) oy, (int) Math.ceil(figW * zoom), (int) Math.ceil(figH * zoom));
        if (dl != null) {
            g.translate(ox, oy);
            g.scale(zoom, zoom);
            g.translate(offX, offY);
            dl.replay(new Outputs.G2(g));
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (Renderer.Pick p : selectedPicks()) {
                g.setColor(new Color(255, 140, 0, 45));
                g.fill(grow(p.area()));
                g.setColor(new Color(230, 110, 0));
                g.setStroke(new BasicStroke((float) (1.6 / zoom)));
                g.draw(grow(p.area()));
            }
            if (dragging && dragPick != null) {
                g.setColor(new Color(0, 120, 215, 200));
                g.setStroke(new BasicStroke((float) (1.4 / zoom), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 4f,
                        new float[]{(float) (4 / zoom), (float) (3 / zoom)}, 0f));
                if (dragHandle > 0 && dragPick.ref() instanceof Settings.Free f) {
                    double fx = dragHandle == 1 ? f.x2 : f.x, fy = dragHandle == 1 ? f.y2 : f.y;
                    double mx = (dragHandle == 1 ? f.x : f.x2) + dragDx, my = (dragHandle == 1 ? f.y : f.y2) + dragDy;
                    g.draw(new java.awt.geom.Line2D.Double(fx, fy, mx, my));
                } else {
                    g.draw(java.awt.geom.AffineTransform.getTranslateInstance(dragDx, dragDy).createTransformedShape(grow(dragPick.area())));
                }
            }
            if (hover != null) {
                g.setColor(new Color(0, 120, 215, 170));
                g.setStroke(new BasicStroke((float) (1.2 / zoom), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 4f,
                        new float[]{(float) (3 / zoom), (float) (2 / zoom)}, 0f));
                g.draw(grow(hover.area()));
            }
        }
        g.dispose();
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
    @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 160; }
    @Override public boolean getScrollableTracksViewportWidth() {
        return getParent() instanceof JViewport vp && vp.getWidth() > getPreferredSize().width;
    }
    @Override public boolean getScrollableTracksViewportHeight() {
        return getParent() instanceof JViewport vp && vp.getHeight() > getPreferredSize().height;
    }
}
