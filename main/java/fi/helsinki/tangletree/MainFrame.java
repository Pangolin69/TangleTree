package fi.helsinki.tangletree;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultCellEditor;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToolBar;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/** The TangleTree desktop window. */
final class MainFrame extends JFrame {
    private static final Preferences PREFS = Preferences.userNodeForPackage(MainFrame.class);

    Settings s = new Settings();
    Session ses = new Session(s);
    private Path projectPath;
    private final CanvasPanel canvas = new CanvasPanel();
    private Inspector inspector;
    private final JLabel status = new JLabel(" ");
    private final JLabel crossLabel = new JLabel(" ");
    private final JLabel zoomLabel = new JLabel("100%");
    private final List<Form> forms = new ArrayList<>();
    private final TaxaModel taxaModel = new TaxaModel();
    private final GroupModel groupModel = new GroupModel();
    private final AnnModel annModel = new AnnModel();
    private final History history = new History();
    private final JTextField search = new JTextField(14);
    private Set<String> hover = Set.of();
    private JMenuItem undoItem, redoItem;
    private JButton undoButton, redoButton;
    private JTabbedPane tabs;
    private boolean restoring;

    static void launch(String project) {
        SwingUtilities.invokeLater(() -> {
            try {
                String sys = UIManager.getSystemLookAndFeelClassName();
                if (sys.contains("Metal") || sys.contains("GTK")) {
                    for (UIManager.LookAndFeelInfo i : UIManager.getInstalledLookAndFeels())
                        if (i.getName().equals("Nimbus")) sys = i.getClassName();
                }
                UIManager.setLookAndFeel(sys);
            } catch (Exception ignored) {
                // default look and feel
            }
            MainFrame f = new MainFrame();
            f.setVisible(true);
            if (project == null && System.getProperty("tangletree.demo") == null) f.offerRecovery();
            f.startAutosave();
            String demo = System.getProperty("tangletree.demo");
            if (project != null) f.openProject(Path.of(project));
            else if (demo != null && demo.length() > 1) f.loadExample(demo);
            else if (demo != null) f.loadDemo(demo.equals("3"));
            String shot = System.getProperty("tangletree.screenshot");
            String click = System.getProperty("tangletree.screenshot.click");
            if (shot != null && click != null) {
                // for the manual's screenshots: click the canvas at x,y (window pixels), optionally with the right button
                Timer c = new Timer(2000, e -> f.simulateClick(click));
                c.setRepeats(false);
                c.start();
            }
            if (shot != null) {
                Timer t = new Timer(3000, e -> {
                    try {
                        BufferedImage img = new BufferedImage(f.getWidth(), f.getHeight(), BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = img.createGraphics();
                        f.paint(g);
                        g.dispose();
                        ImageIO.write(img, "png", new File(shot));
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    System.exit(0);
                });
                t.setRepeats(false);
                t.start();
            }
        });
    }

    private void simulateClick(String spec) {
        String[] p = spec.split(",");
        java.awt.Point at = SwingUtilities.convertPoint(this, Integer.parseInt(p[0].strip()), Integer.parseInt(p[1].strip()), canvas);
        boolean right = p.length > 2 && p[2].strip().equals("right");
        MouseEvent e = new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), right ? InputEvent.BUTTON3_DOWN_MASK : InputEvent.BUTTON1_DOWN_MASK,
                at.x, at.y, 1, right, right ? MouseEvent.BUTTON3 : MouseEvent.BUTTON1);
        picked(canvas.pickAt(at.x, at.y), e);
    }

