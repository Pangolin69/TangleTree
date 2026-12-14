package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** A rooted tree with the editing operations TangleTree needs. */
final class Tree {
    Node root;
    String name = "";

    Tree(Node root) {
        this.root = root;
    }

    Tree copy() {
        Tree t = new Tree(root.copy());
        t.name = name;
        return t;
    }

    List<Node> leaves() {
        return root.leaves();
    }

    List<Node> internalNodes() {
        List<Node> out = new ArrayList<>();
        for (Node n : root.preorder()) if (!n.isLeaf()) out.add(n);
        return out;
    }

    /** Support from a [&key=value] comment, e.g. posterior from TreeAnnotator. */
    void parseSupport(String key) {
        for (Node n : root.preorder()) {
            n.support = Double.NaN;
            if (n.isLeaf()) continue;
            double[] v = NewickIO.numbers(n.attr(key));
            if (v.length > 0) n.support = v[0];
        }
    }

    /**
     * Internal labels written as annotation lists, such as ASTRAL's '[q1=0.41;pp1=0.62;...]', become node
     * annotations, so their values can be read by key. Returns how many labels were converted.
     */
    int labelsToAttributes() {
        int n = 0;
        for (Node nd : root.preorder()) {
            if (nd.isLeaf() || nd.label == null) continue;
            String l = nd.label.strip();
            if (l.startsWith("[") && l.endsWith("]")) l = l.substring(1, l.length() - 1);
            if (l.startsWith("&")) l = l.substring(1);
            if (!l.contains("=")) continue;
            boolean ok = true;
            java.util.Map<String, String> kv = new java.util.LinkedHashMap<>();
            for (String part : l.split("[;,](?![^{]*})")) {
                int e = part.indexOf('=');
                if (e <= 0) {
                    if (!part.isBlank()) ok = false;
                    continue;
                }
                kv.put(part.substring(0, e).strip(), part.substring(e + 1).strip());
            }
            if (!ok || kv.isEmpty()) continue;
            for (java.util.Map.Entry<String, String> e : kv.entrySet()) if (nd.attr(e.getKey()) == null) nd.putAttr(e.getKey(), e.getValue());
            nd.label = null;
            n++;
        }
        return n;
    }

    boolean hasSupport() {
        for (Node n : root.preorder()) if (!n.isLeaf() && n != root && !Double.isNaN(n.support)) return true;
        return false;
    }

    /** Number of values in a/b/c node labels (1 for plain numbers, 0 when there are none). */
    int labelParts() {
        for (Node n : root.preorder()) {
            if (n.isLeaf() || n.label == null || n.label.isBlank()) continue;
            return n.label.trim().split("/").length;
        }
        return 0;
    }

    /** Parse support values from the internal labels. component: 0 = last, 1 = first, 2 = second ... */
    void parseSupport(int component) {
        for (Node n : root.preorder()) {
            n.support = Double.NaN;
            if (n.isLeaf() || n.label == null || n.label.isBlank()) continue;
            String[] parts = n.label.trim().split("/");
            int i = component <= 0 ? parts.length - 1 : component - 1;
            if (i < 0 || i >= parts.length) continue;
            try {
                n.support = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                n.support = Double.NaN;
            }
        }
    }

    /** Remove the leaves that match, then clean up empty and unary nodes. Returns how many were removed. */
    int prune(Predicate<Node> drop) {
        int removed = 0;
        for (Node leaf : leaves()) {
            if (!drop.test(leaf)) continue;
            removed++;
            Node p = leaf.parent;
            if (p == null) { // single-tip tree
                continue;
            }
            p.children.remove(leaf);
            leaf.parent = null;
            // remove now-empty ancestors
            while (p != null && p.children.isEmpty()) {
                Node gp = p.parent;
                if (gp != null) gp.children.remove(p);
                else root = null;
                p = gp;
            }
        }
        if (root == null) return removed;
        suppressUnifurcations();
        return removed;
    }

