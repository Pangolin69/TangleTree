package fi.helsinki.tangletree;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;

/**
 * The Format panel beside the figure: formats whatever is selected on the canvas. Changes apply at
 * once to every selected element, at the chosen scope (this element, this taxon or clade in every
 * tree, every element of the kind in this tree, or in every tree).
 */
final class Inspector extends JPanel implements javax.swing.Scrollable {

    interface Host {
        Settings settings();

        List<Renderer.Pick> selection();

        void formatted();

        void deleteSelection();

        String textOf(Renderer.Pick p);

        void setText(Renderer.Pick p, String text);

        void groupColour(Renderer.Pick p);

        void shadeClade();

        /** The shaded clade that colours the selected node or tip, or null. */
        Settings.Annotation selectedShade();

        /** Shading changed: while a slider is dragged only redraw, at the end keep it in the undo history. */
        void shadingChanged(boolean dragging);
    }

    static final Color[] PALETTE = {
            new Color(0x000000), new Color(0x555555), new Color(0x999999), new Color(0xFFFFFF),
            new Color(0xE69F00), new Color(0x56B4E9), new Color(0x009E73), new Color(0xF0E442),
            new Color(0x0072B2), new Color(0xD55E00), new Color(0xCC79A7), new Color(0x8C510A),
            new Color(0xB2182B), new Color(0x2166AC), new Color(0x1B7837), new Color(0x6A3D9A)};

    enum Scope {
        THIS("This element"), ELEMENT_ALL("This taxon or clade in every tree"), KIND_TREE("Every one of its kind in this tree"),
        KIND_ALL("Every one of its kind in every tree");
        final String label;
        Scope(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    private static final Set<Style.Part> TEXT = EnumSet.of(Style.Part.TIP, Style.Part.SUPPORT, Style.Part.ANNOTATION, Style.Part.TITLE,
            Style.Part.SUBTITLE, Style.Part.LEGEND, Style.Part.FREE);
    private static final Set<Style.Part> LINE = EnumSet.of(Style.Part.BRANCH, Style.Part.LINK, Style.Part.ANNOTATION, Style.Part.NODE, Style.Part.FREE);
    private static final Set<Style.Part> SIZED = EnumSet.of(Style.Part.NODE, Style.Part.DOT, Style.Part.EVENT);

    private final Host host;
    private final JLabel what = new JLabel("Click any part of the figure");
    private final JComboBox<Scope> scope = new JComboBox<>(Scope.values());
    private final JTextField text = new JTextField();
    private final JComboBox<String> font;
    private final JSpinner size = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 72.0, 0.5));
    private final JComboBox<String> bold = new JComboBox<>(new String[]{"Default", "Bold", "Not bold"});
    private final JComboBox<String> italic = new JComboBox<>(new String[]{"Default", "Italic", "Upright"});
    private final JButton colour = new JButton("Default");
    private final JSpinner width = new JSpinner(new SpinnerNumberModel(0.0, 0.0, 20.0, 0.1));
    private final JCheckBox dashed = new JCheckBox("Dashed");
    private final JCheckBox clade = new JCheckBox("Whole clade below");
    private final JCheckBox hidden = new JCheckBox("Hidden");
    private final JButton group = new JButton("Group colour…"), shade = new JButton("Shade clade…"), reset = new JButton("Reset formatting"),
            delete = new JButton("Delete");
    private final List<JComponent> textOnly = new ArrayList<>(), lineOnly = new ArrayList<>(), sizeOnly = new ArrayList<>();
    private boolean loading;

    // ---- the fold-out shading section
    private final JButton shadeToggle = new JButton();
    private final JPanel shadePanel = new JPanel(new GridBagLayout());
    private final JLabel selName = new JLabel();
    private final javax.swing.JSlider selOp = slider(), allOp = slider(), grpStart = slider(), grpEnd = slider();
    private final JCheckBox selFade = new JCheckBox("Fade toward the connectors"), allFade = new JCheckBox("Fade toward the connectors"),
            grpOn = new JCheckBox("Shade group bands");
    private final JButton selColour = new JButton("Other colour…");
    private final List<JComponent> selOnly = new ArrayList<>(), allOnly = new ArrayList<>();
    private static boolean shadingOpen;

