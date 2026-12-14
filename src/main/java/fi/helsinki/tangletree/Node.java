package fi.helsinki.tangletree;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * A tree node. Support values belong to the edge above the node (the split it
 * defines), so they survive rerooting.
 */
final class Node {
    Node parent;
    final List<Node> children = new ArrayList<>();
    /** Tip name, or the raw internal label (support string) as read from the file. */
    String label;
    /** Branch length of the edge above this node; NaN when absent. */
    double length = Double.NaN;
    /** Parsed support of the edge above this node; NaN when absent. */
    double support = Double.NaN;
    /** Key/value annotations from [&...] or [&&NHX:...] comments (BEAST, TreeAnnotator, NHX). */
    java.util.Map<String, String> attrs;
    /** Members of a group collapsed into a triangle (display only); null for ordinary nodes. */
    List<Node> wedge;
    /** Cladogram depth and greatest branch-length depth of a collapsed group (for drawing its triangle). */
    int wedgeDepth;
    /** The original clade a triangle stands for (kept so processed trees can be written in full). */
    Node wedgeClade;
    double wedgeLength;

    String attr(String key) {
        return attrs == null ? null : attrs.get(key);
    }

    void putAttr(String key, String value) {
        if (attrs == null) attrs = new java.util.LinkedHashMap<>();
        attrs.put(key, value);
    }

    boolean isLeaf() {
        return children.isEmpty();
    }

    void add(Node c) {
        c.parent = this;
        children.add(c);
    }

    void add(int index, Node c) {
        c.parent = this;
        children.add(index, c);
    }

    List<Node> preorder() {
        List<Node> out = new ArrayList<>();
        Deque<Node> st = new ArrayDeque<>();
        st.push(this);
        while (!st.isEmpty()) {
            Node n = st.pop();
            out.add(n);
            for (int i = n.children.size() - 1; i >= 0; i--) st.push(n.children.get(i));
        }
        return out;
    }

    List<Node> postorder() {
        List<Node> pre = preorder();
        // reverse preorder with reversed child order is a valid postorder only if we
        // visit children right to left; build it explicitly instead
        List<Node> out = new ArrayList<>(pre.size());
        Deque<Node> st = new ArrayDeque<>();
        Deque<Integer> idx = new ArrayDeque<>();
        st.push(this);
        idx.push(0);
        while (!st.isEmpty()) {
            Node n = st.peek();
            int i = idx.pop();
            if (i < n.children.size()) {
                idx.push(i + 1);
                st.push(n.children.get(i));
                idx.push(0);
            } else {
                st.pop();
                out.add(n);
            }
        }
        return out;
    }

    List<Node> leaves() {
        List<Node> out = new ArrayList<>();
        for (Node n : preorder()) if (n.isLeaf()) out.add(n);
        return out;
    }

    int leafCount() {
        int c = 0;
        for (Node n : preorder()) if (n.isLeaf()) c++;
        return c;
    }

    boolean isAncestorOf(Node other) {
        for (Node p = other; p != null; p = p.parent) if (p == this) return true;
        return false;
    }

    /** Deep copy of the subtree rooted here (iterative). */
    Node copy() {
        Node rootCopy = shallow(this);
        Deque<Node[]> st = new ArrayDeque<>();
        st.push(new Node[]{this, rootCopy});
        while (!st.isEmpty()) {
            Node[] p = st.pop();
            for (Node c : p[0].children) {
                Node cc = shallow(c);
                p[1].add(cc);
                st.push(new Node[]{c, cc});
            }
        }
        return rootCopy;
    }

    private static Node shallow(Node n) {
        Node m = new Node();
        m.label = n.label;
        m.length = n.length;
        m.support = n.support;
        if (n.attrs != null) m.attrs = new java.util.LinkedHashMap<>(n.attrs);
        m.wedge = n.wedge;
        m.wedgeDepth = n.wedgeDepth;
        m.wedgeClade = n.wedgeClade;
        m.wedgeLength = n.wedgeLength;
        return m;
    }

    void reverseChildren() {
        Collections.reverse(children);
    }

    @Override
    public String toString() {
        return isLeaf() ? String.valueOf(label) : "node(" + leafCount() + " tips)";
    }
}