    void suppressUnifurcations() {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Node n : root.postorder()) {
                if (n.children.size() != 1) continue;
                Node c = n.children.get(0);
                if (n == root) {
                    c.parent = null;
                    c.length = Double.NaN;
                    root = c;
                } else {
                    Node p = n.parent;
                    int i = p.children.indexOf(n);
                    p.children.set(i, c);
                    c.parent = p;
                    c.length = sum(c.length, n.length);
                    // n and c now describe the same split: keep the higher support (and its label)
                    if (Double.isNaN(c.support) || (!Double.isNaN(n.support) && n.support > c.support)) {
                        c.support = n.support;
                        if (!c.isLeaf() && n.label != null && !n.label.isBlank()) c.label = n.label;
                        if (n.attrs != null) c.attrs = n.attrs;
                    }
                }
                changed = true;
                break;
            }
        }
    }

    private static double sum(double a, double b) {
        if (Double.isNaN(a)) return b;
        if (Double.isNaN(b)) return a;
        return a + b;
    }

    /**
     * Reroot on the edge above u. Support stays attached to its split: when an edge
     * changes direction, the value moves to the node that is now below that edge.
     */
    void rerootAbove(Node u) {
        if (u == null || u == root || u.parent == null) return;
        Node p = u.parent;
        if (p == root && root.children.size() == 2) {
            // already rooted on this edge; put u first
            root.children.remove(u);
            root.children.add(0, u);
            return;
        }
        Node newRoot = new Node();
        double half = Double.isNaN(u.length) ? Double.NaN : u.length / 2;
        p.children.remove(u);
        u.length = half;
        newRoot.add(u);
        Node prev = newRoot;
        Node cur = p;
        double carriedLen = half;
        double carriedSup = Double.NaN; // the root edge on the ingroup side shows no duplicate support
        String carriedLab = null;
        java.util.Map<String, String> carriedAttrs = null;
        while (cur != null) {
            Node next = cur.parent;
            double curLen = cur.length;
            double curSup = cur.support;
            String curLab = cur.label;
            java.util.Map<String, String> curAttrs = cur.attrs;
            if (next != null) next.children.remove(cur);
            cur.parent = null;
            prev.add(cur);
            cur.length = carriedLen;
            cur.support = carriedSup;
            cur.label = cur.isLeaf() ? cur.label : carriedLab;
            if (!cur.isLeaf()) cur.attrs = carriedAttrs;
            carriedLen = curLen;
            carriedSup = curSup;
            carriedLab = curLab;
            carriedAttrs = curAttrs;
            prev = cur;
            cur = next;
        }
        root = newRoot;
        // the old root may now be unary
        suppressUnifurcations();
    }

    /** Root with the given outgroup leaves. Returns null on success, otherwise a warning text. */
    String rootWithOutgroup(Collection<Node> og) {
        if (og.isEmpty()) return "outgroup taxa not found";
        if (og.size() == 1) {
            rerootAbove(og.iterator().next());
            return null;
        }
        Set<Node> ogSet = new HashSet<>(og);
        Node m = mrca(og);
        if (m == root) {
            for (Node l : leaves()) {
                if (!ogSet.contains(l)) {
                    rerootAbove(l);
                    break;
                }
            }
            m = mrca(og);
        }
        if (m == root) return "outgroup could not be placed";
        String warn = m.leafCount() == ogSet.size() ? null : "outgroup is not monophyletic; rooted on its MRCA";
        rerootAbove(m);
        return warn;
    }

    static Node mrca(Collection<Node> nodes) {
        Node first = null;
        for (Node n : nodes) {
            first = n;
            break;
        }
        if (first == null) return null;
        List<Node> path = new ArrayList<>();
        for (Node p = first; p != null; p = p.parent) path.add(p);
        int best = 0;
        for (Node n : nodes) {
            Set<Node> anc = new HashSet<>();
            for (Node p = n; p != null; p = p.parent) anc.add(p);
            while (!anc.contains(path.get(best))) best++;
        }
        return path.get(best);
    }

    /** Collapse internal edges whose support is below the threshold. Returns the number collapsed. */
    int collapseBelow(double threshold) {
        int n = 0;
        for (Node nd : root.postorder()) {
            if (nd == root || nd.isLeaf() || Double.isNaN(nd.support) || nd.support >= threshold) continue;
            collapse(nd);
            n++;
        }
        return n;
    }

    /** Collapse the edge above nd: its children join its parent in its place. */
    void collapse(Node nd) {
        if (nd == root || nd.isLeaf()) return;
        Node p = nd.parent;
        int i = p.children.indexOf(nd);
        p.children.remove(i);
        nd.parent = null;
        for (Node c : nd.children) {
            c.length = sum(c.length, nd.length);
            p.add(i++, c);
        }
        nd.children.clear();
    }

    /** Ladderize: smaller clades first (on top) when smallFirst is true. */
    static void ladderize(Node sub, boolean smallFirst) {
        for (Node n : sub.postorder()) {
            if (n.isLeaf()) continue;
            Comparator<Node> cmp = Comparator.comparingInt(Node::leafCount);
            if (!smallFirst) cmp = cmp.reversed();
            n.children.sort(cmp);
        }
    }

    double maxRootToTip() {
        double best = 0;
        for (Node l : leaves()) best = Math.max(best, depth(l));
        return best;
    }

    static double depth(Node n) {
        double d = 0;
        for (Node p = n; p.parent != null; p = p.parent) if (!Double.isNaN(p.length)) d += p.length;
        return d;
    }

    boolean hasBranchLengths() {
        for (Node n : root.preorder()) if (n != root && !Double.isNaN(n.length) && n.length > 0) return true;
        return false;
    }
}