    Inspector(Host host) {
        super(new BorderLayout());
        this.host = host;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        List<String> fams = new ArrayList<>();
        fams.add("Default");
        fams.addAll(List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        font = new JComboBox<>(fams.toArray(new String[0]));
        font.setMaximumRowCount(24);

        JPanel g = new JPanel(new GridBagLayout());
        int[] row = {0};
        JLabel head = new JLabel("Format");
        head.setFont(head.getFont().deriveFont(Font.BOLD, 14f));
        full(g, row, head);
        what.setFont(what.getFont().deriveFont(Font.PLAIN, 11.5f));
        full(g, row, what);
        add(g, row, "Apply to", scope, null);
        add(g, row, "Text", text, textOnly);
        add(g, row, "Font", font, textOnly);
        add(g, row, "Size (pt)", size, null);
        add(g, row, "Weight", bold, textOnly);
        add(g, row, "Slant", italic, textOnly);
        JPanel cp = new JPanel(new BorderLayout(4, 0));
        cp.add(colour, BorderLayout.CENTER);
        JButton clear = new JButton("×");
        clear.setToolTipText("Back to the default colour");
        cp.add(clear, BorderLayout.EAST);
        add(g, row, "Colour", cp, null);
        JPanel pal = new JPanel(new GridLayout(2, 8, 2, 2));
        for (Color c : PALETTE) {
            JButton b = new JButton(Form.swatch(c));
            b.setMargin(new Insets(1, 1, 1, 1));
            b.setToolTipText(Settings.hex(c));
            b.addActionListener(e -> set(st -> st.colour = c));
            pal.add(b);
        }
        full(g, row, pal);
        add(g, row, "Line width (pt)", width, lineOnly);
        full(g, row, dashed);
        lineOnly.add(dashed);
        full(g, row, clade);
        full(g, row, hidden);
        JPanel bs = new JPanel(new GridLayout(0, 1, 3, 3));
        bs.add(group);
        bs.add(shade);
        bs.add(reset);
        bs.add(delete);
        full(g, row, bs);
        buildShading();
        full(g, row, shadeToggle);
        full(g, row, shadePanel);
        GridBagConstraints f = new GridBagConstraints();
        f.gridy = row[0];
        f.weighty = 1;
        g.add(new JPanel(), f);
        add(g, BorderLayout.CENTER);
        setPreferredSize(null);

        text.addActionListener(e -> {
            if (loading) return;
            for (Renderer.Pick p : host.selection()) host.setText(p, text.getText());
        });
        font.addActionListener(e -> set(st -> st.font = font.getSelectedIndex() <= 0 ? null : (String) font.getSelectedItem()));
        size.addChangeListener(e -> set(st -> st.size = num(size) <= 0 ? Double.NaN : num(size)));
        bold.addActionListener(e -> set(st -> st.bold = tri(bold)));
        italic.addActionListener(e -> set(st -> st.italic = tri(italic)));
        width.addChangeListener(e -> set(st -> st.width = num(width) <= 0 ? Double.NaN : num(width)));
        dashed.addActionListener(e -> set(st -> st.dashed = dashed.isSelected() ? Boolean.TRUE : null));
        clade.addActionListener(e -> set(st -> st.clade = clade.isSelected()));
        hidden.addActionListener(e -> set(st -> st.hidden = hidden.isSelected()));
        colour.addActionListener(e -> {
            Color c = JColorChooser.showDialog(this, "Colour", current() != null && current().colour != null ? current().colour : Color.BLACK);
            if (c != null) set(st -> st.colour = c);
        });
        clear.addActionListener(e -> set(st -> st.colour = null));
        scope.addActionListener(e -> {
            if (!loading) refresh();
        });
        reset.addActionListener(e -> {
            for (Renderer.Pick p : host.selection()) host.settings().styles.remove(key(p));
            host.formatted();
        });
        delete.addActionListener(e -> host.deleteSelection());
        shade.setToolTipText("Shade the background of the selected clade (S)");
        shade.addActionListener(e -> host.shadeClade());
        group.addActionListener(e -> {
            List<Renderer.Pick> sel = host.selection();
            if (!sel.isEmpty()) host.groupColour(sel.get(0));
        });
        refresh();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(270, super.getPreferredSize().height);
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return new Dimension(270, 600); }
    @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 16; }
    @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return 160; }
    /** As wide as the side panel, so a vertical scroll bar never pushes the controls out of view. */
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }

    private static javax.swing.JSlider slider() {
        javax.swing.JSlider sl = new javax.swing.JSlider(0, 100, 40);
        sl.setMajorTickSpacing(25);
        sl.setPaintTicks(true);
        java.util.Hashtable<Integer, JLabel> lab = new java.util.Hashtable<>();
        for (int i = 0; i <= 100; i += 50) {
            JLabel l = new JLabel(i + "%");
            l.setFont(l.getFont().deriveFont(10f));
            lab.put(i, l);
        }
        sl.setLabelTable(lab);
        sl.setPaintLabels(true);
        return sl;
    }

    /** Opens the shading section, for Format › Shading opacity. */
    void openShading() {
        shadingOpen = true;
        showShading();
        javax.swing.SwingUtilities.invokeLater(() -> shadePanel.scrollRectToVisible(new java.awt.Rectangle(0, 0, 10, shadePanel.getHeight())));
    }

    private void showShading() {
        shadePanel.setVisible(shadingOpen);
        shadeToggle.setText((shadingOpen ? "\u25BE" : "\u25B8") + "  Shading opacity and colour");
        revalidate();
        repaint();
    }

    private void buildShading() {
        shadeToggle.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
        shadeToggle.setFont(shadeToggle.getFont().deriveFont(Font.BOLD));
        shadeToggle.setToolTipText("Show or hide the shading sliders");
        shadeToggle.addActionListener(e -> {
            shadingOpen = !shadingOpen;
            showShading();
            if (shadingOpen) javax.swing.SwingUtilities.invokeLater(() ->
                    shadePanel.scrollRectToVisible(new java.awt.Rectangle(0, 0, 10, shadePanel.getHeight())));
        });
        shadePanel.setBorder(BorderFactory.createEmptyBorder(2, 4, 4, 0));
        int[] r = {0};
        java.util.function.Consumer<JComponent> line = c -> {
            GridBagConstraints a = new GridBagConstraints();
            a.gridx = 0;
            a.gridy = r[0]++;
            a.fill = GridBagConstraints.HORIZONTAL;
            a.weightx = 1;
            a.insets = new Insets(1, 0, 1, 0);
            shadePanel.add(c, a);
        };
        java.util.function.Function<String, JLabel> head = t -> {
            JLabel l = new JLabel(t);
            l.setFont(l.getFont().deriveFont(Font.BOLD, 11.5f));
            l.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
            return l;
        };
        line.accept(head.apply("Selected shaded clade"));
        selName.setFont(selName.getFont().deriveFont(Font.PLAIN, 11f));
        line.accept(selName);
        JLabel o1 = new JLabel("Opacity");
        line.accept(o1);
        line.accept(selOp);
        line.accept(selFade);
        JPanel pal = new JPanel(new GridLayout(2, 6, 2, 2));
        for (int i = 0; i < 12 && i < Settings.PALETTE.length; i++) {
            Color c = Settings.PALETTE[i];
            JButton b = new JButton(Form.swatch(c));
            b.setMargin(new Insets(1, 1, 1, 1));
            b.setToolTipText(Settings.hex(c));
            b.addActionListener(e -> setShadeColour(c));
            pal.add(b);
            selOnly.add(b);
        }
        line.accept(pal);
        line.accept(selColour);
        selOnly.addAll(List.of(o1, selOp, selFade, selColour));
        JLabel h2 = head.apply("Every shaded clade");
        line.accept(h2);
        JLabel o2 = new JLabel("Opacity");
        line.accept(o2);
        line.accept(allOp);
        line.accept(allFade);
        allOnly.addAll(List.of(h2, o2, allOp, allFade));
        line.accept(head.apply("Group bands"));
        line.accept(grpOn);
        line.accept(new JLabel("Opacity at the tree"));
        line.accept(grpStart);
        line.accept(new JLabel("Opacity at the connectors"));
        line.accept(grpEnd);

        selOp.addChangeListener(e -> {
            Settings.Annotation a = host.selectedShade();
            if (loading || a == null) return;
            a.opacity = selOp.getValue() / 100.0;
            host.shadingChanged(selOp.getValueIsAdjusting());
        });
        selFade.addActionListener(e -> {
            Settings.Annotation a = host.selectedShade();
            if (loading || a == null) return;
            a.fade = selFade.isSelected();
            host.shadingChanged(false);
        });
        selColour.addActionListener(e -> {
            Settings.Annotation a = host.selectedShade();
            if (a == null) return;
            Color c = JColorChooser.showDialog(this, "Shading colour", a.colour);
            if (c != null) setShadeColour(c);
        });
        allOp.addChangeListener(e -> {
            if (loading) return;
            for (Settings.Annotation a : shades()) a.opacity = allOp.getValue() / 100.0;
            host.shadingChanged(allOp.getValueIsAdjusting());
        });
        allFade.addActionListener(e -> {
            if (loading) return;
            for (Settings.Annotation a : shades()) a.fade = allFade.isSelected();
            host.shadingChanged(false);
        });
        grpOn.addActionListener(e -> {
            if (loading) return;
            host.settings().shading = grpOn.isSelected();
            host.shadingChanged(false);
        });
        grpStart.addChangeListener(e -> {
            if (loading) return;
            host.settings().shadeAlphaStart = grpStart.getValue() / 100.0;
            host.shadingChanged(grpStart.getValueIsAdjusting());
        });
        grpEnd.addChangeListener(e -> {
            if (loading) return;
            host.settings().shadeAlphaEnd = grpEnd.getValue() / 100.0;
            host.shadingChanged(grpEnd.getValueIsAdjusting());
        });
        showShading();
    }

    private void setShadeColour(Color c) {
        Settings.Annotation a = host.selectedShade();
        if (a == null) return;
        a.colour = c;
        host.shadingChanged(false);
    }

    private List<Settings.Annotation> shades() {
        List<Settings.Annotation> l = new ArrayList<>();
        for (Settings.Annotation a : host.settings().annotations) if (a.type == Settings.AnnType.CLADE_SHADE) l.add(a);
        return l;
    }

    /** Loads the shading sliders from the settings and the selection. */
    private void refreshShading() {
        Settings s = host.settings();
        Settings.Annotation sel = host.selectedShade();
        for (JComponent c : selOnly) c.setEnabled(sel != null);
        if (sel != null) {
            selName.setText("<html><body style='width:200px'>" + (sel.legend.isBlank() ? "Shaded clade in tree " + Settings.LETTERS.charAt(sel.tree)
                    : esc(Taxa.plain(sel.legend))) + "</body></html>");
            double[] al = sel.shadeAlpha(s);
            selOp.setValue((int) Math.round(al[0] * 100));
            selFade.setSelected(sel.fade);
        } else selName.setText("<html><body style='width:200px;color:#777'>Click a shaded clade or one of its tips</body></html>");
        List<Settings.Annotation> all = shades();
        for (JComponent c : allOnly) c.setEnabled(!all.isEmpty());
        if (!all.isEmpty()) {
            allOp.setValue((int) Math.round(all.get(0).shadeAlpha(s)[0] * 100));
            allFade.setSelected(all.get(0).fade);
        }
        grpOn.setSelected(s.shading);
        grpStart.setValue((int) Math.round(s.shadeAlphaStart * 100));
        grpEnd.setValue((int) Math.round(s.shadeAlphaEnd * 100));
    }

    private static double num(JSpinner s) {
        return ((Number) s.getValue()).doubleValue();
    }

    private static Boolean tri(JComboBox<String> c) {
        return c.getSelectedIndex() == 0 ? null : c.getSelectedIndex() == 1;
    }

    private void add(JPanel g, int[] row, String label, JComponent c, List<JComponent> kind) {
        GridBagConstraints a = new GridBagConstraints();
        a.gridx = 0;
        a.gridy = row[0];
        a.anchor = GridBagConstraints.WEST;
        a.insets = new Insets(2, 0, 2, 6);
        JLabel l = new JLabel(label);
        g.add(l, a);
        GridBagConstraints b = new GridBagConstraints();
        b.gridx = 1;
        b.gridy = row[0]++;
        b.fill = GridBagConstraints.HORIZONTAL;
        b.weightx = 1;
        b.insets = new Insets(2, 0, 2, 0);
        c.setPreferredSize(new Dimension(150, c.getPreferredSize().height));
        g.add(c, b);
        if (kind != null) {
            kind.add(c);
            kind.add(l);
        }
    }

    private void full(JPanel g, int[] row, JComponent c) {
        GridBagConstraints a = new GridBagConstraints();
        a.gridx = 0;
        a.gridy = row[0]++;
        a.gridwidth = 2;
        a.fill = GridBagConstraints.HORIZONTAL;
        a.insets = new Insets(3, 0, 3, 0);
        g.add(c, a);
    }

    /** The style key that the current scope edits for a pick. */
    String key(Renderer.Pick p) {
        Scope sc = (Scope) scope.getSelectedItem();
        int tree = p.part() == Style.Part.LEGEND ? -1 : p.tree();
        return switch (sc == null ? Scope.THIS : sc) {
            case THIS -> Style.key(p.part(), tree, p.id());
            case ELEMENT_ALL -> Style.key(p.part(), -1, p.id());
            case KIND_TREE -> Style.key(p.part(), tree, null);
            case KIND_ALL -> Style.key(p.part(), -1, null);
        };
    }

    private Style current() {
        List<Renderer.Pick> sel = host.selection();
        return sel.isEmpty() ? null : host.settings().styles.get(key(sel.get(0)));
    }

    private void set(Consumer<Style> change) {
        if (loading) return;
        List<Renderer.Pick> sel = host.selection();
        if (sel.isEmpty()) return;
        for (Renderer.Pick p : sel) {
            String k = key(p);
            Style st = host.settings().styles.computeIfAbsent(k, z -> new Style());
            change.accept(st);
            if (st.isEmpty()) host.settings().styles.remove(k);
        }
        host.formatted();
    }

    /** Loads the controls from the selection. */
    void refresh() {
        loading = true;
        try {
            List<Renderer.Pick> sel = host.selection();
            boolean any = !sel.isEmpty();
            for (JComponent c : new JComponent[]{scope, text, font, size, bold, italic, colour, width, dashed, clade, hidden, reset, delete, group, shade})
                c.setEnabled(any);
            refreshShading();
            if (!any) {
                what.setText("Click any part of the figure");
                text.setText("");
                return;
            }
            Renderer.Pick p = sel.get(0);
            Set<Style.Part> parts = EnumSet.noneOf(Style.Part.class);
            for (Renderer.Pick q : sel) parts.add(q.part());
            what.setText("<html><body style='width:200px'>" + (sel.size() == 1 ? esc(p.what()) : sel.size() + " elements selected") + "</body></html>");
            boolean txt = parts.stream().anyMatch(TEXT::contains), line = parts.stream().anyMatch(LINE::contains);
            boolean sized = txt || parts.stream().anyMatch(SIZED::contains);
            for (JComponent c : textOnly) c.setEnabled(txt);
            for (JComponent c : lineOnly) c.setEnabled(line);
            size.setEnabled(sized);
            clade.setEnabled(parts.contains(Style.Part.BRANCH));
            shade.setEnabled(p.node() != null && (parts.contains(Style.Part.BRANCH) || parts.contains(Style.Part.NODE) || parts.contains(Style.Part.TIP)));
            group.setEnabled(p.ref() instanceof Taxa.Info || p.ref() instanceof Settings.GroupStyle || p.part() == Style.Part.LINK);
            text.setEnabled(sel.size() == 1 && TEXT.contains(p.part()) && scope.getSelectedItem() == Scope.THIS);
            text.setText(TEXT.contains(p.part()) ? host.textOf(p) : "");
            Style st = host.settings().styles.get(key(p));
            if (st == null) st = new Style();
            font.setSelectedItem(st.font == null ? "Default" : st.font);
            if (st.font != null && !st.font.equals(font.getSelectedItem())) font.setSelectedIndex(0);
            size.setValue(Double.isNaN(st.size) ? 0.0 : st.size);
            bold.setSelectedIndex(st.bold == null ? 0 : st.bold ? 1 : 2);
            italic.setSelectedIndex(st.italic == null ? 0 : st.italic ? 1 : 2);
            colour.setText(st.colour == null ? "Default" : Settings.hex(st.colour));
            colour.setIcon(st.colour == null ? null : Form.swatch(st.colour));
            width.setValue(Double.isNaN(st.width) ? 0.0 : st.width);
            dashed.setSelected(Boolean.TRUE.equals(st.dashed));
            clade.setSelected(st.clade);
            hidden.setSelected(st.hidden);
            delete.setText(deletes(p) ? "Delete" : "Hide");
        } finally {
            loading = false;
        }
    }

    static boolean deletes(Renderer.Pick p) {
        return switch (p.part()) {
            case TIP, DOT, BRANCH, NODE, ANNOTATION, FREE -> true;
            default -> false;
        };
    }

    private static String esc(String t) {
        return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    void focusText() {
        if (text.isEnabled()) {
            text.requestFocusInWindow();
            text.selectAll();
        }
    }

    JPanel bar() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT));
        p.add(new JLabel("Format"));
        return p;
    }
}
