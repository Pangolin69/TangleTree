package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Undo and redo: snapshots of the settings and the drawn trees after every change. */
final class History {
    static final int MAX = 80;
    static final long COALESCE_MS = 700;

    private static final class Snap {
        Settings settings;
        Tree[] raw = new Tree[Settings.MAX_TREES], rooted = new Tree[Settings.MAX_TREES], resolved = new Tree[Settings.MAX_TREES], work = new Tree[Settings.MAX_TREES];
        Map<Node, Taxa.Info> info;
        List<Map<String, Taxa.Info>> byRaw = new ArrayList<>();
        Map<String, Taxa.Info> allTaxa;
        Map<String, boolean[]> presence;
        Session.Stats[] stats;
        List<Set<String>> moving = new ArrayList<>();
        long[] crossings;
        double[] displacement;
        boolean manualRotations;
        int manualCollapses;
        Taxa taxa;
        List<Settings.Annotation> ils;
        long time;
        String label;
    }

    private final List<Snap> list = new ArrayList<>();
    private int pos = -1;

    void clear() {
        list.clear();
        pos = -1;
    }

    boolean canUndo() {
        return pos > 0;
    }

    boolean canRedo() {
        return pos + 1 < list.size();
    }

    String undoLabel() {
        return canUndo() ? list.get(pos).label : "";
    }

    String redoLabel() {
        return canRedo() ? list.get(pos + 1).label : "";
    }

    /** Record the current state; quick successive edits (e.g. a spinner held down) merge into one step. */
    void record(Session ses, String label) {
        Snap s = snap(ses);
        s.label = label;
        while (list.size() > pos + 1) list.remove(list.size() - 1);
        if (pos >= 0 && s.time - list.get(pos).time < COALESCE_MS && label.equals(list.get(pos).label) && pos > 0) {
            list.set(pos, s);
            return;
        }
        list.add(s);
        pos = list.size() - 1;
        while (list.size() > MAX) {
            list.remove(0);
            pos--;
        }
    }

    /** Settings to use after the undo (the session is restored in place); null when nothing to undo. */
    Settings undo(Session ses) {
        if (!canUndo()) return null;
        pos--;
        return restore(list.get(pos), ses);
    }

    Settings redo(Session ses) {
        if (!canRedo()) return null;
        pos++;
        return restore(list.get(pos), ses);
    }

    private static Snap snap(Session ses) {
        Snap s = new Snap();
        s.time = System.currentTimeMillis();
        s.settings = ses.s.copy();
        s.info = new IdentityHashMap<>(ses.info);
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            s.raw[i] = ses.raw[i];
            s.rooted[i] = ses.rooted[i];
            s.resolved[i] = ses.resolved[i];
            if (ses.work[i] != null) s.work[i] = copyMapped(ses.work[i], ses.info, s.info);
        }
        for (Map<String, Taxa.Info> m : ses.byRaw) s.byRaw.add(new HashMap<>(m));
        s.allTaxa = new LinkedHashMap<>(ses.allTaxa);
        s.presence = new HashMap<>(ses.presence);
        s.stats = ses.stats.clone();
        for (Set<String> m : ses.moving) s.moving.add(new java.util.HashSet<>(m));
        s.crossings = ses.crossings.clone();
        s.displacement = ses.displacement.clone();
        s.manualRotations = ses.manualRotations;
        s.manualCollapses = ses.manualCollapses;
        s.taxa = ses.taxa;
        s.ils = new ArrayList<>(ses.ilsAnnotations);
        return s;
    }

    private static Settings restore(Snap s, Session ses) {
        Settings settings = s.settings.copy();
        ses.s = settings;
        ses.info.clear();
        Map<Node, Taxa.Info> info = new IdentityHashMap<>(s.info);
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            ses.raw[i] = s.raw[i];
            ses.rooted[i] = s.rooted[i];
            ses.resolved[i] = s.resolved[i];
            // copy again so later edits do not change the stored snapshot
            ses.work[i] = s.work[i] == null ? null : copyMapped(s.work[i], s.info, info);
        }
        ses.info.putAll(info);
        for (int i = 0; i < Settings.MAX_TREES; i++) {
            ses.byRaw[i].clear();
            ses.byRaw[i].putAll(s.byRaw.get(i));
        }
        ses.allTaxa.clear();
        ses.allTaxa.putAll(s.allTaxa);
        ses.presence.clear();
        ses.presence.putAll(s.presence);
        System.arraycopy(s.stats, 0, ses.stats, 0, 3);
        System.arraycopy(s.crossings, 0, ses.crossings, 0, 2);
        System.arraycopy(s.displacement, 0, ses.displacement, 0, 2);
        ses.manualRotations = s.manualRotations;
        ses.manualCollapses = s.manualCollapses;
        ses.taxa = s.taxa;
        ses.ilsAnnotations.clear();
        ses.ilsAnnotations.addAll(s.ils);
        Compare.annotate(ses);
        return settings;
    }

    /** Copy a tree and give the copies of its tips the same tip information. */
    private static Tree copyMapped(Tree t, Map<Node, Taxa.Info> from, Map<Node, Taxa.Info> to) {
        Tree c = t.copy();
        List<Node> a = t.root.preorder(), b = c.root.preorder();
        for (int i = 0; i < a.size(); i++) {
            Taxa.Info in = from.get(a.get(i));
            if (in != null) to.put(b.get(i), in);
        }
        return c;
    }
}
