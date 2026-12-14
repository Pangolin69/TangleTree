package fi.helsinki.tangletree;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Random trees for tests. */
final class TestTrees {
    private TestTrees() {}

    static Tree random(int n, Random r, boolean binary) {
        List<Node> pool = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Node l = new Node();
            l.label = "t" + i;
            l.length = 0.01 + r.nextDouble();
            pool.add(l);
        }
        while (pool.size() > 1) {
            int k = binary || pool.size() < 3 || r.nextDouble() < 0.7 ? 2 : 3;
            Node p = new Node();
            for (int j = 0; j < k; j++) p.add(pool.remove(r.nextInt(pool.size())));
            p.length = 0.01 + r.nextDouble();
            p.support = Math.round(r.nextDouble() * 100);
            p.label = String.valueOf((long) p.support);
            pool.add(p);
        }
        Node root = pool.get(0);
        root.length = Double.NaN;
        return new Tree(root);
    }

    static Session session(Tree a, Tree b) {
        Settings s = new Settings();
        s.trees[0].supportName = "BS";
        s.trees[0].weak = 70;
        s.trees[0].strong = 95;
        s.trees[0].collapse = false;
        s.trees[1].collapse = false;
        Session ses = new Session(s);
        ses.raw[0] = a;
        ses.raw[1] = b;
        s.untangle = Settings.UntangleMethod.AS_INPUT;
        ses.rebuild(true);
        return ses;
    }
}
