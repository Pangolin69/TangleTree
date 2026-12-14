package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Small form builder that binds controls to settings fields. Change levels:
 * 0 = redraw, 1 = rebuild trees keeping the tip order, 2 = rebuild and untangle.
 */
final class Form extends JPanel implements javax.swing.Scrollable {
    private final IntConsumer changed;
    private final List<Runnable> refreshers = new ArrayList<>();
    private boolean updating;
    private int row;

    Form(IntConsumer changed) {
        super(new GridBagLayout());
        this.changed = changed;
        setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return 16; }
    @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return 160; }
    /** Always as wide as the panel, so long labels never push the fields out of view. */
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() { return false; }

    private void fire(int level) {
        if (!updating) changed.accept(level);
    }

    void refresh() {
        updating = true;
        try {
            refreshers.forEach(Runnable::run);
        } finally {
            updating = false;
        }
    }

    private GridBagConstraints gc(int x, int w, double wx) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = x;
        c.gridy = row;
        c.gridwidth = w;
        c.weightx = wx;
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 2, 2, 2);
        return c;
    }

    void section(String title) {
        JLabel l = new JLabel(title);
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        l.setBorder(BorderFactory.createEmptyBorder(row == 0 ? 0 : 10, 0, 2, 0));
        add(l, gc(0, 2, 1));
        row++;
    }

    void note(String text) {
        JLabel l = new JLabel("<html><div style='width:230px;color:#666'>" + text + "</div></html>");
        l.setFont(l.getFont().deriveFont(l.getFont().getSize2D() - 1f));
        add(l, gc(0, 2, 1));
        row++;
    }

    private void addRow(String label, JComponent c, String tip) {
        JLabel l = new JLabel(label);
        l.setHorizontalAlignment(SwingConstants.LEFT);
        if (tip != null) {
            l.setToolTipText(tip);
            c.setToolTipText(tip);
        }
        l.setMinimumSize(new Dimension(40, l.getPreferredSize().height));
        c.setMinimumSize(new Dimension(60, c.getPreferredSize().height));
        c.setPreferredSize(new Dimension(Math.min(c.getPreferredSize().width, 170), c.getPreferredSize().height));
        add(l, gc(0, 1, 0));
        add(c, gc(1, 1, 1));
        row++;
    }

    void full(JComponent c) {
        add(c, gc(0, 2, 1));
        row++;
    }

    void filler() {
        GridBagConstraints c = gc(0, 2, 1);
        c.weighty = 1;
        c.fill = GridBagConstraints.BOTH;
        add(new JPanel(), c);
        row++;
    }

    JSpinner number(String label, double min, double max, double step, DoubleSupplier get, DoubleConsumer set, int level, String tip) {
        SpinnerNumberModel m = new SpinnerNumberModel(clamp(get.getAsDouble(), min, max), min, max, step);
        JSpinner sp = new JSpinner(m);
        String pattern = step >= 1 ? "0" : step >= 0.1 ? "0.0#" : "0.00#";
        sp.setEditor(new JSpinner.NumberEditor(sp, pattern));
        sp.setPreferredSize(new Dimension(80, sp.getPreferredSize().height));
        sp.addChangeListener(e -> {
            set.accept(((Number) sp.getValue()).doubleValue());
            fire(level);
        });
        refreshers.add(() -> sp.setValue(clamp(get.getAsDouble(), min, max)));
        addRow(label, sp, tip);
        return sp;
    }

    private static double clamp(double v, double a, double b) {
        return Math.max(a, Math.min(b, v));
    }

    JCheckBox check(String label, BooleanSupplier get, Consumer<Boolean> set, int level, String tip) {
        JCheckBox cb = new JCheckBox(label, get.getAsBoolean());
        cb.addActionListener(e -> {
            set.accept(cb.isSelected());
            fire(level);
        });
        if (tip != null) cb.setToolTipText(tip);
        refreshers.add(() -> cb.setSelected(get.getAsBoolean()));
        full(cb);
        return cb;
    }

    <E> JComboBox<E> combo(String label, E[] values, Supplier<E> get, Consumer<E> set, int level, String tip) {
        JComboBox<E> cb = new JComboBox<>(values);
        cb.setSelectedItem(get.get());
        cb.addActionListener(e -> {
            @SuppressWarnings("unchecked")
            E v = (E) cb.getSelectedItem();
            if (v != null) set.accept(v);
            fire(level);
        });
        refreshers.add(() -> cb.setSelectedItem(get.get()));
        addRow(label, cb, tip);
        return cb;
    }

    JTextField text(String label, Supplier<String> get, Consumer<String> set, int level, String tip) {
        JTextField tf = new JTextField(get.get(), 14);
        Timer t = new Timer(500, e -> fire(level));
        t.setRepeats(false);
        tf.getDocument().addDocumentListener(new DocumentListener() {
            void go() {
                if (updating) return;
                set.accept(tf.getText());
                t.restart();
            }
            @Override public void insertUpdate(DocumentEvent e) { go(); }
            @Override public void removeUpdate(DocumentEvent e) { go(); }
            @Override public void changedUpdate(DocumentEvent e) { go(); }
        });
        refreshers.add(() -> {
            if (!tf.getText().equals(get.get())) tf.setText(get.get());
        });
        addRow(label, tf, tip);
        return tf;
    }

    JButton colour(String label, Supplier<Color> get, Consumer<Color> set, int level) {
        JButton b = new JButton();
        b.setIcon(swatch(get.get()));
        b.setText(Settings.hex(get.get()));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.addActionListener(e -> {
            Color c = JColorChooser.showDialog(this, label, get.get());
            if (c != null) {
                set.accept(c);
                b.setIcon(swatch(c));
                b.setText(Settings.hex(c));
                fire(level);
            }
        });
        refreshers.add(() -> {
            b.setIcon(swatch(get.get()));
            b.setText(Settings.hex(get.get()));
        });
        addRow(label, b, null);
        return b;
    }

    void file(String label, Supplier<String> get, Consumer<String> set, int level, String tip) {
        JPanel p = new JPanel(new java.awt.BorderLayout(4, 0));
        JTextField tf = new JTextField(get.get(), 12);
        tf.setEditable(false);
        JButton browse = new JButton("…");
        JButton clear = new JButton("×");
        browse.setMargin(new Insets(1, 6, 1, 6));
        clear.setMargin(new Insets(1, 6, 1, 6));
        browse.addActionListener(e -> {
            JFileChooser fc = MainFrame.chooser();
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                MainFrame.remember(fc);
                set.accept(fc.getSelectedFile().getAbsolutePath());
                tf.setText(get.get());
                fire(level);
            }
        });
        clear.addActionListener(e -> {
            set.accept("");
            tf.setText("");
            fire(level);
        });
        JPanel btns = new JPanel(new java.awt.GridLayout(1, 2, 2, 0));
        btns.add(browse);
        btns.add(clear);
        p.add(tf, java.awt.BorderLayout.CENTER);
        p.add(btns, java.awt.BorderLayout.EAST);
        refreshers.add(() -> tf.setText(get.get()));
        addRow(label, p, tip);
    }

    void buttons(Component... cs) {
        JPanel p = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 4, 0));
        for (Component c : cs) p.add(c);
        full(p);
    }

    static Icon swatch(Color c) {
        return new Icon() {
            @Override
            public void paintIcon(Component comp, java.awt.Graphics g, int x, int y) {
                g.setColor(c == null ? Color.WHITE : c);
                g.fillRect(x, y, 14, 14);
                g.setColor(Color.GRAY);
                g.drawRect(x, y, 13, 13);
            }
            @Override public int getIconWidth() { return 14; }
            @Override public int getIconHeight() { return 14; }
        };
    }
}