    MainFrame() {
        super(TangleTree.NAME);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        List<java.awt.Image> icons = new ArrayList<>();
        for (int sz : new int[]{16, 32, 48, 64, 128, 256}) icons.add(Logo.image(sz));
        setIconImages(icons);
        try {
            if (java.awt.Taskbar.isTaskbarSupported() && java.awt.Taskbar.getTaskbar().isSupported(java.awt.Taskbar.Feature.ICON_IMAGE))
                java.awt.Taskbar.getTaskbar().setIconImage(Logo.image(512));
        } catch (Exception ignored) {
            // no taskbar icon support
        }

        tabs = new JTabbedPane();
        tabs.addTab("Trees", treesTab());
        tabs.addTab("Taxa", taxaTab());
        tabs.addTab("Groups", groupsTab());
        tabs.addTab("Layout", scroll(layoutForm()));
        tabs.addTab("Connectors", scroll(connectorForm()));
        tabs.addTab("Untangle", scroll(untangleForm()));
        tabs.addTab("Annotations", annotationsTab());
        tabs.addTab("Compare", scroll(compareForm()));
        tabs.addTab("Legend & export", scroll(legendForm()));
        tabs.setPreferredSize(new Dimension(390, 600));

        JScrollPane cs = new JScrollPane(canvas);
        cs.getVerticalScrollBar().setUnitIncrement(16);
        cs.getViewport().addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (canvas.fit) canvas.fitWidth();
            }
        });
        canvas.onPick = this::picked;
        canvas.onEdit = this::editTextDialog;
        canvas.onDelete = this::deleteSelection;
        canvas.onDrop = this::dropped;
        canvas.onEscape = () -> {
            canvas.selection.clear();
            select(null, -1);
        };
        inspector = new Inspector(new Inspector.Host() {
            @Override public Settings settings() { return s; }
            @Override public List<Renderer.Pick> selection() { return canvas.selectedPicks(); }
            @Override public void formatted() { apply(0); }
            @Override public void deleteSelection() { MainFrame.this.deleteSelection(); }
            @Override public String textOf(Renderer.Pick p) { return MainFrame.this.textOf(p); }
            @Override public void setText(Renderer.Pick p, String t) { MainFrame.this.setText(p, t); }
            @Override public void groupColour(Renderer.Pick p) { MainFrame.this.groupColour(p); }
            @Override public void shadeClade() { MainFrame.this.shadeSelected(); }
            @Override public Settings.Annotation selectedShade() { return MainFrame.this.selectedShade(); }
            @Override public void shadingChanged(boolean dragging) {
                if (dragging) render();
                else {
                    refreshForms();
                    apply(0);
                }
            }
        });
        canvas.onHover = h -> {
            Set<String> k = Set.of();
            if (h != null && h.node().isLeaf() && search.getText().isBlank()) {
                Taxa.Info in = ses.info.get(h.node());
                if (in != null) k = new HashSet<>(in.match);
            }
            if (!k.equals(hover)) {
                hover = k;
                render();
            }
        };
        canvas.onZoom = () -> zoomLabel.setText(Math.round(canvas.zoom * 100 / 1.333) + "%");
        JPanel right = new JPanel(new BorderLayout());
        right.add(toolbar(), BorderLayout.NORTH);
        right.add(cs, BorderLayout.CENTER);
        JScrollPane is = scroll(inspector);
        is.setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, new Color(0xCCCCCC)));
        right.add(is, BorderLayout.EAST);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tabs, right);
        split.setDividerLocation(400);
        split.setResizeWeight(0);

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        statusBar.add(status, BorderLayout.CENTER);
        statusBar.add(crossLabel, BorderLayout.EAST);

        getContentPane().add(new Header(), BorderLayout.NORTH);
        getContentPane().add(split, BorderLayout.CENTER);
        getContentPane().add(statusBar, BorderLayout.SOUTH);
        setJMenuBar(menus());
        setTransferHandler(new DropHandler());
        setSize(1440, 900);
        setLocationRelativeTo(null);
        render();
        history.record(ses, "Start");
        updateUndo();
        status.setText("Open trees with File › Open tree, drop tree files on the window, or try Help › Load demo.");
    }

    private static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    private Settings.TreeSettings ts(int i) {
        return s.trees[i];
    }

    // ------------------------------------------------------------------ header

    private final class Header extends JPanel {
        Header() {
            super(new FlowLayout(FlowLayout.LEFT, 10, 6));
            JLabel logo = new JLabel(new ImageIcon(Logo.image(44)));
            JLabel name = new JLabel(TangleTree.NAME);
            name.setFont(name.getFont().deriveFont(Font.BOLD, 21f));
            name.setForeground(Color.WHITE);
            JLabel sub = new JLabel("tanglegrams of two to six phylogenetic trees   ·   v" + TangleTree.VERSION);
            sub.setForeground(new Color(0xB8CAD6));
            JPanel txt = new JPanel();
            txt.setOpaque(false);
            txt.setLayout(new BoxLayout(txt, BoxLayout.Y_AXIS));
            txt.add(name);
            txt.add(sub);
            add(logo);
            add(txt);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g;
            g2.setPaint(new GradientPaint(0, 0, new Color(0x173244), getWidth(), 0, new Color(0x24536B)));
            g2.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    private JButton tool(Icons.Kind k, String tip, Runnable r) {
        JButton b = new JButton(Icons.of(k));
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new java.awt.Insets(2, 3, 2, 3));
        b.addActionListener(e -> r.run());
        return b;
    }

    private JToolBar toolbar() {
        JToolBar tb = new JToolBar();
        tb.setFloatable(false);
        String m = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() == InputEvent.META_DOWN_MASK ? "\u2318" : "Ctrl+";
        String alt = m.equals("\u2318") ? "\u2325" : "Alt+";
        undoButton = tool(Icons.Kind.UNDO, "Undo (" + m + "Z)", () -> undo(false));
        redoButton = tool(Icons.Kind.REDO, "Redo (" + m + "Shift+Z)", () -> undo(true));
        tb.add(undoButton);
        tb.add(redoButton);
        tb.addSeparator();
        tb.add(tool(Icons.Kind.UNTANGLE, "Untangle: reorder tips to cut crossings (" + m + "U)", this::untangleNow));
        tb.addSeparator();
        tb.add(tool(Icons.Kind.ZOOM_OUT, "Zoom out (" + m + "\u2212)", () -> canvas.setZoom(canvas.zoom / 1.25)));
        tb.add(zoomLabel);
        tb.add(tool(Icons.Kind.ZOOM_IN, "Zoom in (" + m + "+)", () -> canvas.setZoom(canvas.zoom * 1.25)));
        tb.add(tool(Icons.Kind.FIT, "Fit the figure to the window (" + m + "0)", this::fitView));
        tb.addSeparator();
        tb.add(tool(Icons.Kind.ROTATE, "Rotate the selected clade (R)", this::rotateSelected));
        tb.add(tool(Icons.Kind.LADDERIZE, "Ladderize the selected clade (L)", this::ladderizeSelected));
        tb.add(tool(Icons.Kind.FLIP, "Flip the selected tree upside down, or every tree (F)", this::flipTrees));
        tb.add(tool(Icons.Kind.ROOT, "Root on the selected branch or tip (O)", this::rootSelected));
        tb.add(tool(Icons.Kind.COLLAPSE, "Collapse the selected branch (C)", this::collapseSelected));
        tb.add(tool(Icons.Kind.DELETE, "Delete or hide the selection (Delete)", this::deleteSelection));
        tb.addSeparator();
        tb.add(tool(Icons.Kind.SHADE, "Shade the selected clade (S)", this::shadeSelected));
        tb.add(tool(Icons.Kind.PHYLOGRAM, "Switch between phylogram and cladogram (P)", this::togglePhylogram));
        tb.addSeparator();
        tb.add(tool(Icons.Kind.NARROWER, "Narrower trees (" + alt + "\u2190)", () -> resizeTrees(1 / 1.15)));
        tb.add(tool(Icons.Kind.WIDER, "Wider trees (" + alt + "\u2192)", () -> resizeTrees(1.15)));
        tb.add(tool(Icons.Kind.SHORTER, "Shorter rows (" + alt + "\u2193)", () -> resizeRows(1 / 1.1)));
        tb.add(tool(Icons.Kind.TALLER, "Taller rows (" + alt + "\u2191)", () -> resizeRows(1.1)));
        tb.addSeparator();
        tb.add(tool(Icons.Kind.EXPORT, "Export the figure (" + m + "E)", this::exportFigure));
        tb.addSeparator();
        tb.add(new JLabel(" Find "));
        search.setMaximumSize(new Dimension(180, 28));
        search.setToolTipText("Highlight taxa whose names contain this text in every tree (hovering a tip does the same)");
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { render(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { render(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { render(); }
        });
        tb.add(search);
        tb.add(Box.createHorizontalGlue());
        return tb;
    }

    private void fitView() {
        canvas.fit = true;
        canvas.fitWidth();
    }

    // ------------------------------------------------------------------ tabs

    private JComponent treesTab() {
        JTabbedPane sub = new JTabbedPane();
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            final int k = i;
            Form f = new Form(this::apply);
            forms.add(f);
            f.section("Tree " + Settings.LETTERS.charAt(k) + (k == 0 ? " (left)" : " (to the right of " + Settings.LETTERS.charAt(k - 1) + ")"));
            f.file("Tree file", () -> ts(k).path, p -> loadTree(k, p), 2, "Newick or NEXUS. The first tree is used unless set below.");
            f.number("Tree number in file", 1, 100000, 1, () -> ts(k).treeIndexInFile, v -> {
                ts(k).treeIndexInFile = (int) v;
                if (!ts(k).path.isBlank()) loadTree(k, ts(k).path);
            }, 2, null);
            f.text("Title", () -> ts(k).title, v -> ts(k).title = v, 0, null);
            f.check("Automatic subtitle", () -> ts(k).autoSubtitle, v -> ts(k).autoSubtitle = v, 0,
                    "Writes 'branches with <support> < <threshold> collapsed' when collapsing is on");
            f.text("Subtitle", () -> ts(k).subtitle, v -> ts(k).subtitle = v, 0, "Used when the automatic subtitle is off");
            f.section("Support");
            f.text("Support name", () -> ts(k).supportName, v -> ts(k).supportName = v, 0, "Shown in the legend and methods. Leave blank to name it from the data: UFBoot or SH-aLRT for IQ-TREE a/b labels, LPP for ASTRAL, PP for posteriors and values up to 1, BS for values up to 100");
            f.combo("Value in node labels", Settings.SupportComponent.values(), () -> ts(k).supportComponent, v -> ts(k).supportComponent = v, 1,
                    "IQ-TREE writes SH-aLRT/UFBoot; the last value is UFBoot");
            f.number("Weak threshold", 0, 1000, 0.01, () -> ts(k).weak, v -> ts(k).weak = v, 1, "Open dots from here; branches below it collapse when collapsing is on");
            f.number("Strong threshold", 0, 1000, 0.01, () -> ts(k).strong, v -> ts(k).strong = v, 0, "Filled dots from here");
            f.check("Collapse branches below the weak threshold", () -> ts(k).collapse, v -> ts(k).collapse = v, 1, null);
            f.combo("Show support as", Settings.SupportDisplay.values(), () -> ts(k).supportDisplay, v -> ts(k).supportDisplay = v, 0, null);
            f.text("Support from comment key", () -> ts(k).supportKey, v -> ts(k).supportKey = v, 1,
                    "Read support from [&key=value] comments instead of node labels. Left blank, numbers in the labels are used, else pp1 (ASTRAL), posterior (BEAST), prob (MrBayes), PP, support or bootstrap");
            f.file("ILS test table", () -> ts(k).ilsFile, v -> ts(k).ilsFile = v, 1,
                    "Branchwise ILS test results for this tree (e.g. TreesPy Table S5): taxa column, frequency columns (%), optional Status and Flag");
            f.section("Rooting and pruning");
            f.text("Outgroup taxa", () -> ts(k).outgroup, v -> ts(k).outgroup = v, 1,
                    "Tip labels or display names separated by ';'. Support stays with its split when rerooting.");
            f.text("Prune taxa", () -> ts(k).prune, v -> ts(k).prune = v, 1, "Tip labels or display names separated by ';'");
            f.check("Use FigTree colours in the file", () -> ts(k).figTreeColours, v -> ts(k).figTreeColours = v, 0,
                    "Branch and label colours saved by FigTree as [&!color=...] comments");
            JButton restore = new JButton("Restore deleted nodes");
            restore.setToolTipText("Brings back internal nodes deleted by clicking (pruned tips are listed above)");
            restore.addActionListener(e -> {
                ts(k).collapseClades = "";
                apply(1);
            });
            f.buttons(restore);
            f.section("Drawing");
            f.check("Use branch lengths (phylogram)", () -> ts(k).phylogram, v -> ts(k).phylogram = v, 0, "Off: cladogram with aligned tips, as in Fig. 7");
            f.number("Tree width (mm)", 5, 300, 0.5, () -> ts(k).treeWidthMm, v -> ts(k).treeWidthMm = v, 0, null);
            f.check("Scale bar or time axis", () -> ts(k).scaleBar, v -> ts(k).scaleBar = v, 0, "Drawn for phylograms and dated trees");
            f.check("Show data columns beside this tree", () -> ts(k).showData, v -> ts(k).showData = v, 0, "Columns are chosen in the Taxa tab");
            f.section("Dated trees");
            f.check("Draw on a time axis", () -> ts(k).timeTree, v -> ts(k).timeTree = v, 0,
                    "Node ages from the height annotation (BEAST) or from branch lengths");
            f.text("Time unit", () -> ts(k).timeUnit, v -> ts(k).timeUnit = v, 0, null);
            f.text("Height key", () -> ts(k).heightKey, v -> ts(k).heightKey = v, 0, null);
            f.text("Age interval key", () -> ts(k).hpdKey, v -> ts(k).hpdKey = v, 0, "e.g. height_95%_HPD from TreeAnnotator");
            f.check("Show age intervals as bars", () -> ts(k).showHpd, v -> ts(k).showHpd = v, 0, null);
            f.section("Large trees");
            f.check("Collapse single-group clades into triangles", () -> ts(k).wedges, v -> ts(k).wedges = v, 1,
                    "Clades whose tips all belong to one group are drawn as one triangle; their connectors are bundled");
            f.number("Smallest clade to collapse (tips)", 2, 10000, 1, () -> ts(k).wedgeMinTips, v -> ts(k).wedgeMinTips = (int) v, 1, null);
            f.number("Triangle height (rows)", 1, 20, 0.5, () -> ts(k).wedgeRows, v -> ts(k).wedgeRows = v, 0, null);
            JButton rm = new JButton("Remove tree " + Settings.LETTERS.charAt(k));
            rm.addActionListener(e -> {
                ses.unload(k);
                refreshForms();
                apply(2);
            });
            f.buttons(rm);
            f.filler();
            sub.addTab(Settings.LETTERS.charAt(i) + "", scroll(f));
        }
        JPanel p = new JPanel(new BorderLayout());
        JPanel btn = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        JButton left = new JButton("Move this tree left"), rightB = new JButton("Move this tree right");
        left.setToolTipText("Swap the tree of the open tab (A to F below) with the one to its left");
        rightB.setToolTipText("Swap the tree of the open tab (A to F below) with the one to its right");
        left.addActionListener(e -> {
            int i = sub.getSelectedIndex();
            if (i > 0) {
                swap(i - 1, i);
                sub.setSelectedIndex(i - 1);
            }
        });
        rightB.addActionListener(e -> {
            int i = sub.getSelectedIndex();
            if (i + 1 < Settings.MAX_TREES) {
                swap(i, i + 1);
                sub.setSelectedIndex(i + 1);
            }
        });
        Runnable ends = () -> {
            left.setEnabled(sub.getSelectedIndex() > 0);
            rightB.setEnabled(sub.getSelectedIndex() + 1 < Settings.MAX_TREES);
        };
        sub.addChangeListener(e -> ends.run());
        ends.run();
        btn.add(left);
        btn.add(rightB);
        p.add(btn, BorderLayout.NORTH);
        p.add(sub, BorderLayout.CENTER);
        return p;
    }

    private JComponent taxaTab() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Names and groups");
        f.file("Mapping table", () -> s.mappingFile, v -> s.mappingFile = v, 1,
                "Tab, comma or semicolon separated with a header: label, display, group, highlight");
        f.text("Label regex", () -> s.labelRegex, v -> s.labelRegex = v, 1, "Java regex matched against whole raw labels, e.g. \\d+_S_(\\w{3})_(.+)_S\\d+");
        f.text("Display template", () -> s.displayTemplate, v -> s.displayTemplate = v, 1, "e.g. $2");
        f.text("Group template", () -> s.groupTemplate, v -> s.groupTemplate = v, 1, "e.g. $1");
        f.check("Underscores to spaces", () -> s.underscoresToSpaces, v -> s.underscoresToSpaces = v, 1, null);
        f.check("Species names in italics", () -> s.italicBinomials, v -> s.italicBinomials = v, 1,
                "Genus and species (and subsp., var. or f. epithets) are set in italics, e.g. Solanum commersonii PI243503; names from a mapping table keep their own markup");
        f.text("Replacements", () -> s.replacements, v -> s.replacements = v, 1, "old=new pairs separated by ';', e.g. Brucher=Brücher");
        f.check("Italic tip labels", () -> s.italicLabels, v -> s.italicLabels = v, 0, null);
        f.check("Italicise a leading binomial (Genus species)", () -> s.autoItalic, v -> s.autoItalic = v, 0,
                "Or write *italic* and **bold** in display names, e.g. *S. chacoense* Hawkes 3196");
        f.section("Data columns");
        f.text("Columns to show", () -> s.dataColumns, v -> s.dataColumns = v, 0,
                "Extra columns of the mapping table, separated by ';'. Add :heat for a colour scale, e.g. year:heat; ploidy");
        f.colour("Heat low", () -> s.dataLowColour, v -> s.dataLowColour = v, 0);
        f.colour("Heat high", () -> s.dataHighColour, v -> s.dataHighColour = v, 0);
        f.section("Matching across trees");
        f.combo("Match taxa by", Settings.MatchBy.values(), () -> s.matchBy, v -> s.matchBy = v, 2, null);
        f.file("Association table", () -> s.associationFile, v -> s.associationFile = v, 2,
                "Each row names tips to connect (e.g. parasite and host, accession and species); one tip may appear on many rows");
        f.check("Keep only taxa present in every tree", () -> s.keepSharedOnly, v -> s.keepSharedOnly = v, 2, null);
        f.check("Grey out taxa without a partner in a neighbouring tree", () -> s.greyUnmatched, v -> s.greyUnmatched = v, 0, null);
        f.colour("Colour of taxa without a partner", () -> s.unmatchedColour, v -> s.unmatchedColour = v, 0);

        JTable t = new JTable(taxaModel);
        t.setAutoCreateRowSorter(true);
        t.setFillsViewportHeight(true);
        t.getColumnModel().getColumn(0).setPreferredWidth(160);
        t.getColumnModel().getColumn(1).setPreferredWidth(140);
        for (int c = 4; c < 7; c++) t.getColumnModel().getColumn(c).setMaxWidth(26);
        JPanel p = new JPanel(new BorderLayout());
        p.add(f, BorderLayout.NORTH);
        p.add(new JScrollPane(t), BorderLayout.CENTER);
        return p;
    }

    private JComponent groupsTab() {
        JTable t = new JTable(groupModel);
        t.setRowHeight(22);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setDefaultRenderer(Color.class, new ColourRenderer());
        t.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int r = t.rowAtPoint(e.getPoint()), c = t.columnAtPoint(e.getPoint());
                if (r < 0 || (c != 2 && c != 3)) return;
                Settings.GroupStyle g = s.groups.get(r);
                Color cur = c == 2 ? g.colour : g.shade;
                Color n = JColorChooser.showDialog(MainFrame.this, "Colour for " + g.name, cur == null ? g.colour : cur);
                if (n == null) return;
                if (c == 2) g.colour = n;
                else g.shade = n;
                groupModel.fireTableRowsUpdated(r, r);
                changed();
            }
        });
        JButton up = new JButton("Up"), down = new JButton("Down"), noShade = new JButton("No shading"), reset = new JButton("Reset colours");
        up.addActionListener(e -> moveGroup(t, -1));
        down.addActionListener(e -> moveGroup(t, 1));
        noShade.addActionListener(e -> {
            int r = t.getSelectedRow();
            if (r < 0) return;
            s.groups.get(r).shade = null;
            groupModel.fireTableRowsUpdated(r, r);
            changed();
        });
        reset.addActionListener(e -> {
            for (int i = 0; i < s.groups.size(); i++) {
                Settings.GroupStyle g = s.groups.get(i);
                g.colour = Settings.PALETTE[i % Settings.PALETTE.length];
                g.shade = g.colour;
            }
            groupModel.fireTableDataChanged();
            changed();
        });
        JPanel btn = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        btn.add(up);
        btn.add(down);
        btn.add(noShade);
        btn.add(reset);
        t.setToolTipText("Click a colour to change it; equal shades of neighbouring tips merge into one band; the order is the legend order");
        JPanel p = new JPanel(new BorderLayout());
        p.add(btn, BorderLayout.NORTH);
        p.add(new JScrollPane(t), BorderLayout.CENTER);
        return p;
    }

    private void moveGroup(JTable t, int d) {
        int r = t.getSelectedRow();
        int q = r + d;
        if (r < 0 || q < 0 || q >= s.groups.size()) return;
        java.util.Collections.swap(s.groups, r, q);
        groupModel.fireTableDataChanged();
        t.setRowSelectionInterval(q, q);
        changed();
    }

    private Form layoutForm() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Size");
        f.number("Figure width (mm, 0 = auto)", 0, 1000, 1, () -> s.figureWidthMm, v -> s.figureWidthMm = v, 0,
                "Connector space is adjusted to reach this width; 183 mm = 7.2 in double column");
        f.number("Connector width (mm, auto)", 5, 400, 1, () -> s.connectorWidthMm, v -> s.connectorWidthMm = v, 0, "Used when the figure width is 0");
        f.number("Row height (mm)", 1, 20, 0.1, () -> s.rowHeightMm, v -> s.rowHeightMm = v, 0, null);
        f.number("Margin (mm)", 0, 50, 0.5, () -> s.marginMm, v -> s.marginMm = v, 0, null);
        f.number("Tip to label gap (mm)", 0, 20, 0.1, () -> s.tipLabelGapMm, v -> s.tipLabelGapMm = v, 0, null);
        f.check("Middle tree faces left (three-way)", () -> s.middleFacesLeft, v -> s.middleFacesLeft = v, 0,
                "The middle tree's labels face tree A; dotted leaders pass through it to the tree C connectors");
        f.combo("Trees with fewer taxa", Settings.VAlign.values(), () -> s.shorterTrees, v -> s.shorterTrees = v, 0,
                "Placement of a tree with fewer rows than the tallest one, e.g. 30 nuclear tips against 54 plastome tips");
        f.section("Fonts (pt)");
        String[] fams = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        JComboBox<String> fc = f.combo("Font", fams, () -> s.fontFamily, v -> s.fontFamily = v, 0, null);
        fc.setMaximumRowCount(20);
        f.number("Tip labels", 3, 30, 0.5, () -> s.labelPt, v -> s.labelPt = v, 0, null);
        f.number("Titles", 3, 30, 0.5, () -> s.titlePt, v -> s.titlePt = v, 0, null);
        f.number("Subtitles", 3, 30, 0.5, () -> s.subtitlePt, v -> s.subtitlePt = v, 0, null);
        f.number("Legend", 3, 30, 0.5, () -> s.legendPt, v -> s.legendPt = v, 0, null);
        f.number("Annotations", 3, 30, 0.5, () -> s.annotationPt, v -> s.annotationPt = v, 0, null);
        f.section("Branches and dots");
        f.number("Branch width (pt)", 0.1, 10, 0.1, () -> s.branchWidthPt, v -> s.branchWidthPt = v, 0, null);
        f.colour("Branch colour", () -> s.inkColour, v -> s.inkColour = v, 0);
        f.colour("Label colour", () -> s.labelColour, v -> s.labelColour = v, 0);
        f.colour("Subtitle colour", () -> s.subtitleColour, v -> s.subtitleColour = v, 0);
        f.check("Coloured tip dots", () -> s.tipDots, v -> s.tipDots = v, 0, null);
        f.number("Tip dot size (pt)", 0.5, 20, 0.1, () -> s.tipDotPt, v -> s.tipDotPt = v, 0, null);
        f.number("Support dot size (pt)", 0.5, 20, 0.1, () -> s.supportDotPt, v -> s.supportDotPt = v, 0, null);
        f.check("Align tip labels (phylograms)", () -> s.alignLabels, v -> s.alignLabels = v, 0, null);
        f.number("Root stub (mm)", 0, 50, 0.5, () -> s.rootStubMm, v -> s.rootStubMm = v, 0, null);
        f.filler();
        return f;
    }

    private Form connectorForm() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Connectors");
        f.combo("Style", Settings.ConnectorStyle.values(), () -> s.connectorStyle, v -> s.connectorStyle = v, 0, null);
        f.number("Curvature", 0, 1, 0.05, () -> s.curvature, v -> s.curvature = v, 0, "0.5 gives the S-curves of Fig. 7");
        f.number("Width (pt)", 0.1, 10, 0.1, () -> s.connectorWidthPt, v -> s.connectorWidthPt = v, 0, null);
        f.number("Opacity", 0, 1, 0.05, () -> s.connectorAlpha, v -> s.connectorAlpha = v, 0, null);
        f.number("Highlighted width (pt)", 0.1, 10, 0.1, () -> s.highlightWidthPt, v -> s.highlightWidthPt = v, 0, null);
        f.number("Highlighted opacity", 0, 1, 0.05, () -> s.highlightAlpha, v -> s.highlightAlpha = v, 0, null);
        f.combo("Colour", Settings.ColourMode.values(), () -> s.connectorColourMode, v -> s.connectorColourMode = v, 0, null);
        f.colour("Single colour", () -> s.connectorColour, v -> s.connectorColour = v, 0);
        f.colour("Colour of taxa that keep their place", () -> s.staticColour, v -> s.staticColour = v, 0);
        f.number("Bundled line width growth", 0, 3, 0.1, () -> s.bundleScale, v -> s.bundleScale = v, 0,
                "Connectors carrying several taxa (triangles, many-to-many) widen with the square root of the count");
        f.check("Fade connectors that stay level", () -> s.dimStraight, v -> s.dimStraight = v, 0, "Puts the eye on taxa that move between trees");
        f.section("Leaders");
        f.check("Dotted leaders from labels", () -> s.leaders, v -> s.leaders = v, 0, null);
        f.check("Leaders through the middle tree", () -> s.throughLeaders, v -> s.throughLeaders = v, 0, null);
        f.check("Dotted (off = solid)", () -> s.leaderDotted, v -> s.leaderDotted = v, 0, null);
        f.number("Leader width (pt)", 0.1, 5, 0.1, () -> s.leaderWidthPt, v -> s.leaderWidthPt = v, 0, null);
        f.colour("Leader colour", () -> s.leaderColour, v -> s.leaderColour = v, 0);
        f.section("Group shading");
        f.check("Shade group blocks", () -> s.shading, v -> s.shading = v, 0, null);
        f.number("Opacity at tree", 0, 1, 0.01, () -> s.shadeAlphaStart, v -> s.shadeAlphaStart = v, 0, null);
        f.number("Opacity at connectors", 0, 1, 0.01, () -> s.shadeAlphaEnd, v -> s.shadeAlphaEnd = v, 0, null);
        f.number("Reach into tree (mm)", 0, 200, 0.5, () -> s.shadeIntoTreeMm, v -> s.shadeIntoTreeMm = v, 0, null);
        f.filler();
        return f;
    }

    private Form untangleForm() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Tip order");
        f.combo("Method", Settings.UntangleMethod.values(), () -> s.untangle, v -> s.untangle = v, 2, null);
        f.combo("Reference tree", Settings.letters(), () -> Settings.LETTERS.charAt(s.referenceTree) + "",
                v -> s.referenceTree = Settings.LETTERS.indexOf(v), 2, "Other trees are rotated to follow this one, outwards along the chain");
        f.file("Tip order file", () -> s.tipOrderFile, v -> s.tipOrderFile = v, 2,
                "One name per line, top to bottom, fixes the reference tree (e.g. the order drawn in another figure)");
        f.check("Ladderize the reference (no order file)", () -> s.ladderizeReference, v -> s.ladderizeReference = v, 2, null);
        f.check("Outgroup at the bottom", () -> s.outgroupLast, v -> s.outgroupLast = v, 2, null);
        f.combo("Goal", Settings.Objective.values(), () -> s.objective, v -> s.objective = v, 2,
                "Fewest crossings (exact per tree against fixed neighbours) or least taxon displacement");
        f.number("Rounds between trees", 1, 200, 1, () -> s.iterations, v -> s.iterations = (int) v, 2, null);
        f.number("Random restarts (all free)", 1, 1000, 1, () -> s.restarts, v -> s.restarts = (int) v, 2, null);
        f.number("Random seed", 0, 1000000, 1, () -> s.seed, v -> s.seed = (int) v, 2, "Same seed, same layout");
        JButton b = new JButton("Untangle now");
        b.addActionListener(e -> untangleNow());
        f.buttons(b);
        f.filler();
        return f;
    }

    private JComponent annotationsTab() {
        JTable t = new JTable(annModel);
        t.setRowHeight(22);
        t.setDefaultRenderer(Color.class, new ColourRenderer());
        t.getColumnModel().getColumn(0).setCellEditor(new DefaultCellEditor(new JComboBox<>(Settings.letters())));
        t.getColumnModel().getColumn(1).setCellEditor(new DefaultCellEditor(new JComboBox<>(Settings.AnnType.values())));
        t.getColumnModel().getColumn(0).setMaxWidth(40);
        t.getColumnModel().getColumn(2).setPreferredWidth(180);
        t.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int r = t.rowAtPoint(e.getPoint()), c = t.columnAtPoint(e.getPoint());
                if (r < 0 || c != 4) return;
                Settings.Annotation a = s.annotations.get(r);
                Color n = JColorChooser.showDialog(MainFrame.this, "Annotation colour", a.colour);
                if (n != null) {
                    a.colour = n;
                    annModel.fireTableRowsUpdated(r, r);
                    changed();
                }
            }
        });
        JButton add = new JButton("Add"), dup = new JButton("Duplicate"), del = new JButton("Remove");
        add.addActionListener(e -> {
            s.annotations.add(new Settings.Annotation());
            annModel.fireTableDataChanged();
        });
        dup.addActionListener(e -> {
            int r = t.getSelectedRow();
            if (r >= 0) {
                s.annotations.add(r + 1, s.annotations.get(r).copy());
                annModel.fireTableDataChanged();
                changed();
            }
        });
        del.addActionListener(e -> {
            int[] rows = t.getSelectedRows();
            for (int i = rows.length - 1; i >= 0; i--) s.annotations.remove(rows[i]);
            annModel.fireTableDataChanged();
            changed();
        });
        JPanel btn = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        btn.add(add);
        btn.add(dup);
        btn.add(del);
        t.setToolTipText("Taxa are tip labels or display names separated by ';'; entries with legend text appear in the legend");
        JPanel p = new JPanel(new BorderLayout());
        p.add(btn, BorderLayout.NORTH);
        p.add(new JScrollPane(t), BorderLayout.CENTER);
        return p;
    }

    private Form legendForm() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Titles");
        f.check("Show tree titles", () -> s.showTitles, v -> s.showTitles = v, 0, null);
        f.check("Show subtitles", () -> s.showSubtitles, v -> s.showSubtitles = v, 0, null);
        f.section("Legend");
        f.check("Show legend", () -> s.showLegend, v -> s.showLegend = v, 0, null);
        f.check("Italic group names", () -> s.legendGroupsItalic, v -> s.legendGroupsItalic = v, 0, null);
        f.check("Support dots in legend", () -> s.legendSupport, v -> s.legendSupport = v, 0, null);
        f.text("Filled dot text", () -> s.strongLegend, v -> s.strongLegend = v, 0, "Leave empty for automatic text");
        f.text("Open dot text", () -> s.weakLegend, v -> s.weakLegend = v, 0, "Leave empty for automatic text");
        f.section("Export");
        f.combo("Journal size", Preflight.PRESETS.toArray(new Preflight.Preset[0]), () -> Preflight.preset(s.journalPreset), v -> {
            Preflight.apply(s, v);
            refreshForms();
        }, 0, "Sets the figure width to the column width and the limits used by the check");
        f.number("Smallest text (pt)", 3, 14, 0.5, () -> s.minTextPt, v -> s.minTextPt = v, 0, "For the pre-export check");
        f.number("Thinnest line (pt)", 0.05, 2, 0.05, () -> s.minLinePt, v -> s.minLinePt = v, 0, "For the pre-export check");
        JButton chk = new JButton("Check the figure\u2026");
        chk.addActionListener(e -> preflightDialog());
        f.buttons(chk);
        f.number("Raster resolution (dpi)", 72, 2400, 50, () -> s.dpi, v -> s.dpi = (int) v, 0, "PNG and TIFF");
        f.check("Transparent background (PNG, SVG)", () -> s.transparentBackground, v -> s.transparentBackground = v, 0, null);
        f.check("SVG text as outlines", () -> s.svgTextAsPaths, v -> s.svgTextAsPaths = v, 0, "Off keeps editable text; PDF text is always outlined");
        JButton ex = new JButton("Export figure…"), et = new JButton("Export processed trees…");
        ex.addActionListener(e -> exportFigure());
        et.addActionListener(e -> exportTrees());
        f.buttons(ex, et);
        f.filler();
        return f;
    }

    private Form compareForm() {
        Form f = new Form(this::apply);
        forms.add(f);
        f.section("Conflict mapping");
        f.check("Colour branches by conflict", () -> s.conflictMap, v -> s.conflictMap = v, 1,
                "Branches missing from the compared tree are coloured: conflict supported in both trees, weak conflict, or not resolved there");
        f.combo("Compare with tree", Settings.letters(), () -> Settings.LETTERS.charAt(s.conflictReference) + "",
                v -> s.conflictReference = Settings.LETTERS.indexOf(v), 1, "That tree itself is compared with its neighbour");
        f.check("Mark branches not resolved in the compared tree", () -> s.showUnresolved, v -> s.showUnresolved = v, 0, null);
        f.colour("Supported conflict", () -> s.hardColour, v -> s.hardColour = v, 0);
        f.colour("Weak conflict", () -> s.softColour, v -> s.softColour = v, 0);
        f.colour("Not resolved", () -> s.unresolvedColour, v -> s.unresolvedColour = v, 0);
        f.number("Line width (pt)", 0.5, 10, 0.1, () -> s.conflictWidthPt, v -> s.conflictWidthPt = v, 0, null);
        f.section("ILS test results");
        f.check("Mark tested branches", () -> s.showIls, v -> s.showIls = v, 1, "Tables are chosen per tree in the Trees tab");
        f.check("Show values beside branches", () -> s.ilsShowValues, v -> s.ilsShowValues = v, 1, "\u2264 largest value for rare branches, \u2265 smallest for compatible ones");
        f.number("Rare when at most (% of trees)", 0, 100, 0.1, () -> s.ilsRareThreshold, v -> s.ilsRareThreshold = v, 1,
                "Used when the table has no Flag column");
        f.number("Decimals for rare (\u2264)", 0, 5, 1, () -> s.ilsRareDecimals, v -> s.ilsRareDecimals = (int) v, 1, null);
        f.number("Decimals for compatible (\u2265)", 0, 5, 1, () -> s.ilsCompatibleDecimals, v -> s.ilsCompatibleDecimals = (int) v, 1, null);
        f.colour("Rare under ILS", () -> s.ilsRareColour, v -> s.ilsRareColour = v, 1);
        f.colour("Compatible with ILS", () -> s.ilsCompatibleColour, v -> s.ilsCompatibleColour = v, 1);
        f.text("Legend for rare", () -> s.ilsRareLegend, v -> s.ilsRareLegend = v, 1, "Empty: rare under ILS (\u2264threshold% of simulated trees)");
        f.text("Legend for compatible", () -> s.ilsCompatibleLegend, v -> s.ilsCompatibleLegend = v, 1, "Empty: compatible with ILS");
        f.section("Cophylogeny tests");
        String[] sides = {"Left tree", "Right tree"};
        f.combo("Host tree, pair 1-2", sides, () -> s.cophyloHostLeft1 ? sides[0] : sides[1], v -> s.cophyloHostLeft1 = v.equals(sides[0]), 0,
                "The host (or species) tree; the other tree is the parasite (or gene) tree");
        f.combo("Host tree, pair 2-3", sides, () -> s.cophyloHostLeft2 ? sides[0] : sides[1], v -> s.cophyloHostLeft2 = v.equals(sides[0]), 0, null);
        f.check("ParaFit", () -> s.runParaFit, v -> s.runParaFit = v, 0, "Legendre et al. (2002), as ape::parafit, with link tests");
        f.check("PACo", () -> s.runPaco, v -> s.runPaco = v, 0, "Balbuena et al. (2013), as the paco package, with jackknifed link residuals");
        f.check("Event-based reconciliation", () -> s.runReconciliation, v -> s.runReconciliation = v, 0,
                "Most parsimonious cospeciation, duplication, host switch and loss events (Bansal et al. 2012 algorithm, as in eMPRess)");
        f.combo("Distances", Cophylo.Distances.values(), () -> s.cophyloDistances, v -> s.cophyloDistances = v, 0, "Patristic distances among linked tips");
        f.combo("Correction for negative eigenvalues", Linalg.Correction.values(), () -> s.cophyloCorrection, v -> s.cophyloCorrection = v, 0,
                "Principal coordinates of tree distances usually have negative eigenvalues; ParaFit needs a correction");
        f.number("Permutations", 0, 100000, 100, () -> s.cophyloPermutations, v -> s.cophyloPermutations = (int) v, 0, "For ParaFit and PACo");
        f.number("Random seed", 1, 1e9, 1, () -> s.cophyloSeed, v -> s.cophyloSeed = (long) v, 0, null);
        f.combo("PACo null model", Cophylo.NullModel.values(), () -> s.pacoNull, v -> s.pacoNull = v, 0, null);
        f.number("PACo jackknife up to (links)", 0, 100000, 50, () -> s.pacoJackknifeMaxLinks, v -> s.pacoJackknifeMaxLinks = (int) v, 0,
                "One Procrustes fit per link; slow for large trees");
        f.check("Symmetric PACo", () -> s.pacoSymmetric, v -> s.pacoSymmetric = v, 0,
                "Off fits the parasite configuration to the host one, as paco by default; on treats both alike (m2 between 0 and 1)");
        f.number("Duplication cost", 0, 100, 0.5, () -> s.dtlDuplication, v -> s.dtlDuplication = v, 0, "eMPRess default 2");
        f.number("Host switch cost", 0, 100, 0.5, () -> s.dtlTransfer, v -> s.dtlTransfer = v, 0, "eMPRess default 3");
        f.number("Loss cost", 0, 100, 0.5, () -> s.dtlLoss, v -> s.dtlLoss = v, 0, "eMPRess default 1");
        f.number("Random tip mappings", 0, 100000, 100, () -> s.dtlPermutations, v -> s.dtlPermutations = (int) v, 0, "For the reconciliation P value");
        JButton run = new JButton("Run cophylogeny tests\u2026");
        run.addActionListener(e -> cophyloDialog(true));
        JButton show = new JButton("Results\u2026");
        show.addActionListener(e -> cophyloDialog(false));
        f.buttons(run, show);
        f.check("Show results in the figure", () -> s.cophyloInFigure, v -> s.cophyloInFigure = v, 0,
                "Saved with the project; the tests are run again when it is opened or rendered from the command line");
        f.number("Link significance level", 0.0001, 1, 0.01, () -> s.linkAlpha, v -> s.linkAlpha = v, 0, "For colouring connectors by ParaFit link tests");
        f.check("Colour links by ParaFitLink2", () -> s.parafitUseF2, v -> s.parafitUseF2 = v, 0, "Off uses ParaFitLink1");
        f.colour("Congruent links", () -> s.linkCongruentColour, v -> s.linkCongruentColour = v, 0);
        f.colour("Other links", () -> s.linkIncongruentColour, v -> s.linkIncongruentColour = v, 0);
        f.check("Mark reconciliation events", () -> s.showEvents, v -> s.showEvents = v, 0, "On the parasite tree, beside the node");
        f.number("Event marker size (pt)", 1, 12, 0.2, () -> s.eventMarkerPt, v -> s.eventMarkerPt = v, 0, null);
        f.colour("Cospeciation", () -> s.cospeciationColour, v -> s.cospeciationColour = v, 0);
        f.colour("Duplication", () -> s.duplicationColour, v -> s.duplicationColour = v, 0);
        f.colour("Host switch", () -> s.transferColour, v -> s.transferColour = v, 0);
        f.section("Moving taxa");
        f.section("Distances");
        JButton d = new JButton("Tree distances and conflicts\u2026");
        d.addActionListener(e -> compareDialog());
        f.buttons(d);
        f.filler();
        return f;
    }

    private void compareDialog() {
        if (ses.drawn().size() < 2) {
            JOptionPane.showMessageDialog(this, "Load at least two trees first.");
            return;
        }
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.WAIT_CURSOR));
        String dist, conf;
        try {
            dist = Compare.table(ses);
            conf = Compare.conflictTable(ses);
        } finally {
            setCursor(java.awt.Cursor.getDefaultCursor());
        }
        JTabbedPane tp = new JTabbedPane();
        tp.addTab("Distances", tsvTable(dist));
        tp.addTab("Conflicting branches", tsvTable(conf));
        JButton copy = new JButton("Copy table"), save = new JButton("Save as TSV\u2026");
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(tp.getSelectedIndex() == 0 ? dist : conf), null));
        save.addActionListener(e -> {
            JFileChooser fc = chooser();
            fc.setSelectedFile(new File(tp.getSelectedIndex() == 0 ? "tree_distances.tsv" : "conflicting_branches.tsv"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            remember(fc);
            try {
                java.nio.file.Files.writeString(fc.getSelectedFile().toPath(), tp.getSelectedIndex() == 0 ? dist : conf);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Could not save:\n" + ex.getMessage());
            }
        });
        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEFT));
        south.add(copy);
        south.add(save);
        south.add(new JLabel("  nRF, nIRF and nCID are normalised to 0 to 1; information measures follow Smith (2020)."));
        JPanel p = new JPanel(new BorderLayout());
        p.add(tp, BorderLayout.CENTER);
        p.add(south, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(1100, 420));
        JDialog dlg = new JDialog(this, "Tree distances and conflicts", false);
        dlg.getContentPane().add(p);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private void importItol() {
        if (ses.drawn().isEmpty()) return;
        JComboBox<String> t = new JComboBox<>();
        for (int i : ses.drawn()) t.addItem("Tree " + Settings.LETTERS.charAt(i) + ": " + Taxa.plain(s.trees[i].title));
        if (JOptionPane.showConfirmDialog(this, new Object[]{"Apply the iTOL file (TREE_COLORS or LABELS) to", t}, "Import iTOL annotation",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        int tree = ses.drawn().get(t.getSelectedIndex());
        JFileChooser fc = chooser();
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(fc);
        try {
            String msg = Interop.readItol(ses, tree, java.nio.file.Files.readString(fc.getSelectedFile().toPath()));
            refreshForms();
            apply(1);
            status.setText("iTOL import: " + msg);
            JOptionPane.showMessageDialog(this, msg);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not read the file:\n" + ex.getMessage());
        }
    }

    private void exportFigTree() {
        if (ses.drawn().isEmpty()) return;
        JFileChooser fc = chooser();
        fc.setSelectedFile(new File("tanglegram_trees_coloured.nex"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(fc);
        try {
            java.nio.file.Files.writeString(fc.getSelectedFile().toPath(), Interop.figTreeNexus(ses));
            status.setText("Wrote " + fc.getSelectedFile().getName() + " (opens in FigTree with the figure's colours)");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not write the file:\n" + ex.getMessage());
        }
    }

    private void preflightDialog() {
        if (ses.drawn().isEmpty()) return;
        Preflight.Report r = Preflight.check(ses);
        javax.swing.JTextArea ta = new javax.swing.JTextArea(r.text(), 14, 70);
        ta.setLineWrap(true);
        ta.setWrapStyleWord(true);
        ta.setEditable(false);
        String title = r.problems.isEmpty() ? "Figure check: no problems" : "Figure check: "
                + r.problems.size() + (r.problems.size() == 1 ? " thing to look at" : " things to look at");
        boolean clash = r.problems.stream().anyMatch(t -> t.startsWith("Colours that may be hard"));
        if (!clash) {
            JOptionPane.showMessageDialog(this, new JScrollPane(ta), title, JOptionPane.PLAIN_MESSAGE);
            return;
        }
        Object[] options = {"Use colour-blind-safe colours", "Close"};
        int c = JOptionPane.showOptionDialog(this, new JScrollPane(ta), title, JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]);
        if (c == 0) {
            String note = Preflight.applySafePalette(ses);
            apply(1);
            groupModel.fireTableDataChanged();
            status.setText(note + " Ctrl+Z undoes it.");
            preflightDialog();
        }
    }

    /** Draws the project once per tree from a set of files, each in turn in one slot, as a multi-page PDF. */
    private void batchDialog() {
        if (ses.drawn().size() < 2) {
            JOptionPane.showMessageDialog(this, "Load the trees that stay fixed first; the batch replaces one of them.");
            return;
        }
        JComboBox<String> slot = new JComboBox<>(Settings.letters());
        slot.setSelectedIndex(ses.drawn().get(ses.drawn().size() - 1));
        JPanel p = new JPanel(new GridLayout(0, 1, 4, 4));
        p.add(new JLabel("Each tree in the chosen files is drawn in turn in this slot, one page per tree:"));
        p.add(slot);
        p.add(new JLabel("<html>All other settings stay as they are. A table with each tree's distances to its"
                + "<br>neighbour and crossings is saved next to the PDF.</html>"));
        if (JOptionPane.showConfirmDialog(this, p, "Batch export", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        JFileChooser in = chooser();
        in.setMultiSelectionEnabled(true);
        in.setDialogTitle("Tree files (one or several trees each)");
        if (in.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(in);
        File[] files = in.getSelectedFiles();
        JFileChooser out = chooser();
        out.setDialogTitle("Save the multi-page PDF");
        out.setSelectedFile(new File("batch_tanglegrams.pdf"));
        if (out.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(out);
        java.nio.file.Path pdf = out.getSelectedFile().toPath();
        if (!pdf.toString().toLowerCase(Locale.ROOT).endsWith(".pdf")) pdf = pdf.resolveSibling(pdf.getFileName() + ".pdf");
        final java.nio.file.Path target = pdf;
        int k = slot.getSelectedIndex();
        javax.swing.SwingWorker<Exporter.Batch, String> w = new javax.swing.SwingWorker<>() {
            @Override protected Exporter.Batch doInBackground() throws Exception {
                List<java.nio.file.Path> ps = new ArrayList<>();
                for (File f : files) ps.add(f.toPath());
                Session copy = new Session(s.copy());
                copy.loadAll();
                Exporter.Batch b = Exporter.batch(copy, k, ps, target, this::publish);
                java.nio.file.Files.writeString(target.resolveSibling(target.getFileName().toString().replaceFirst("\\.pdf$", "") + "_summary.tsv"), b.summary());
                return b;
            }

            @Override protected void process(List<String> chunks) {
                status.setText("Batch: " + chunks.get(chunks.size() - 1));
            }

            @Override protected void done() {
                try {
                    Exporter.Batch b = get();
                    status.setText("Batch export finished: " + b.pages() + " pages in " + target.getFileName());
                    if (!b.skipped().isEmpty())
                        JOptionPane.showMessageDialog(MainFrame.this, b.pages() + " pages were written to " + target.getFileName() + ".\n\n"
                                + b.skipped().size() + (b.skipped().size() == 1 ? " input was" : " inputs were") + " skipped:\n" + String.join("\n", b.skipped()),
                                "Batch export", JOptionPane.WARNING_MESSAGE);
                } catch (Exception ex) {
                    Throwable c = ex.getCause() != null ? ex.getCause() : ex;
                    JOptionPane.showMessageDialog(MainFrame.this, "Batch export failed:\n" + c.getMessage());
                }
            }
        };
        status.setText("Batch export running…");
        w.execute();
    }

    /** Runs the cophylogeny tests in the background (if asked) and shows the results. */
    private void cophyloDialog(boolean run) {
        if (ses.drawn().size() < 2) {
            JOptionPane.showMessageDialog(this, "Load at least two trees first.");
            return;
        }
        if (!run) {
            if (java.util.Arrays.stream(ses.cophylo).allMatch(java.util.Objects::isNull)) {
                JOptionPane.showMessageDialog(this, "Run the tests first.");
                return;
            }
            showCophylo();
            return;
        }
        javax.swing.ProgressMonitor pm = new javax.swing.ProgressMonitor(this, "Running cophylogeny tests", "", 0, 1000);
        pm.setMillisToDecideToPopup(200);
        javax.swing.SwingWorker<Void, Void> w = new javax.swing.SwingWorker<>() {
            @Override protected Void doInBackground() {
                int before = ses.messages.size();
                ses.runCophylo(x -> setProgress((int) Math.round(Math.min(100, x * 100))));
                return null;
            }

            @Override protected void done() {
                pm.close();
                try {
                    get();
                } catch (java.util.concurrent.CancellationException ex) {
                    return;
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(MainFrame.this, "The tests failed:\n" + ex.getCause());
                    return;
                }
                render();
                if (java.util.Arrays.stream(ses.cophylo).allMatch(java.util.Objects::isNull)) {
                    StringBuilder m = new StringBuilder("No pair could be tested.");
                    for (String msg : ses.messages) if (msg.startsWith("Cophylogeny")) m.append("\n").append(msg);
                    JOptionPane.showMessageDialog(MainFrame.this, m.toString());
                } else showCophylo();
            }
        };
        w.addPropertyChangeListener(ev -> {
            if ("progress".equals(ev.getPropertyName())) {
                pm.setProgress((Integer) ev.getNewValue() * 10);
                if (pm.isCanceled()) w.cancel(true);
            }
        });
        w.execute();
    }

    private void showCophylo() {
        JTabbedPane tp = new JTabbedPane();
        StringBuilder all = new StringBuilder();
        for (int k = 0; k < ses.cophylo.length; k++) {
            Cophylo.Result r = ses.cophylo[k];
            if (r == null) continue;
            String rep = Cophylo.report(ses, r);
            all.append("Pair ").append(k + 1).append("\n\n").append(rep).append("\n");
            int cut = rep.indexOf("\nLinks\n");
            javax.swing.JTextArea ta = new javax.swing.JTextArea(cut > 0 ? rep.substring(0, cut) : rep);
            ta.setEditable(false);
            ta.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12));
            String name = Settings.LETTERS.charAt(r.data.hostTree) + " host, " + Settings.LETTERS.charAt(r.data.paraTree) + " parasite";
            tp.addTab("Summary (" + name + ")", new JScrollPane(ta));
            tp.addTab("Links (" + name + ")", tsvTable(Cophylo.linkTable(r)));
        }
        JButton copy = new JButton("Copy report"), save = new JButton("Save link tables\u2026");
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(all.toString()), null));
        save.addActionListener(e -> {
            JFileChooser fc = chooser();
            fc.setSelectedFile(new File("cophylo_links_pair1.tsv"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            remember(fc);
            try {
                java.nio.file.Path f = fc.getSelectedFile().toPath();
                for (int k = 0; k < ses.cophylo.length; k++) {
                    if (ses.cophylo[k] == null) continue;
                    java.nio.file.Path out = k == 0 ? f : f.resolveSibling(f.getFileName().toString().replace("pair1", "pair2").replace(".tsv", "") + (f.getFileName().toString().contains("pair1") ? ".tsv" : "_pair2.tsv"));
                    java.nio.file.Files.writeString(out, Cophylo.linkTable(ses.cophylo[k]));
                }
                java.nio.file.Files.writeString(f.resolveSibling("cophylo_report.txt"), all.toString());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Could not save:\n" + ex.getMessage());
            }
        });
        JPanel south = new JPanel(new FlowLayout(FlowLayout.LEFT));
        south.add(copy);
        south.add(save);
        south.add(new JLabel("  ParaFit as ape::parafit, PACo as paco, reconciliation as eMPRess (undated DTL)."));
        JPanel p = new JPanel(new BorderLayout());
        p.add(tp, BorderLayout.CENTER);
        p.add(south, BorderLayout.SOUTH);
        p.setPreferredSize(new Dimension(1000, 520));
        JDialog dlg = new JDialog(this, "Cophylogeny tests", false);
        dlg.getContentPane().add(p);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private static JComponent tsvTable(String tsv) {
        String[] lines = tsv.split("\n");
        String[] head = lines[0].split("\t", -1);
        Object[][] rows = new Object[Math.max(0, lines.length - 1)][];
        for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].split("\t", -1);
            rows[i - 1] = java.util.Arrays.copyOf(f, head.length);
        }
        JTable t = new JTable(rows, head);
        t.setAutoCreateRowSorter(true);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int c = 0; c < head.length; c++) t.getColumnModel().getColumn(c).setPreferredWidth(head[c].equals("taxa") ? 600 : Math.max(70, head[c].length() * 8));
        return new JScrollPane(t);
    }

    private void methodsDialog() {
        if (ses.count() == 0) {
            JOptionPane.showMessageDialog(this, "Load trees first.");
            return;
        }
        Methods.Text t = Methods.build(ses);
        JEditorPane mp = htmlPane(t.methodsHtml), cp = htmlPane(t.captionHtml);
        JPanel p = new JPanel(new GridLayout(2, 1, 0, 10));
        p.add(section("Methods", mp));
        p.add(section("Figure caption", cp));
        p.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        p.setPreferredSize(new Dimension(820, 640));
        JDialog dlg = new JDialog(this, "Methods and caption text", false);
        dlg.getContentPane().add(p);
        JLabel note = new JLabel("  Generated from the current settings; edit freely. Copy keeps italics when pasted into Word.");
        note.setForeground(Color.GRAY);
        dlg.getContentPane().add(note, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(this);
        dlg.setVisible(true);
    }

    private static JEditorPane htmlPane(String body) {
        JEditorPane ep = new JEditorPane("text/html", "<html><body style='font-family:serif;font-size:12pt'>" + body + "</body></html>");
        ep.setEditable(true);
        ep.setCaretPosition(0);
        return ep;
    }

    private JComponent section(String title, JEditorPane ep) {
        JPanel p = new JPanel(new BorderLayout(0, 4));
        JLabel l = new JLabel(title);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        JButton copy = new JButton("Copy");
        copy.addActionListener(e -> copyHtml(ep));
        JPanel head = new JPanel(new BorderLayout());
        head.add(l, BorderLayout.WEST);
        head.add(copy, BorderLayout.EAST);
        p.add(head, BorderLayout.NORTH);
        p.add(new JScrollPane(ep), BorderLayout.CENTER);
        return p;
    }

    /** Put HTML (keeps italics in Word) and plain text on the clipboard. */
    private static void copyHtml(JEditorPane ep) {
        String html = ep.getText();
        int b = html.indexOf("<body"), e = html.lastIndexOf("</body>");
        String body = b >= 0 && e > b ? html.substring(html.indexOf('>', b) + 1, e).strip() : html;
        String plain;
        try {
            plain = ep.getDocument().getText(0, ep.getDocument().getLength()).strip();
        } catch (Exception ex) {
            plain = Methods.plain(body);
        }
        String text = plain;
        String fragment = "<html><body>" + body + "</body></html>";
        java.awt.datatransfer.Transferable tr = new java.awt.datatransfer.Transferable() {
            final DataFlavor htmlFlavor = htmlFlavor();

            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return htmlFlavor == null ? new DataFlavor[]{DataFlavor.stringFlavor} : new DataFlavor[]{htmlFlavor, DataFlavor.stringFlavor};
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor f) {
                return f.equals(DataFlavor.stringFlavor) || f.equals(htmlFlavor);
            }

            @Override
            public Object getTransferData(DataFlavor f) throws java.awt.datatransfer.UnsupportedFlavorException {
                if (f.equals(DataFlavor.stringFlavor)) return text;
                if (f.equals(htmlFlavor)) return fragment;
                throw new java.awt.datatransfer.UnsupportedFlavorException(f);
            }
        };
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(tr, null);
    }

    private static DataFlavor htmlFlavor() {
        try {
            return new DataFlavor("text/html;class=java.lang.String");
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ menus

    private JMenuBar menus() {
        int mod = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        JMenuBar mb = new JMenuBar();
        JMenu file = new JMenu("File");
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            final int k = i;
            file.add(item("Open tree " + Settings.LETTERS.charAt(i) + "…", KeyStroke.getKeyStroke(KeyEvent.VK_1 + i, mod), () -> chooseTree(k)));
        }
        file.addSeparator();
        file.add(item("New project", null, this::newProject));
        file.add(item("Open project…", KeyStroke.getKeyStroke(KeyEvent.VK_O, mod), this::chooseProject));
        file.add(item("Save project", KeyStroke.getKeyStroke(KeyEvent.VK_S, mod), () -> saveProject(false)));
        file.add(item("Save project as…", KeyStroke.getKeyStroke(KeyEvent.VK_S, mod | InputEvent.SHIFT_DOWN_MASK), () -> saveProject(true)));
        file.addSeparator();
        file.add(item("Export figure…", KeyStroke.getKeyStroke(KeyEvent.VK_E, mod), this::exportFigure));
        file.add(item("Export processed trees…", null, this::exportTrees));
        file.addSeparator();
        file.add(item("Methods and caption text…", KeyStroke.getKeyStroke(KeyEvent.VK_M, mod), this::methodsDialog));
        file.add(item("Tree distances and conflicts…", KeyStroke.getKeyStroke(KeyEvent.VK_D, mod), this::compareDialog));
        file.add(item("Cophylogeny tests…", KeyStroke.getKeyStroke(KeyEvent.VK_K, mod), () -> cophyloDialog(true)));
        file.add(item("Batch export of many trees…", null, this::batchDialog));
        file.add(item("Check the figure before export…", null, this::preflightDialog));
        file.addSeparator();
        file.add(item("Import iTOL annotation file…", null, this::importItol));
        file.add(item("Export trees with colours for FigTree…", null, this::exportFigTree));
        file.addSeparator();
        file.add(item("Quit", KeyStroke.getKeyStroke(KeyEvent.VK_Q, mod), () -> System.exit(0)));
        JMenu edit = new JMenu("Edit");
        undoItem = item("Undo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, mod), () -> undo(false));
        redoItem = item("Redo", KeyStroke.getKeyStroke(KeyEvent.VK_Z, mod | InputEvent.SHIFT_DOWN_MASK), () -> undo(true));
        edit.add(undoItem);
        edit.add(redoItem);
        JMenuItem redo2 = item("Redo", KeyStroke.getKeyStroke(KeyEvent.VK_Y, mod), () -> undo(true));
        redo2.setVisible(false);
        edit.add(redo2);
        edit.addSeparator();
        edit.add(item("Find taxon", KeyStroke.getKeyStroke(KeyEvent.VK_F, mod), () -> search.requestFocusInWindow()));
        edit.add(item("Untangle now", KeyStroke.getKeyStroke(KeyEvent.VK_U, mod), this::untangleNow));
        JMenu swaps = new JMenu("Swap neighbouring trees");
        for (int i = 0; i + 1 < Settings.MAX_TREES; i++) {
            final int k = i;
            swaps.add(item("Trees " + Settings.LETTERS.charAt(k) + " and " + Settings.LETTERS.charAt(k + 1), null, () -> swap(k, k + 1)));
        }
        edit.add(swaps);
        edit.add(item("Clear selection", KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), () -> select(null, -1)));
        edit.addSeparator();
        edit.add(item("Add text box", null, () -> {
            double[] c = canvas.figureCorner();
            addFree(Settings.Free.Kind.TEXT, c[0] + 20, c[1] + 30, "Text");
        }));
        edit.add(item("Add arrow", null, () -> {
            double[] c = canvas.figureCorner();
            addFree(Settings.Free.Kind.ARROW, c[0] + 20, c[1] + 40, "");
        }));
        edit.add(item("Add panel letter", KeyStroke.getKeyStroke(KeyEvent.VK_L, mod), this::addPanelLetter));
        JMenu tree = new JMenu("Tree");
        tree.add(key("Rotate clade", KeyStroke.getKeyStroke(KeyEvent.VK_R, 0), this::rotateSelected));
        tree.add(key("Ladderize clade", KeyStroke.getKeyStroke(KeyEvent.VK_L, 0), this::ladderizeSelected));
        tree.add(key("Flip tree upside down", KeyStroke.getKeyStroke(KeyEvent.VK_F, 0), this::flipTrees));
        tree.add(key("Root here", KeyStroke.getKeyStroke(KeyEvent.VK_O, 0), this::rootSelected));
        tree.add(key("Collapse branch", KeyStroke.getKeyStroke(KeyEvent.VK_C, 0), this::collapseSelected));
        tree.add(key("Delete selection", KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), this::deleteSelection));
        tree.addSeparator();
        tree.add(item("Order other trees to match this one", null, this::matchSelected));
        tree.add(item("Untangle now", null, this::untangleNow));
        tree.add(item("Restore collapsed and deleted nodes", null, this::restoreNodes));
        JMenu format = new JMenu("Format");
        format.add(key("Shade clade\u2026", KeyStroke.getKeyStroke(KeyEvent.VK_S, 0), this::shadeSelected));
        format.add(item("Colour clade\u2026", null, () -> annotateSelected(Settings.AnnType.CLADE_COLOUR)));
        format.add(item("Label clade\u2026", null, () -> annotateSelected(Settings.AnnType.CLADE_LABEL)));
        format.add(item("Highlight branch\u2026", null, () -> annotateSelected(Settings.AnnType.BRANCH)));
        format.add(item("Shading opacity\u2026", null, this::shadingOpacity));
        format.add(item("Group colours and shading\u2026", null, () -> tabs.setSelectedIndex(2)));
        format.addSeparator();
        format.add(key("Phylogram or cladogram", KeyStroke.getKeyStroke(KeyEvent.VK_P, 0), this::togglePhylogram));
        format.add(key("Wider trees", KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.ALT_DOWN_MASK), () -> resizeTrees(1.15)));
        format.add(key("Narrower trees", KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK), () -> resizeTrees(1 / 1.15)));
        format.add(key("Taller rows", KeyStroke.getKeyStroke(KeyEvent.VK_UP, InputEvent.ALT_DOWN_MASK), () -> resizeRows(1.1)));
        format.add(key("Shorter rows", KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, InputEvent.ALT_DOWN_MASK), () -> resizeRows(1 / 1.1)));
        format.addSeparator();
        format.add(item("Reset formatting of the selection", null, this::resetSelectionFormat));
        format.add(item("Show hidden elements again", null, this::showHidden));
        JMenu view = new JMenu("View");
        view.add(item("Zoom in", KeyStroke.getKeyStroke(KeyEvent.VK_EQUALS, mod), () -> canvas.setZoom(canvas.zoom * 1.25)));
        view.add(item("Zoom out", KeyStroke.getKeyStroke(KeyEvent.VK_MINUS, mod), () -> canvas.setZoom(canvas.zoom / 1.25)));
        view.add(item("Fit to window", KeyStroke.getKeyStroke(KeyEvent.VK_0, mod), this::fitView));
        JMenu help = new JMenu("Help");
        help.add(item("Load demo (two-way)", null, () -> loadDemo(false)));
        help.add(item("Load demo (three-way)", null, () -> loadDemo(true)));
        help.add(item("Example: dated species tree and accessions (synthetic)", null, () -> loadExample("dated")));
        help.add(item("Example: parasites and hosts (synthetic)", null, () -> loadExample("hostparasite")));
        help.add(item("Example: large trees with triangles (synthetic)", null, () -> loadExample("large")));
        help.addSeparator();
        help.add(item("Quick guide", KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), this::guide));
        help.add(item("About TangleTree", null, this::about));
        mb.add(file);
        mb.add(edit);
        mb.add(tree);
        mb.add(format);
        mb.add(view);
        mb.add(help);
        return mb;
    }

    /** True while the keyboard is in a text field, table, list or drop-down, where plain keys type rather than act. */
    private static boolean typing() {
        java.awt.Component f = java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return f instanceof javax.swing.text.JTextComponent || f instanceof JTable || f instanceof JComboBox
                || f instanceof javax.swing.JList || f instanceof javax.swing.JSpinner;
    }

    /** A menu item whose shortcut is a plain key: the key acts on the figure, but not while typing. */
    private static JMenuItem key(String name, KeyStroke ks, Runnable r) {
        return item(name, ks, () -> {
            if (java.awt.EventQueue.getCurrentEvent() instanceof KeyEvent && typing()) return;
            r.run();
        });
    }

    private static JMenuItem item(String name, KeyStroke ks, Runnable r) {
        JMenuItem it = new JMenuItem(new AbstractAction(name) {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                r.run();
            }
        });
        if (ks != null) it.setAccelerator(ks);
        return it;
    }

    // ------------------------------------------------------------------ actions

    static JFileChooser chooser() {
        JFileChooser fc = new JFileChooser(PREFS.get("dir", System.getProperty("user.home")));
        fc.setPreferredSize(new Dimension(760, 520));
        return fc;
    }

    static void remember(JFileChooser fc) {
        File d = fc.getSelectedFile() == null ? fc.getCurrentDirectory() : fc.getSelectedFile().getParentFile();
        if (d != null) PREFS.put("dir", d.getAbsolutePath());
    }

    private void chooseTree(int k) {
        JFileChooser fc = chooser();
        fc.setDialogTitle("Open tree " + Settings.LETTERS.charAt(k));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(fc);
        loadTree(k, fc.getSelectedFile().getAbsolutePath());
        refreshForms();
        apply(2);
    }

    private void loadTree(int k, String path) {
        if (path == null || path.isBlank()) {
            ses.unload(k);
            return;
        }
        try {
            ses.load(k, path);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not read tree " + Settings.LETTERS.charAt(k) + ":\n" + ex.getMessage(), "Tree file", JOptionPane.ERROR_MESSAGE);
        }
        refreshForms();
    }

    private void swap(int i, int j) {
        Tree r = ses.raw[i];
        ses.raw[i] = ses.raw[j];
        ses.raw[j] = r;
        Settings.TreeSettings t = s.trees[i];
        s.trees[i] = s.trees[j];
        s.trees[j] = t;
        for (Settings.Annotation a : s.annotations) {
            if (a.tree == i) a.tree = j;
            else if (a.tree == j) a.tree = i;
        }
        if (s.referenceTree == i) s.referenceTree = j;
        else if (s.referenceTree == j) s.referenceTree = i;
        if (s.conflictReference == i) s.conflictReference = j;
        else if (s.conflictReference == j) s.conflictReference = i;
        List<String> oi = s.savedOrders.remove(i), oj = s.savedOrders.remove(j);
        if (oi != null) s.savedOrders.put(j, oi);
        if (oj != null) s.savedOrders.put(i, oj);
        // formatting keys name their tree by letter
        java.util.Map<String, Style> moved = new java.util.TreeMap<>();
        char ci = Settings.LETTERS.charAt(i), cj = Settings.LETTERS.charAt(j);
        for (java.util.Map.Entry<String, Style> e : s.styles.entrySet()) {
            String[] k = e.getKey().split("\\|", 3);
            if (k.length == 3 && k[1].length() == 1 && (k[1].charAt(0) == ci || k[1].charAt(0) == cj))
                k[1] = String.valueOf(k[1].charAt(0) == ci ? cj : ci);
            moved.put(String.join("|", k), e.getValue());
        }
        s.styles.clear();
        s.styles.putAll(moved);
        java.util.Arrays.fill(ses.cophylo, null);
        canvas.selection.clear();
        refreshForms();
        apply(2);
    }

    private void newProject() {
        setSettings(new Settings(), null);
        apply(2);
    }

    private void setSettings(Settings ns, Path project) {
        s = ns;
        ses = new Session(ns);
        projectPath = project;
        canvas.selected = null;
        ses.loadAll();
        refreshForms();
        setTitle(TangleTree.NAME + (project == null ? "" : " — " + project.getFileName()));
        if (!ses.loadErrors.isEmpty()) {
            String msg = "Some tree files could not be read:\n\n" + String.join("\n", ses.loadErrors);
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this, msg, "Tree files", JOptionPane.WARNING_MESSAGE));
        }
    }

    void loadDemo(boolean three) {
        setSettings(Demo.settings(three), null);
        apply(2);
        status.setText("Demo: trees hand-transcribed from Fig. 7 (approximate)" + (three ? " plus a synthetic third tree" : "") + ". "
                + status.getText());
    }

    void loadExample(String which) {
        setSettings(Demo.example(which), null);
        apply(2);
        status.setText("Synthetic example data, made up to show features. " + status.getText());
    }

    private void chooseProject() {
        JFileChooser fc = chooser();
        fc.setFileFilter(new FileNameExtensionFilter("TangleTree projects (*.tangle)", "tangle"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(fc);
        openProject(fc.getSelectedFile().toPath());
    }

    void openProject(Path p) {
        try {
            setSettings(Settings.load(p), p);
            apply(2);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not open project:\n" + ex.getMessage(), "Project", JOptionPane.ERROR_MESSAGE);
        }
    }

    private int edits, autosaved;
    private Timer autosaveTimer;

    /** Saves a copy of the project every minute while there are new changes, and removes it on a normal exit. */
    void startAutosave() {
        Autosave.start();
        autosaveTimer = new Timer(60_000, e -> autosaveNow());
        autosaveTimer.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                Autosave.clean();
            }
        });
    }

    private void autosaveNow() {
        if (edits == autosaved || ses.loaded().isEmpty()) return;
        try {
            s.savedOrders.clear();
            for (int i : ses.loaded()) if (ses.work[i] != null) s.savedOrders.put(i, Untangle.order(ses.work[i], ses.keyFn()));
            Autosave.save(s, projectPath);
            autosaved = edits;
        } catch (Exception ignored) {
            // the next tick tries again
        } finally {
            s.savedOrders.clear();
        }
    }

    /** After a crash: offers the newest copy saved automatically by the lost session. */
    void offerRecovery() {
        List<Path> lost = Autosave.orphans();
        if (lost.isEmpty()) return;
        Path f = lost.get(0);
        String when = new java.text.SimpleDateFormat("d MMM yyyy, HH:mm").format(new java.util.Date(Autosave.time(f)));
        Object[] opts = {"Restore", "Discard", "Not now"};
        int a = JOptionPane.showOptionDialog(this, "TangleTree did not close normally last time.\nRestore the work saved automatically on " + when + "?",
                "Recover work", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        if (a == 0) {
            try {
                java.util.Properties p = new java.util.Properties();
                try (java.io.Reader r = java.nio.file.Files.newBufferedReader(f, java.nio.charset.StandardCharsets.UTF_8)) {
                    p.load(r);
                }
                String orig = p.getProperty("autosave.project");
                setSettings(Settings.fromProperties(p, null), orig == null ? null : Path.of(orig));
                apply(2);
                setTitle(getTitle() + " (recovered)");
                status.setText("Recovered the work saved automatically on " + when + ". Save it to keep it.");
                for (Path q : lost) Autosave.discard(q);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Could not restore:\n" + ex.getMessage());
            }
        } else if (a == 1) for (Path q : lost) Autosave.discard(q);
    }

    private void saveProject(boolean as) {
        Path p = projectPath;
        if (as || p == null) {
            JFileChooser fc = chooser();
            fc.setFileFilter(new FileNameExtensionFilter("TangleTree projects (*.tangle)", "tangle"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
            remember(fc);
            p = fc.getSelectedFile().toPath();
            if (!p.toString().toLowerCase(Locale.ROOT).endsWith(".tangle")) p = Path.of(p + ".tangle");
        }
        try {
            s.savedOrders.clear();
            for (int i : ses.loaded()) if (ses.work[i] != null) s.savedOrders.put(i, Untangle.order(ses.work[i], ses.keyFn()));
            s.save(p);
            s.savedOrders.clear();
            projectPath = p;
            setTitle(TangleTree.NAME + " — " + p.getFileName());
            status.setText("Saved " + p);
        } catch (Exception ex) {
            s.savedOrders.clear();
            JOptionPane.showMessageDialog(this, "Could not save:\n" + ex.getMessage(), "Project", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportFigure() {
        if (ses.count() == 0) {
            JOptionPane.showMessageDialog(this, "Load at least one tree first.");
            return;
        }
        JFileChooser fc = chooser();
        FileNameExtensionFilter pdf = new FileNameExtensionFilter("PDF (vector)", "pdf");
        FileNameExtensionFilter svg = new FileNameExtensionFilter("SVG (vector)", "svg");
        FileNameExtensionFilter png = new FileNameExtensionFilter("PNG (" + s.dpi + " dpi)", "png");
        FileNameExtensionFilter tif = new FileNameExtensionFilter("TIFF, LZW (" + s.dpi + " dpi)", "tif", "tiff");
        fc.addChoosableFileFilter(pdf);
        fc.addChoosableFileFilter(svg);
        fc.addChoosableFileFilter(png);
        fc.addChoosableFileFilter(tif);
        fc.setAcceptAllFileFilterUsed(false);
        fc.setFileFilter(pdf);
        fc.setSelectedFile(new File("tanglegram.pdf"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        remember(fc);
        File f = fc.getSelectedFile();
        String ext = ((FileNameExtensionFilter) fc.getFileFilter()).getExtensions()[0];
        String low = f.getName().toLowerCase(Locale.ROOT);
        if (!(low.endsWith(".pdf") || low.endsWith(".svg") || low.endsWith(".png") || low.endsWith(".tif") || low.endsWith(".tiff")))
            f = new File(f.getPath().replaceFirst("\\.[^.\\\\/]*$", "") + "." + ext);
        try {
            Exporter.export(ses, f.toPath());
            status.setText("Exported " + f);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Export failed:\n" + ex.getMessage(), "Export", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void exportTrees() {
        JFileChooser fc = chooser();
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Folder for the processed trees");
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        PREFS.put("dir", fc.getSelectedFile().getAbsolutePath());
        try {
            List<Path> out = ses.exportTrees(fc.getSelectedFile().toPath());
            status.setText("Wrote " + out.size() + " files to " + fc.getSelectedFile());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Export failed:\n" + ex.getMessage(), "Export", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void untangleNow() {
        ses.untangle();
        canvas.selected = null;
        render();
        record("Untangle");
    }

    /** level 0: redraw; 1: rebuild keeping order; 2: rebuild and untangle. */
    void apply(int level) {
        if (level >= 1) {
            ses.rebuild(level >= 2);
            canvas.selected = null;
            taxaModel.reload();
            groupModel.fireTableDataChanged();
        }
        annModel.fireTableDataChanged();
        render();
        record("Change settings");
    }

    /** A change made by the user that needs only a redraw. */
    private void changed() {
        render();
        record("Edit");
    }

    private void record(String label) {
        if (restoring) return;
        edits++;
        history.record(ses, label);
        updateUndo();
    }

    private void updateUndo() {
        if (undoItem == null) return;
        undoItem.setEnabled(history.canUndo());
        redoItem.setEnabled(history.canRedo());
        if (undoButton != null) {
            undoButton.setEnabled(history.canUndo());
            redoButton.setEnabled(history.canRedo());
        }
    }

    private void undo(boolean redo) {
        restoring = true;
        try {
            Settings ns = redo ? history.redo(ses) : history.undo(ses);
            if (ns == null) return;
            s = ns;
            canvas.selected = null;
            refreshForms();
            render();
            status.setText(redo ? "Redone" : "Undone");
        } finally {
            restoring = false;
            updateUndo();
        }
    }

    /** Match keys of tips whose name contains the search text. */
    private Set<String> emphasis() {
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return hover;
        Set<String> k = new HashSet<>();
        for (int i : ses.drawn())
            for (Node l : ses.work[i].leaves()) {
                Taxa.Info in = ses.info.get(l);
                if (in == null) continue;
                List<Taxa.Info> parts = in.members != null ? in.members : List.of(in);
                for (Taxa.Info pi : parts)
                    if (Taxa.plain(pi.display).toLowerCase(Locale.ROOT).contains(q) || pi.raw.toLowerCase(Locale.ROOT).contains(q)) k.addAll(pi.match);
            }
        return k;
    }

    private void render() {
        Renderer r = new Renderer(ses, canvas.selected, emphasis());
        Painter.DisplayList dl = r.render();
        canvas.setFigure(dl, r.hits, r.picks);
        if (inspector != null) inspector.refresh();
        List<String> parts = new ArrayList<>();
        List<Integer> dr = ses.drawn();
        for (int k = 0; k < ses.crossings.length && k + 1 < dr.size(); k++)
            if (ses.crossings[k] >= 0) parts.add((k == 0 ? "crossings " : "") + Settings.LETTERS.charAt(dr.get(k)) + "–" + Settings.LETTERS.charAt(dr.get(k + 1)) + ": " + ses.crossings[k]);
        crossLabel.setText(String.join("   ", parts) + "  ");
        if (!ses.messages.isEmpty()) status.setText(String.join(" · ", ses.messages));
        else if (ses.count() > 0) status.setText(ses.count() + (ses.count() == 1 ? " tree" : " trees") + " loaded");
    }

    private void refreshForms() {
        forms.forEach(Form::refresh);
        taxaModel.reload();
        groupModel.fireTableDataChanged();
        annModel.fireTableDataChanged();
    }

    // ------------------------------------------------------------------ node interaction

    private void select(Node n, int tree) {
        canvas.selected = n;
        canvas.selectedTree = tree;
        render();
        if (n != null) {
            Taxa.Info in = ses.info.get(n);
            String sup = Double.isNaN(n.support) ? "" : "  ·  support " + n.label;
            status.setText("Tree " + Settings.LETTERS.charAt(tree) + ": " + (n.isLeaf() ? (in != null ? in.display + "  (" + in.raw + ")" : n.label)
                    : "clade of " + n.leafCount() + " tips" + sup));
        }
    }

    private void nodeClicked(Renderer.Hit h, MouseEvent e) {
        if (h == null) {
            if (!SwingUtilities.isRightMouseButton(e)) select(null, -1);
            return;
        }
        select(h.node(), h.tree());
        if (SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger()) popup(h).show(canvas, e.getX(), e.getY());
    }

    // ------------------------------------------------------------------ clicking any element

    private void picked(Renderer.Pick p, MouseEvent e) {
        boolean right = SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger();
        if (p == null) {
            if (!right) {
                canvas.selection.clear();
                select(null, -1);
            } else {
                double[] at = canvas.toFigure(e.getX(), e.getY());
                JPopupMenu m = new JPopupMenu();
                m.add(item("Add text here", null, () -> addFree(Settings.Free.Kind.TEXT, at[0], at[1], "Text")));
                m.add(item("Add arrow here", null, () -> addFree(Settings.Free.Kind.ARROW, at[0], at[1], "")));
                m.add(item("Add panel letter", null, this::addPanelLetter));
                if (!s.styles.isEmpty()) m.add(item("Show hidden elements again", null, () -> {
                    s.styles.values().forEach(st -> st.hidden = false);
                    s.styles.values().removeIf(Style::isEmpty);
                    apply(0);
                }));
                m.show(canvas, e.getX(), e.getY());
            }
            return;
        }
        String k = CanvasPanel.keyOf(p);
        if (right) {
            if (!canvas.selection.contains(k)) {
                canvas.selection.clear();
                canvas.selection.add(k);
            }
        } else if (e.isShiftDown() || e.isControlDown() || e.isMetaDown()) {
            if (!canvas.selection.remove(k)) canvas.selection.add(k);
        } else {
            canvas.selection.clear();
            canvas.selection.add(k);
        }
        if (p.node() != null && (p.part() == Style.Part.NODE || p.part() == Style.Part.BRANCH || p.part() == Style.Part.TIP)) select(p.node(), p.tree());
        else {
            canvas.repaint();
            inspector.refresh();
        }
        status.setText(p.what());
        if (right) pickPopup(p).show(canvas, e.getX(), e.getY());
    }

    private Taxa.Info taxonOf(Renderer.Pick p) {
        if (p.ref() instanceof Taxa.Info in) return in;
        if (p.node() != null && p.node().isLeaf()) return ses.info.get(p.node());
        return null;
    }

    private JPopupMenu pickPopup(Renderer.Pick p) {
        JPopupMenu m = new JPopupMenu();
        int n = canvas.selection.size();
        JMenuItem head = new JMenuItem(n > 1 ? n + " elements selected" : p.what());
        head.setEnabled(false);
        m.add(head);
        m.addSeparator();
        javax.swing.JMenu col = new javax.swing.JMenu("Colour");
        for (Color c : Inspector.PALETTE)
            col.add(item(Settings.hex(c), null, () -> formatSelection(st -> st.colour = c))).setIcon(Form.swatch(c));
        col.addSeparator();
        col.add(item("Other colour\u2026", null, () -> {
            Color c = JColorChooser.showDialog(this, "Colour", Color.BLACK);
            if (c != null) formatSelection(st -> st.colour = c);
        }));
        col.add(item("Default colour", null, () -> formatSelection(st -> st.colour = null)));
        m.add(col);
        boolean text = p.part() == Style.Part.TIP || p.part() == Style.Part.SUPPORT || p.part() == Style.Part.ANNOTATION
                || p.part() == Style.Part.TITLE || p.part() == Style.Part.SUBTITLE || p.part() == Style.Part.LEGEND;
        if (text) {
            m.add(item("Edit text\u2026", null, () -> editTextDialog(p)));
            javax.swing.JMenu sz = new javax.swing.JMenu("Text size");
            for (double v : new double[]{5, 6, 7, 8, 9, 10, 11, 12, 14, 16, 18})
                sz.add(item(Settings.fmtPercent(v) + " pt", null, () -> formatSelection(st -> st.size = v)));
            sz.add(item("Default", null, () -> formatSelection(st -> st.size = Double.NaN)));
            m.add(sz);
            m.add(item("Bold on or off", null, () -> formatSelection(st -> st.bold = st.bold == null || !st.bold)));
            m.add(item("Italic on or off", null, () -> formatSelection(st -> st.italic = st.italic == null || !st.italic)));
        }
        if (p.part() == Style.Part.BRANCH || p.part() == Style.Part.LINK || p.part() == Style.Part.ANNOTATION) {
            javax.swing.JMenu w = new javax.swing.JMenu("Line width");
            for (double v : new double[]{0.5, 0.75, 1, 1.5, 2, 3, 4, 6})
                w.add(item(Settings.fmtPercent(v) + " pt", null, () -> formatSelection(st -> st.width = v)));
            w.add(item("Default", null, () -> formatSelection(st -> st.width = Double.NaN)));
            m.add(w);
            m.add(item("Dashed on or off", null, () -> formatSelection(st -> st.dashed = Boolean.TRUE.equals(st.dashed) ? null : Boolean.TRUE)));
        }
        if (p.part() == Style.Part.BRANCH && p.node() != null && !p.node().isLeaf()) {
            m.add(item("Colour the whole clade\u2026", null, () -> {
                Color c = JColorChooser.showDialog(this, "Clade colour", Color.BLACK);
                if (c != null) formatSelection(st -> {
                    st.colour = c;
                    st.clade = true;
                });
            }));
        }
        if (taxonOf(p) != null || p.ref() instanceof Settings.GroupStyle) m.add(item("Group colour\u2026", null, () -> groupColour(p)));
        m.add(item("Format panel", null, inspector::focusText));
        m.add(item("Reset formatting", null, () -> {
            for (Renderer.Pick q : canvas.selectedPicks()) s.styles.remove(Style.key(q.part(), q.part() == Style.Part.LEGEND ? -1 : q.tree(), q.id()));
            apply(0);
        }));
        m.addSeparator();
        switch (p.part()) {
            case TIP, DOT -> m.add(item("Delete this tip", null, this::deleteSelection));
            case BRANCH, NODE -> {
                if (p.node() != null && p.node().isLeaf()) m.add(item("Delete this tip", null, this::deleteSelection));
                else if (p.node() != null) {
                    m.add(item("Delete this clade (remove its tips)", null, () -> deleteClade(p)));
                    if (p.node().parent != null) m.add(item("Delete this node (join its branches to the parent)", null, () -> removeNode(p)));
                }
            }
            case ANNOTATION -> m.add(item(s.annotations.contains(p.ref()) ? "Delete this label" : "Hide this label", null, this::deleteSelection));
            case FREE -> m.add(item("Delete", null, this::deleteSelection));
            default -> m.add(item("Hide", null, this::deleteSelection));
        }
        if (!s.styles.isEmpty()) m.add(item("Show hidden elements again", null, () -> {
            s.styles.values().forEach(st -> st.hidden = false);
            s.styles.values().removeIf(Style::isEmpty);
            apply(0);
        }));
        if (p.node() != null && p.tree() >= 0 && ses.work[p.tree()] != null) {
            Renderer.Hit h = new Renderer.Hit(p.tree(), p.node(), 0, 0, null);
            JPopupMenu old = popup(h);
            java.awt.Component[] cs = old.getComponents();
            m.addSeparator();
            for (int i = 2; i < cs.length; i++) m.add(cs[i]); // skip its title and separator
        }
        return m;
    }

    private void formatSelection(java.util.function.Consumer<Style> change) {
        for (Renderer.Pick q : canvas.selectedPicks()) {
            String k = inspector.key(q);
            Style st = s.styles.computeIfAbsent(k, z -> new Style());
            change.accept(st);
            if (st.isEmpty()) s.styles.remove(k);
        }
        apply(0);
    }

    private String textOf(Renderer.Pick p) {
        Style st = s.styles.get(Style.key(p.part(), p.part() == Style.Part.LEGEND ? -1 : p.tree(), p.id()));
        switch (p.part()) {
            case TIP, DOT -> {
                Taxa.Info in = taxonOf(p);
                return in != null ? in.display : String.valueOf(p.node().label);
            }
            case TITLE -> {
                return ts(p.tree()).title;
            }
            case SUBTITLE -> {
                return st != null && st.text != null ? st.text : ses.subtitle(p.tree());
            }
            case ANNOTATION -> {
                Settings.Annotation a = (Settings.Annotation) p.ref();
                return st != null && st.text != null ? st.text : a.text;
            }
            case LEGEND -> {
                if (p.ref() instanceof Settings.GroupStyle g) return g.legend;
                return st != null && st.text != null ? st.text : p.id();
            }
            case SUPPORT -> {
                return st != null && st.text != null ? st.text : p.what().replace("Support value ", "");
            }
            case FREE -> {
                return ((Settings.Free) p.ref()).text;
            }
            default -> {
                return "";
            }
        }
    }

    private void setText(Renderer.Pick p, String v) {
        String k = Style.key(p.part(), p.part() == Style.Part.LEGEND ? -1 : p.tree(), p.id());
        switch (p.part()) {
            case TIP, DOT -> {
                Taxa.Info in = taxonOf(p);
                if (in == null) return;
                s.displayOverrides.put(in.key, v);
                apply(1);
                return;
            }
            case TITLE -> ts(p.tree()).title = v;
            case SUBTITLE -> {
                ts(p.tree()).autoSubtitle = false;
                ts(p.tree()).subtitle = v;
            }
            case ANNOTATION -> {
                Settings.Annotation a = (Settings.Annotation) p.ref();
                if (s.annotations.contains(a)) a.text = v;
                else s.styles.computeIfAbsent(k, z -> new Style()).text = v;
            }
            case LEGEND -> {
                if (p.ref() instanceof Settings.GroupStyle g) g.legend = v;
                else s.styles.computeIfAbsent(k, z -> new Style()).text = v.equals(p.id()) ? null : v;
            }
            case SUPPORT -> s.styles.computeIfAbsent(k, z -> new Style()).text = v.isBlank() ? null : v;
            case FREE -> ((Settings.Free) p.ref()).text = v;
            default -> {
                return;
            }
        }
        s.styles.values().removeIf(Style::isEmpty);
        refreshForms();
        apply(0);
    }

    private void editTextDialog(Renderer.Pick p) {
        switch (p.part()) {
            case BRANCH -> {
                if (p.node() != null && p.node().parent != null) annotate(p.tree(), p.node(), Settings.AnnType.BRANCH);
                return;
            }
            case NODE -> {
                if (p.node() != null) annotate(p.tree(), p.node(), Settings.AnnType.CLADE_LABEL);
                return;
            }
            case LINK, EVENT -> {
                return;
            }
            case FREE -> {
                if (((Settings.Free) p.ref()).kind == Settings.Free.Kind.ARROW) return;
            }
            default -> { }
        }
        String hint = switch (p.part()) {
            case TIP, DOT -> "Name shown for this taxon in every tree (*italic*, **bold**)";
            case TITLE -> "Title of tree " + Settings.LETTERS.charAt(p.tree());
            case SUBTITLE -> "Subtitle of tree " + Settings.LETTERS.charAt(p.tree());
            case ANNOTATION -> "Label text (*italic*, **bold**)";
            case LEGEND -> "Legend text";
            default -> "Text";
        };
        Object v = JOptionPane.showInputDialog(this, hint, "Edit text", JOptionPane.PLAIN_MESSAGE, null, null, textOf(p));
        if (v != null) setText(p, v.toString());
    }

    private void groupColour(Renderer.Pick p) {
        Settings.GroupStyle g = null;
        if (p.ref() instanceof Settings.GroupStyle gs) g = gs;
        else {
            Taxa.Info in = taxonOf(p);
            if (in == null && p.part() == Style.Part.LINK && p.node() != null) in = ses.info.get(p.node());
            if (in != null && in.group != null) g = s.group(in.group);
        }
        if (g == null) {
            JOptionPane.showMessageDialog(this, "This element has no group. Groups come from the mapping table or the Groups tab.");
            return;
        }
        Color c = JColorChooser.showDialog(this, "Colour of " + Taxa.plain(g.legend), g.colour);
        if (c == null) return;
        g.colour = c;
        groupModel.fireTableDataChanged();
        apply(0);
    }

    // ------------------------------------------------------------------ quick tree actions

    /** The selected node, or null with a hint in the status bar. */
    private Node selectedNode(String what) {
        Node n = canvas.selected;
        int t = canvas.selectedTree;
        if (n == null || t < 0 || ses.work[t] == null) {
            status.setText("Click a branch, node or tip first, then " + what);
            return null;
        }
        return n;
    }

    private void rotateSelected() {
        Node n = selectedNode("rotate it");
        if (n == null) return;
        if (n.isLeaf()) n = n.parent;
        if (n == null || n.children.size() < 2) return;
        n.reverseChildren();
        ses.manualRotations = true;
        ses.updateCrossings();
        changed();
    }

    private void ladderizeSelected() {
        Node n = selectedNode("ladderize it");
        if (n == null) return;
        if (n.isLeaf()) n = n.parent;
        if (n == null) return;
        Tree.ladderize(n, true);
        ses.manualRotations = true;
        ses.updateCrossings();
        changed();
    }

    /** Trees the size and drawing actions apply to: the selected tree, or every loaded tree. */
    private List<Integer> targetTrees() {
        int t = canvas.selectedTree;
        if (canvas.selected != null && t >= 0 && ses.work[t] != null) return List.of(t);
        return ses.drawn();
    }

    private void flipTrees() {
        for (int t : targetTrees()) flip(ses.work[t].root);
        ses.manualRotations = true;
        ses.updateCrossings();
        changed();
    }

    private static void flip(Node n) {
        n.reverseChildren();
        for (Node c : n.children) flip(c);
    }

    private void rootSelected() {
        Node n = selectedNode("root on it");
        if (n == null) return;
        int t = canvas.selectedTree;
        if (n == ses.work[t].root) return;
        ts(t).outgroup = taxaOf(n);
        refreshForms();
        apply(1);
    }

    private void collapseSelected() {
        Node n = selectedNode("collapse it");
        if (n == null) return;
        int t = canvas.selectedTree;
        if (n.isLeaf() || n == ses.work[t].root) return;
        addCollapse(t, n);
        select(null, -1);
        apply(1);
        status.setText("Branch collapsed; Tree \u203a Restore collapsed and deleted nodes brings it back");
    }

    private void restoreNodes() {
        for (int t : targetTrees()) ts(t).collapseClades = "";
        refreshForms();
        apply(1);
    }

    private void matchSelected() {
        Node n = selectedNode("order the other trees to match its tree");
        if (n == null) return;
        s.untangle = Settings.UntangleMethod.REFERENCE;
        s.referenceTree = canvas.selectedTree;
        s.tipOrderFile = "";
        s.ladderizeReference = false;
        refreshForms();
        untangleNow();
    }

    private void shadeSelected() {
        annotateSelected(Settings.AnnType.CLADE_SHADE);
    }

    private void annotateSelected(Settings.AnnType type) {
        Node n = selectedNode("choose " + type.toString().toLowerCase(Locale.ROOT));
        if (n == null) return;
        int t = canvas.selectedTree;
        if (type == Settings.AnnType.BRANCH && n == ses.work[t].root) return;
        annotate(t, n, type);
    }

    private void togglePhylogram() {
        List<Integer> tt = targetTrees();
        if (tt.isEmpty()) return;
        boolean to = !ts(tt.get(0)).phylogram;
        for (int t : tt) ts(t).phylogram = to;
        refreshForms();
        apply(0);
        boolean lengths = false;
        for (int t : tt) lengths |= ses.stats[t] != null && hasLengths(ses.work[t].root);
        status.setText((to ? "Phylogram" : "Cladogram") + (to && !lengths ? " (these trees have no branch lengths)" : ""));
    }

    private static boolean hasLengths(Node n) {
        for (Node d : n.preorder()) if (d.parent != null && !Double.isNaN(d.length) && d.length > 0) return true;
        return false;
    }

    private void resizeTrees(double f) {
        List<Integer> tt = targetTrees();
        if (tt.isEmpty()) return;
        for (int t : tt) ts(t).treeWidthMm = Math.max(5, Math.min(300, Math.round(ts(t).treeWidthMm * f * 2) / 2.0));
        refreshForms();
        apply(0);
        status.setText("Tree width " + mm(ts(tt.get(0)).treeWidthMm) + " mm" + (s.figureWidthMm > 0 ? "; the figure width stays at " + mm(s.figureWidthMm) + " mm" : ""));
    }

    private void resizeRows(double f) {
        s.rowHeightMm = Math.max(1, Math.min(20, Math.round(s.rowHeightMm * f * 10) / 10.0));
        refreshForms();
        apply(0);
        status.setText("Row height " + mm(s.rowHeightMm) + " mm");
    }

    private static String mm(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0);
    }

    private void resetSelectionFormat() {
        for (Renderer.Pick q : canvas.selectedPicks()) s.styles.remove(Style.key(q.part(), q.part() == Style.Part.LEGEND ? -1 : q.tree(), q.id()));
        apply(0);
    }

    private void showHidden() {
        s.styles.values().forEach(st -> st.hidden = false);
        s.styles.values().removeIf(Style::isEmpty);
        apply(0);
    }

    private void deleteSelection() {
        List<Renderer.Pick> sel = canvas.selectedPicks();
        if (sel.isEmpty()) return;
        int level = 0;
        for (Renderer.Pick p : sel) {
            switch (p.part()) {
                case TIP, DOT -> {
                    pruneTips(p.tree(), p.node());
                    level = 1;
                }
                case BRANCH -> {
                    if (p.node() == null) continue;
                    if (p.node().parent == null) continue;
                    pruneTips(p.tree(), p.node());
                    level = 1;
                }
                case NODE -> {
                    if (p.node() == null || p.node().parent == null || p.node().isLeaf()) continue;
                    addCollapse(p.tree(), p.node());
                    level = 1;
                }
                case ANNOTATION -> {
                    if (s.annotations.remove(p.ref())) continue;
                    hide(p);
                }
                case FREE -> {
                    s.free.remove(p.ref());
                    s.styles.remove(Style.key(Style.Part.FREE, -1, p.id()));
                }
                default -> hide(p);
            }
        }
        canvas.selection.clear();
        select(null, -1);
        refreshForms();
        apply(level);
    }

    private void addFree(Settings.Free.Kind kind, double x, double y, String text) {
        Settings.Free f = new Settings.Free();
        f.kind = kind;
        f.x = x;
        f.y = y;
        f.x2 = x + 28;
        f.y2 = y;
        f.text = text;
        s.free.add(f);
        canvas.selection.clear();
        canvas.selection.add(Style.Part.FREE + "\u0000-1\u0000" + f.id);
        apply(0);
        if (kind == Settings.Free.Kind.TEXT) inspector.focusText();
    }

    /** Adds the next free panel letter (a, b, c...) at the top left of the figure. */
    private void addPanelLetter() {
        Set<String> used = new HashSet<>();
        for (Settings.Free f : s.free) used.add(f.text);
        String letter = "a";
        for (char c = 'a'; c <= 'z'; c++) if (!used.contains(String.valueOf(c))) {
            letter = String.valueOf(c);
            break;
        }
        double[] c = canvas.figureCorner();
        Settings.Free f = new Settings.Free();
        f.x = c[0] - 14;
        f.y = c[1] + 9;
        f.text = letter;
        s.free.add(f);
        Style st = new Style();
        st.bold = true;
        st.size = 12;
        s.styles.put(Style.key(Style.Part.FREE, -1, f.id), st);
        apply(0);
    }

    /** An element was dragged on the figure. */
    private void dropped(Renderer.Pick p, double dx, double dy, int handle) {
        switch (p.part()) {
            case FREE -> {
                Settings.Free f = (Settings.Free) p.ref();
                if (handle != 2) {
                    f.x += dx;
                    f.y += dy;
                }
                if (handle != 1) {
                    f.x2 += dx;
                    f.y2 += dy;
                }
            }
            case TITLE, SUBTITLE, ANNOTATION -> {
                Style st = s.styles.computeIfAbsent(Style.key(p.part(), p.tree(), p.id()), z -> new Style());
                st.dx = st.offX() + dx;
                st.dy = st.offY() + dy;
            }
            case LEGEND -> {
                Style st = s.styles.computeIfAbsent(Style.key(Style.Part.LEGEND, -1, null), z -> new Style());
                st.dx = st.offX() + dx;
                st.dy = st.offY() + dy;
            }
            case TIP, BRANCH, NODE -> {
                if (!moveAmongSisters(p, dy)) return;
                ses.manualRotations = true;
                ses.updateCrossings();
                changed();
                return;
            }
            default -> {
                return;
            }
        }
        apply(0);
    }

    /** Moves a clade up or down among its sister clades, to where it was dropped. */
    private boolean moveAmongSisters(Renderer.Pick p, double dy) {
        Node n = p.node(), par = n.parent;
        if (par == null || par.children.size() < 2) return false;
        java.util.Map<Node, Double> y = new java.util.IdentityHashMap<>();
        for (Renderer.Pick q : canvas.picks())
            if (q.tree() == p.tree() && q.part() == Style.Part.BRANCH && q.node() != null && q.node().parent == par)
                y.put(q.node(), q.area().getBounds2D().getCenterY());
        if (!y.containsKey(n)) return false;
        double target = y.get(n) + dy;
        List<Node> others = new ArrayList<>(par.children);
        others.remove(n);
        int at = 0;
        for (Node c : others) if (y.getOrDefault(c, 0.0) < target) at++;
        if (par.children.indexOf(n) == at) return false;
        par.children.remove(n);
        par.children.add(at, n);
        return true;
    }

    private void hide(Renderer.Pick p) {
        s.styles.computeIfAbsent(Style.key(p.part(), p.part() == Style.Part.LEGEND ? -1 : p.tree(), p.id()), z -> new Style()).hidden = true;
    }

    private void pruneTips(int t, Node n) {
        if (n == null) return;
        String cur = ts(t).prune.strip();
        ts(t).prune = (cur.isEmpty() ? "" : cur + "; ") + taxaOf(n);
    }

    private void deleteClade(Renderer.Pick p) {
        pruneTips(p.tree(), p.node());
        canvas.selection.clear();
        select(null, -1);
        refreshForms();
        apply(1);
    }

    private void addCollapse(int t, Node n) {
        String id = Style.clade(n), cur = ts(t).collapseClades;
        if (!List.of(cur.split("\n")).contains(id)) ts(t).collapseClades = cur.isEmpty() ? id : cur + "\n" + id;
    }

    private void removeNode(Renderer.Pick p) {
        addCollapse(p.tree(), p.node());
        canvas.selection.clear();
        select(null, -1);
        apply(1);
    }

    private String taxaOf(Node n) {
        List<String> names = new ArrayList<>();
        for (Node l : n.leaves()) {
            Taxa.Info in = ses.info.get(l);
            names.add(in != null ? in.display : l.label);
        }
        return String.join("; ", names);
    }

    private JPopupMenu popup(Renderer.Hit h) {
        Node n = h.node();
        int t = h.tree();
        Tree tree = ses.work[t];
        JPopupMenu m = new JPopupMenu();
        JMenuItem head = new JMenuItem("Tree " + Settings.LETTERS.charAt(t) + (n.isLeaf() ? ": " + taxaOf(n) : ": clade of " + n.leafCount() + " tips"));
        head.setEnabled(false);
        m.add(head);
        m.addSeparator();
        if (!n.isLeaf()) {
            m.add(item("Rotate (flip children)", null, () -> {
                n.reverseChildren();
                ses.manualRotations = true;
                ses.updateCrossings();
                changed();
            }));
            m.add(item("Flip this tree upside down", null, () -> {
                flip(tree.root);
                ses.manualRotations = true;
                ses.updateCrossings();
                changed();
            }));
            m.add(item("Ladderize this clade", null, () -> {
                Tree.ladderize(n, true);
                ses.manualRotations = true;
                ses.updateCrossings();
                changed();
            }));
            m.add(item("Order other trees to match this one", null, () -> {
                s.untangle = Settings.UntangleMethod.REFERENCE;
                s.referenceTree = t;
                s.tipOrderFile = "";
                s.ladderizeReference = false;
                refreshForms();
                untangleNow();
            }));
            m.addSeparator();
        }
        if (n != tree.root) {
            m.add(item(n.isLeaf() ? "Root on this tip" : "Root on this branch", null, () -> {
                ts(t).outgroup = taxaOf(n);
                refreshForms();
                apply(1);
            }));
        }
        if (!n.isLeaf() && n != tree.root) {
            m.add(item("Collapse this branch", null, () -> {
                addCollapse(t, n);
                select(null, -1);
                apply(1);
                status.setText("Branch collapsed; Trees tab › Restore deleted nodes brings it back");
            }));
        }
        if (n.isLeaf()) {
            Taxa.Info in = ses.info.get(n);
            if (in != null) {
                m.add(item(in.highlighted ? "Remove highlight" : "Highlight taxon", null, () -> {
                    if (s.highlights.contains(in.key)) s.highlights.remove(in.key);
                    else s.highlights.add(in.key);
                    apply(1);
                }));
                m.add(item("Edit display name…", null, () -> {
                    String v = JOptionPane.showInputDialog(this, "Display name", in.display);
                    if (v == null) return;
                    s.displayOverrides.put(in.key, v);
                    apply(1);
                }));
                m.add(item("Set group…", null, () -> {
                    String v = JOptionPane.showInputDialog(this, "Group", in.group == null ? "" : in.group);
                    if (v == null) return;
                    s.groupOverrides.put(in.key, v.strip());
                    apply(1);
                }));
            }
            m.add(item("Prune this tip from tree " + Settings.LETTERS.charAt(t), null, () -> {
                String cur = ts(t).prune.strip();
                ts(t).prune = (cur.isEmpty() ? "" : cur + "; ") + taxaOf(n);
                refreshForms();
                apply(1);
            }));
        }
        m.addSeparator();
        if (n != tree.root) m.add(item("Highlight branch…", null, () -> annotate(t, n, Settings.AnnType.BRANCH)));
        m.add(item("Label clade…", null, () -> annotate(t, n, Settings.AnnType.CLADE_LABEL)));
        if (!n.isLeaf()) m.add(item("Colour clade…", null, () -> annotate(t, n, Settings.AnnType.CLADE_COLOUR)));
        m.add(item("Shade clade…", null, () -> annotate(t, n, Settings.AnnType.CLADE_SHADE)));
        m.add(item("Shading opacity…", null, this::shadingOpacity));
        if (n != tree.root) m.add(item("ILS test result…", null, () -> ilsDialog(t, n)));
        m.add(item("Remove annotations on this node", null, () -> {
            Renderer r = new Renderer(ses, null);
            r.render();
            Renderer.View v = r.viewOf.get(t);
            s.annotations.removeIf(a -> a.tree == t && v != null
                    && r.findClade(v, a.taxa, a.type == Settings.AnnType.BRANCH) == n);
            apply(0);
        }));
        m.addSeparator();
        m.add(item("Copy taxon names", null, () ->
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(taxaOf(n)), null)));
        return m;
    }

    /** Enter the percentage of simulated gene trees containing this branch, one value per simulation setting. */
    private void ilsDialog(int t, Node n) {
        JTextField vals = new JTextField(18);
        JComboBox<String> cls = new JComboBox<>(new String[]{"Automatic (threshold " + Settings.fmtPercent(s.ilsRareThreshold) + "%)",
                "Rare under ILS", "Compatible with ILS"});
        JPanel p = new JPanel(new GridLayout(0, 1, 4, 4));
        p.add(new JLabel("Simulated gene trees containing this branch (%), one value per setting, e.g. 0.13; 0.05; 0.02"));
        p.add(vals);
        p.add(new JLabel("Class"));
        p.add(cls);
        if (JOptionPane.showConfirmDialog(this, p, "ILS test result in tree " + Settings.LETTERS.charAt(t), JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        List<Double> v = new ArrayList<>();
        for (String x : vals.getText().split("[;,\\s]+")) {
            try {
                if (!x.isBlank()) v.add(Double.parseDouble(x.replace("%", "").strip()));
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        if (v.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No numbers found.");
            return;
        }
        Boolean flag = cls.getSelectedIndex() == 0 ? null : cls.getSelectedIndex() == 1;
        s.annotations.add(s.ilsAnnotation(t, taxaOf(n), v.stream().mapToDouble(Double::doubleValue).toArray(), flag));
        apply(0);
    }

    /** A shade colour not yet used by another shaded clade. */
    private Color nextShade() {
        Set<Color> used = new HashSet<>();
        for (Settings.Annotation a : s.annotations) if (a.type == Settings.AnnType.CLADE_SHADE) used.add(a.colour);
        for (Color c : Settings.PALETTE) if (!used.contains(c)) return c;
        return Settings.PALETTE[used.size() % Settings.PALETTE.length];
    }

    private void annotate(int t, Node n, Settings.AnnType type) {
        Settings.Annotation a = new Settings.Annotation();
        a.tree = t;
        a.type = type;
        a.taxa = taxaOf(n);
        a.colour = switch (type) {
            case CLADE_LABEL -> new Color(0x9A5410);
            case CLADE_COLOUR -> new Color(0x2166AC);
            case CLADE_SHADE -> nextShade();
            default -> new Color(0xB2182B);
        };
        JTextField text = new JTextField(type == Settings.AnnType.CLADE_COLOUR ? "" : "", 18);
        JTextField legend = new JTextField(18);
        JButton col = new JButton(Settings.hex(a.colour), Form.swatch(a.colour));
        col.addActionListener(e -> {
            Color c = JColorChooser.showDialog(this, "Colour", a.colour);
            if (c != null) {
                a.colour = c;
                col.setIcon(Form.swatch(c));
                col.setText(Settings.hex(c));
            }
        });
        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        if (type == Settings.AnnType.BRANCH || type == Settings.AnnType.CLADE_LABEL) {
            p.add(new JLabel(type == Settings.AnnType.BRANCH ? "Label on branch" : "Clade label"));
            p.add(text);
        }
        p.add(new JLabel("Colour"));
        p.add(col);
        if (type != Settings.AnnType.CLADE_LABEL) {
            p.add(new JLabel("Legend entry (optional)"));
            p.add(legend);
        }
        javax.swing.JSlider op = percentSlider(s.shadeAlphaStart);
        javax.swing.JCheckBox fade = new javax.swing.JCheckBox("Fade toward the connectors", true);
        if (type == Settings.AnnType.CLADE_SHADE) {
            p.add(new JLabel("Opacity"));
            p.add(op);
            p.add(new JLabel(""));
            p.add(fade);
        }
        int r = JOptionPane.showConfirmDialog(this, p, type.toString() + " in tree " + Settings.LETTERS.charAt(t), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return;
        a.text = text.getText();
        a.legend = legend.getText();
        if (type == Settings.AnnType.CLADE_SHADE) {
            double o = op.getValue() / 100.0;
            a.opacity = Math.abs(o - s.shadeAlphaStart) < 0.005 ? Double.NaN : o;
            a.fade = fade.isSelected();
        }
        s.annotations.add(a);
        apply(0);
    }

    private static javax.swing.JSlider percentSlider(double v) {
        javax.swing.JSlider sl = new javax.swing.JSlider(0, 100, (int) Math.round(Math.max(0, Math.min(1, v)) * 100));
        sl.setMajorTickSpacing(25);
        sl.setPaintTicks(true);
        java.util.Hashtable<Integer, JLabel> lab = new java.util.Hashtable<>();
        for (int i = 0; i <= 100; i += 50) lab.put(i, new JLabel(i + "%"));
        sl.setLabelTable(lab);
        sl.setPaintLabels(true);
        return sl;
    }

    /** The clade shading that colours the selected node or tip: the smallest shaded clade that holds it. */
    private Settings.Annotation selectedShade() {
        Node n = canvas.selected;
        int t = canvas.selectedTree;
        if (n == null || t < 0 || ses.work[t] == null) return null;
        Settings.Annotation best = null;
        int size = Integer.MAX_VALUE;
        for (Settings.Annotation a : s.annotations) {
            if (a.type != Settings.AnnType.CLADE_SHADE || a.tree != t) continue;
            Node c = Renderer.findClade(ses, ses.work[t], a.taxa, false);
            if (c == null) continue;
            boolean inside = false;
            for (Node x = n; x != null; x = x.parent) if (x == c) inside = true;
            if (inside && c.leafCount() <= size) {
                best = a;
                size = c.leafCount();
            }
        }
        return best;
    }

    /** Opens the shading section of the Format panel. */
    private void shadingOpacity() {
        inspector.openShading();
    }

    // ------------------------------------------------------------------ help and about

    private void guide() {
        String html = """
                <html><body style='font-family:sans-serif;width:520px'>
                <h2>TangleTree quick guide</h2>
                <p><b>1. Trees.</b> Open two or three Newick or NEXUS trees (File &rsaquo; Open tree A/B/C, or drop files on the window).
                A is drawn on the left, B on the right (or in the middle when C is loaded). Node labels are read as support;
                for IQ-TREE <code>SH-aLRT/UFBoot</code> labels choose which value to use.</p>
                <p><b>2. Rooting and collapsing.</b> Give outgroup taxa per tree. Support stays attached to its split when the tree is rerooted,
                so values never move to the wrong node. Branches below the weak threshold can be collapsed.</p>
                <p><b>3. Names and groups.</b> Load a mapping table (<code>label, display, group, highlight</code>) or derive names and groups
                from the raw labels with a regex (e.g. <code>\\d+_S_(\\w{3})_(.+)_S\\d+</code>, display <code>$2</code>, group <code>$1</code>).
                Colours, shades and legend names are set in the Groups tab.</p>
                <p><b>4. Many to many.</b> A <code>match</code> column in the mapping table (keys separated by |) or an association table
                connects one tip to several (accessions and species, parasites and hosts, gene copies).</p>
                <p><b>5. Untangling.</b> Each tree is reordered exactly against its fixed neighbours; with all trees free, exact steps alternate
                between trees with random restarts. Choose fewest crossings or least displacement. Right-click any node to rotate it by hand.</p>
                <p><b>6. Comparing.</b> File &rsaquo; Tree distances and conflicts lists RF, information theoretic RF, clustering information and
                quartet distances. The Compare tab colours branches by conflict with another tree. File &rsaquo; Cophylogeny tests runs ParaFit, PACo
                and event-based reconciliation on each pair; connectors can then be coloured by link and events marked on the parasite tree.</p>
                <p><b>Click to format.</b> Every part of the figure can be clicked: names, branches, nodes, support values, connectors,
                clade and branch labels, titles, legend entries and reconciliation events. The Format panel on the right changes colour, font,
                size, weight, slant, line width and dashes for the selection, for this taxon or clade in every tree, or for every element of
                the kind. Shift-click selects several, double-click edits text (names, labels, titles, legend), right-click gives quick colours
                and tree edits, and Delete removes tips, clades or nodes or hides the rest. Ctrl+Z undoes.</p>
                <p><b>7. Display.</b> Write <code>*italic*</code> in names, show data columns (<code>year:heat; country</code>), draw dated trees on a
                time axis, collapse single-group clades into triangles, and type in Find or hover a tip to trace it across trees.</p>
                <p><b>8. Output.</b> PDF (embedded fonts), SVG, PNG and TIFF; File &rsaquo; Methods and caption text writes both from the settings.
                Undo and redo cover every change. Save the project to keep every option and the tip order.</p>
                </body></html>""";
        JEditorPane ep = new JEditorPane("text/html", html);
        ep.setEditable(false);
        ep.setCaretPosition(0);
        JScrollPane sp = new JScrollPane(ep);
        sp.setPreferredSize(new Dimension(600, 520));
        JOptionPane.showMessageDialog(this, sp, "Quick guide", JOptionPane.PLAIN_MESSAGE);
    }

    private void about() {
        JDialog d = new JDialog(this, "About " + TangleTree.NAME, true);
        JPanel p = new JPanel(new BorderLayout(18, 0));
        p.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 26));
        p.add(new JLabel(new ImageIcon(Logo.image(128))), BorderLayout.WEST);
        JLabel txt = new JLabel("<html><div style='width:300px'>"
                + "<span style='font-size:20px'><b>" + TangleTree.NAME + "</b></span><br>"
                + "Version " + TangleTree.VERSION + "<br><br>"
                + TangleTree.TITLE + "<br><br>"
                + TangleTree.AUTHOR + "<br>Museomics Research Group, Finnish Museum of Natural History<br>"
                + "Department of Organismal and Evolutionary Biology<br>Faculty of Biological and Environmental Sciences<br>University of Helsinki<br><br>"
                + "<span style='color:#666'>github.com/Pangolin69/TangleTree<br>MIT License<br>Java " + System.getProperty("java.version") + "</span></div></html>");
        p.add(txt, BorderLayout.CENTER);
        JButton ok = new JButton("Close");
        ok.addActionListener(e -> d.dispose());
        JPanel south = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        south.add(ok);
        d.getContentPane().add(p, BorderLayout.CENTER);
        d.getContentPane().add(south, BorderLayout.SOUTH);
        d.pack();
        d.setResizable(false);
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    // ------------------------------------------------------------------ drag and drop

    private final class DropHandler extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport ts) {
            return ts.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport ts) {
            try {
                List<File> files = (List<File>) ts.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                for (File f : files) {
                    if (f.getName().toLowerCase(Locale.ROOT).endsWith(".tangle")) {
                        openProject(f.toPath());
                        return true;
                    }
                }
                for (File f : files) {
                    int slot = -1;
                    for (int i = 0; i < Settings.MAX_TREES; i++) if (ses.raw[i] == null) { slot = i; break; }
                    if (slot < 0) break;
                    loadTree(slot, f.getAbsolutePath());
                }
                apply(2);
                return true;
            } catch (Exception ex) {
                return false;
            }
        }
    }

    // ------------------------------------------------------------------ tables

    private static final class ColourRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean f, int r, int c) {
            super.getTableCellRendererComponent(t, "", sel, f, r, c);
            Color col = (Color) v;
            setIcon(Form.swatch(col));
            setText(col == null ? "none" : Settings.hex(col));
            return this;
        }
    }

    private final class TaxaModel extends AbstractTableModel {
        List<Taxa.Info> rows = new ArrayList<>();
        final String[] cols = {"Tip label (key)", "Display name", "Group", "Bold", "A", "B", "C"};

        void reload() {
            rows = new ArrayList<>(ses.allTaxa.values());
            fireTableDataChanged();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c >= 3 ? Boolean.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { return c >= 1 && c <= 3; }

        @Override
        public Object getValueAt(int r, int c) {
            Taxa.Info in = rows.get(r);
            boolean[] p = ses.presence.get(in.key);
            return switch (c) {
                case 0 -> in.key;
                case 1 -> in.display;
                case 2 -> in.group == null ? "" : in.group;
                case 3 -> in.highlighted;
                default -> p != null && p[c - 4];
            };
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            Taxa.Info in = rows.get(r);
            if (c == 1) {
                String base = ses.taxa.baseDisplay(in.raw);
                if (v.toString().equals(base)) s.displayOverrides.remove(in.key);
                else s.displayOverrides.put(in.key, v.toString());
            } else if (c == 2) {
                s.groupOverrides.put(in.key, v.toString().strip());
            } else if (c == 3) {
                if ((Boolean) v) s.highlights.add(in.key);
                else s.highlights.remove(in.key);
            }
            SwingUtilities.invokeLater(() -> apply(1));
        }
    }

    private final class GroupModel extends AbstractTableModel {
        final String[] cols = {"Group", "Legend text", "Colour", "Shade", "Legend"};

        @Override public int getRowCount() { return s.groups.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 2 || c == 3 ? Color.class : c == 4 ? Boolean.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { return c == 1 || c == 4; }

        @Override
        public Object getValueAt(int r, int c) {
            Settings.GroupStyle g = s.groups.get(r);
            return switch (c) {
                case 0 -> g.name;
                case 1 -> g.legend;
                case 2 -> g.colour;
                case 3 -> g.shade;
                default -> g.inLegend;
            };
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            Settings.GroupStyle g = s.groups.get(r);
            if (c == 1) g.legend = v.toString();
            if (c == 4) g.inLegend = (Boolean) v;
            changed();
        }
    }

    private final class AnnModel extends AbstractTableModel {
        final String[] cols = {"Tree", "Type", "Taxa", "Text", "Colour", "Legend", "Width", "Opacity %"};

        @Override public int getRowCount() { return s.annotations.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Class<?> getColumnClass(int c) { return c == 4 ? Color.class : c >= 6 ? Double.class : c == 1 ? Settings.AnnType.class : String.class; }
        @Override public boolean isCellEditable(int r, int c) { return c != 4; }

        @Override
        public Object getValueAt(int r, int c) {
            Settings.Annotation a = s.annotations.get(r);
            return switch (c) {
                case 0 -> Settings.LETTERS.charAt(a.tree) + "";
                case 1 -> a.type;
                case 2 -> a.taxa;
                case 3 -> a.text;
                case 4 -> a.colour;
                case 5 -> a.legend;
                case 7 -> a.type != Settings.AnnType.CLADE_SHADE ? null : (double) Math.round(a.shadeAlpha(s)[0] * 100);
                default -> a.widthPt;
            };
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            Settings.Annotation a = s.annotations.get(r);
            switch (c) {
                case 0 -> a.tree = Math.max(0, Settings.LETTERS.indexOf(v.toString()));
                case 1 -> a.type = (Settings.AnnType) v;
                case 2 -> a.taxa = v.toString();
                case 3 -> a.text = v.toString();
                case 5 -> a.legend = v.toString();
                case 6 -> a.widthPt = v instanceof Number nb ? nb.doubleValue() : Settings.parseD(v.toString(), a.widthPt);
                case 7 -> a.opacity = v == null ? Double.NaN : Math.max(0, Math.min(100, v instanceof Number nb ? nb.doubleValue()
                        : Settings.parseD(v.toString(), 100 * a.shadeAlpha(s)[0]))) / 100;
                default -> { }
            }
            changed();
        }
    }
}
