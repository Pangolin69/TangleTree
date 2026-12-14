package fi.helsinki.tangletree;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Writes a methods paragraph and a figure caption from the current settings, in US English and
 * without colons or dashes in the prose, as HTML (italics kept) and as plain text.
 */
final class Methods {
    private Methods() {}

    static final class Text {
        String methodsHtml = "", captionHtml = "";

        String methods() {
            return plain(methodsHtml);
        }

        String caption() {
            return plain(captionHtml);
        }
    }

    static String plain(String html) {
        return html.replaceAll("<[^>]+>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&");
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** Markup (*italic*) to HTML. */
    static String md(String s) {
        String e = esc(s == null ? "" : s);
        e = e.replaceAll("\\*\\*(.+?)\\*\\*", "<b>$1</b>");
        return e.replaceAll("\\*(.+?)\\*", "<i>$1</i>");
    }

    /** First words of titles that are ordinary English and lose their capital inside a sentence. */
    static final Set<String> COMMON = Set.of("nuclear", "plastid", "plastome", "plastomes", "chloroplast", "mitochondrial", "mitochondrion",
            "mitogenome", "organellar", "organelle", "species", "accession", "accessions", "gene", "genes", "concatenated", "coalescent",
            "maximum", "consensus", "dated", "time", "host", "hosts", "parasite", "parasites", "tree", "summary", "multispecies", "nrdna",
            "ribosomal", "transcriptome", "target", "whole", "genome", "low", "high", "full", "reduced", "combined", "supermatrix");

    /** A tree title as a phrase inside a sentence: "the nuclear species tree (ASTRAL)". */
    private static String rng(Reconcile.Result r, int k) {
        return r.lo[k] == r.hi[k] ? String.valueOf(r.lo[k]) : r.lo[k] + " to " + r.hi[k];
    }

    static String tree(Session ses, int i) {
        String t = ses.s.trees[i].title == null ? "" : ses.s.trees[i].title.strip();
        if (t.isEmpty()) return "tree " + Settings.LETTERS.charAt(i);
        String path = ses.s.trees[i].path == null ? "" : ses.s.trees[i].path;
        String file = path.isEmpty() ? "" : (path.startsWith("demo:") ? path.substring(5) : java.nio.file.Path.of(path).getFileName().toString());
        String stem = file.indexOf('.') > 0 ? file.substring(0, file.indexOf('.')) : file;
        if (!file.isEmpty() && (t.equalsIgnoreCase(stem) || t.equalsIgnoreCase(file.replaceFirst("\\.[^.]+$", ""))))
            return "tree " + Settings.LETTERS.charAt(i) + " (" + esc(file) + ")"; // a title that is only the file name says nothing about the tree
        String first = Taxa.plain(t).split("[\\s(]+")[0].toLowerCase(Locale.ROOT);
        boolean common = COMMON.contains(first);
        String body = common && !t.startsWith("*") ? Character.toLowerCase(t.charAt(0)) + t.substring(1) : t;
        return "the " + md(body);
    }

    static String cap(String s) {
        if (s.isEmpty()) return s;
        if (s.startsWith("<")) {
            int k = s.indexOf('>');
            return s.substring(0, k + 1) + cap(s.substring(k + 1));
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String list(List<String> items) {
        if (items.isEmpty()) return "";
        if (items.size() == 1) return items.get(0);
        if (items.size() == 2) return items.get(0) + " and " + items.get(1);
        return String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.get(items.size() - 1);
    }

    private static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static String ordinal(int k) {
        return switch (k) {
            case 1 -> "first";
            case 2 -> "second";
            case 3 -> "third";
            default -> k + "th";
        };
    }

    private static String thr(double v, double ref) {
        return Settings.fmtThreshold(v, ref);
    }

    private static String names(List<String> n) {
        List<String> e = new ArrayList<>();
        for (String x : n) e.add(md(x));
        if (e.size() > 6) return plural(e.size(), "tip", "tips");
        return list(e);
    }

    static String colourName(Color c) {
        float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
        double h = hsb[0] * 360, sat = hsb[1], b = hsb[2];
        if (sat < 0.15) return b < 0.25 ? "black" : b > 0.85 ? "white" : "gray";
        if ((h >= 15 && h < 45) && b < 0.65) return "brown";
        if (h < 15 || h >= 345) return "red";
        if (h < 45) return "orange";
        if (h < 70) return "yellow";
        if (h < 165) return "green";
        if (h < 200) return "teal";
        if (h < 255) return "blue";
        if (h < 290) return "purple";
        return "pink";
    }

    static Text build(Session ses) {
        Text out = new Text();
        Settings s = ses.s;
        List<Integer> d = ses.drawn();
        if (d.isEmpty()) return out;
        // a name ending in a full stop (s.n.) must not get a second one
        out.methodsHtml = methods(ses, s, d).replace("..", ".");
        out.captionHtml = caption(ses, s, d).replace("..", ".");
        return out;
    }

    // ------------------------------------------------------------------ methods

    private static String methods(Session ses, Settings s, List<Integer> d) {
        List<String> sent = new ArrayList<>();
        List<String> trees = new ArrayList<>();
        for (int i : d) trees.add(tree(ses, i));
        sent.add((d.size() > 1 ? "The tanglegram comparing " + list(trees) : "The figure of " + trees.get(0))
                + " was drawn with TangleTree v" + TangleTree.VERSION + ".");
        if (d.size() > 1) {
            String how = s.matchBy == Settings.MatchBy.RAW_LABEL ? "their tip labels" : "their display names";
            String m = "Tips were matched across trees by " + how;
            if (!s.associationFile.isBlank())
                m = "Tips were linked across trees through an association table, so that one tip could be connected to several tips in another tree";
            else if (hasMatchColumn(ses))
                m = "Tips were linked across trees through shared match keys given in the mapping table, so that one tip could be connected to several tips in another tree";
            if (s.keepSharedOnly) m += ", and only taxa with a partner in every tree were retained";
            else {
                int[] tips = new int[d.size()];
                boolean uneven = false;
                for (int q = 0; q < d.size(); q++) {
                    tips[q] = ses.work[d.get(q)] == null ? 0 : ses.work[d.get(q)].leaves().size();
                    uneven |= tips[q] != tips[0];
                }
                if (uneven) {
                    List<String> parts = new ArrayList<>();
                    for (int q = 0; q < d.size(); q++) parts.add(String.valueOf(tips[q]));
                    m += ". All tips were kept, so the trees have " + list(parts) + " tips from left to right"
                            + (s.greyUnmatched ? ", and tips without a partner in a neighbouring tree are shown in grey" : "");
                }
            }
            sent.add(m + ".");
            for (int i : d) {
                Session.Stats st = ses.stats[i];
                if (!st.prunedMissing.isEmpty()) {
                    int n = st.prunedMissing.size();
                    String others = otherTrees(ses, d, i);
                    sent.add(cap(names(st.prunedMissing)) + (n == 1 || n > 6 ? (n > 6 ? " were" : " was") : " were") + " pruned from " + tree(ses, i)
                            + " because " + (n == 1 ? "it has" : "they have") + " no partner in " + others + ".");
                }
            }
        }
        for (int i : d) {
            Session.Stats st = ses.stats[i];
            if (!st.prunedUser.isEmpty()) {
                int n = st.prunedUser.size();
                sent.add(cap(names(st.prunedUser)) + (n == 1 ? " was" : " were") + " removed from " + tree(ses, i) + " before drawing.");
            }
        }
        // rooting
        Map<String, List<Integer>> byOg = new LinkedHashMap<>();
        List<Integer> unrooted = new ArrayList<>();
        for (int i : d) {
            List<String> og = ses.stats[i].outgroup;
            if (og.isEmpty()) unrooted.add(i);
            else byOg.computeIfAbsent(String.join("|", og), k -> new ArrayList<>()).add(i);
        }
        for (Map.Entry<String, List<Integer>> e : byOg.entrySet()) {
            List<String> ts = new ArrayList<>();
            for (int i : e.getValue()) ts.add(tree(ses, i));
            List<String> og = ses.stats[e.getValue().get(0)].outgroup;
            String grp = outgroupGroup(ses, e.getValue().get(0));
            String who = names(og) + (grp.isEmpty() ? "" : " (" + grp + ")");
            String subject = e.getValue().size() == d.size() && d.size() > 1 ? (d.size() == 2 ? "Both trees were" : "All trees were")
                    : cap(list(ts)) + (ts.size() == 1 ? " was" : " were");
            sent.add(subject + " rooted with " + who + ".");
        }
        if (!byOg.isEmpty())
            sent.add("Support values were kept attached to the bipartitions they describe when trees were rerooted.");
        for (int i : d) if (ses.stats[i].outgroupWarning != null && ses.stats[i].outgroupWarning.contains("monophyletic"))
            sent.add("The outgroup was not monophyletic in " + tree(ses, i) + ", so that tree was rooted on the most recent common ancestor of its outgroup taxa.");
        if (!unrooted.isEmpty() && !byOg.isEmpty()) {
            List<String> ts = new ArrayList<>();
            for (int i : unrooted) ts.add(tree(ses, i));
            sent.add(cap(list(ts)) + (ts.size() == 1 ? " keeps" : " keep") + " the rooting of the input file.");
        }
        // support and collapsing
        List<String> col = new ArrayList<>();
        for (int i : d) {
            Settings.TreeSettings ts = s.trees[i];
            Session.Stats st = ses.stats[i];
            if (!st.hasSupport) continue;
            String src = "";
            String nm = md(st.supportName);
            if (st.supportKeyUsed != null) src = (st.supportKeyUsed.equals("pp1") ? "the ASTRAL local posterior probability (" + nm + ")" : nm)
                    + " was read from the " + esc(st.supportKeyUsed) + " annotation of each node";
            else if (st.labelParts > 1) {
                int k = ts.supportComponent.index() == 0 ? st.labelParts : ts.supportComponent.index();
                src = nm + " was taken as the " + ordinal(k) + " of the " + st.labelParts + " values in each node label";
                src = src.replace(" of the 2 values", " of the two values").replace(" of the 3 values", " of the three values");
            }
            String c = ts.collapse ? "branches with " + nm + " below " + thr(st.weak, st.weak)
                    + " were collapsed (" + plural(st.collapsed, "branch", "branches") + ")" : "";
            if (!src.isEmpty() && !c.isEmpty()) col.add("in " + tree(ses, i) + " " + src + " and " + c);
            else if (!src.isEmpty() || !c.isEmpty()) col.add("in " + tree(ses, i) + " " + src + c);
        }
        if (!col.isEmpty()) sent.add(cap(String.join("; ", col)) + ".");
        for (int i : d) {
            Settings.TreeSettings ts = s.trees[i];
            if (ts.wedges && ses.stats[i].wedges > 0)
                sent.add("In " + tree(ses, i) + ", clades whose " + Math.max(2, ts.wedgeMinTips) + " or more tips all belong to one group are drawn as triangles ("
                        + plural(ses.stats[i].wedges, "triangle", "triangles") + ").");
        }
        // ordering
        if (d.size() > 1) {
            sent.add(ordering(ses, s, d));
            if (ses.manualRotations) sent.add("Some nodes were then rotated by hand.");
            if (ses.manualCollapses > 0) sent.add(cap(plural(ses.manualCollapses, "further branch was", "further branches were")) + " collapsed by hand.");
            List<String> cr = new ArrayList<>();
            for (int k = 0; k + 1 < d.size(); k++)
                cr.add((cr.isEmpty() ? plural((int) ses.crossings[k], "crossing connector", "crossing connectors") : String.valueOf(ses.crossings[k]))
                        + " between " + tree(ses, d.get(k)) + " and " + tree(ses, d.get(k + 1)));
            String disp = "";
            if (ses.displacement[0] >= 0) {
                List<String> dd = new ArrayList<>();
                for (int k = 0; k + 1 < d.size(); k++) dd.add(String.format(Locale.ROOT, "%.2f", ses.displacement[k]));
                disp = ", and the mean taxon displacement is " + list(dd) + " rows";
            }
            sent.add("The final layout has " + list(cr) + disp + ".");
        }
        // comparison
        if (d.size() > 1) {
            List<String> mm = new ArrayList<>();
            for (int k = 0; k + 1 < d.size(); k++) {
                Compare.Metrics b = Compare.metrics(ses, d.get(k), d.get(k + 1), false);
                Compare.Metrics a = Compare.metrics(ses, d.get(k), d.get(k + 1), true);
                if (b.taxa < 4) continue;
                mm.add(cap(tree(ses, d.get(k))) + " and " + tree(ses, d.get(k + 1)) + " share " + b.taxa + " taxa one to one; their normalized Robinson-Foulds distance is "
                        + Compare.fmt(b.nrf, 3) + " with all branches and " + Compare.fmt(a.nrf, 3) + " after weak branches were collapsed, the normalized information theoretic Robinson-Foulds distance "
                        + Compare.fmt(b.nirf, 3) + " and " + Compare.fmt(a.nirf, 3) + ", the normalized clustering information distance " + Compare.fmt(b.ncid, 3) + " and "
                        + Compare.fmt(a.ncid, 3) + ", and the quartet distance " + Compare.fmt(b.quartet, 3) + " and " + Compare.fmt(a.quartet, 3));
            }
            if (!mm.isEmpty()) sent.add("Trees were compared on the taxa they share one to one. " + cap(String.join(". ", mm))
                    + ". Information based distances follow Smith (2020).");
            else sent.add("Tree distances were not computed because the trees share fewer than four taxa one to one.");
            if (s.conflictMap && !mm.isEmpty()) {
                List<Compare.ConflictRow> rows = Compare.allConflicts(ses, null);
                int hard = 0, soft = 0, unres = 0;
                for (Compare.ConflictRow r : rows) {
                    if (r.kind == Compare.Kind.HARD) hard++;
                    else if (r.kind == Compare.Kind.SOFT) soft++;
                    else unres++;
                }
                int ref = d.contains(s.conflictReference) ? s.conflictReference : d.get(0);
                sent.add("Each branch was compared with " + tree(ses, ref) + " (and the branches of " + tree(ses, ref) + " with its neighboring tree). A branch absent from the compared tree "
                        + "was classed as conflicting when it is incompatible with at least one of that tree's branches, as supported conflict when both it and the strongest incompatible branch reach the strong support threshold, "
                        + "and as not resolved when it is compatible with every branch of the compared tree. This found "
                        + plural(hard, "supported conflict", "supported conflicts") + ", " + plural(soft, "weakly supported conflict", "weakly supported conflicts")
                        + ", and " + plural(unres, "branch", "branches") + " not resolved in the compared tree.");
            }
            List<String> ilsTrees = new ArrayList<>();
            int ilsN = 0, rare = 0;
            for (int i : d) {
                if (ses.ilsFound[i] == 0) continue;
                ilsTrees.add(tree(ses, i));
                ilsN += ses.ilsFound[i];
            }
            for (Settings.Annotation a : ses.ilsAnnotations) if (a.colour.equals(s.ilsRareColour)) rare++;
            if (ilsN > 0)
                sent.add("Coalescent simulations testing whether incomplete lineage sorting could produce " + plural(ilsN, "branch", "branches")
                        + " of " + list(ilsTrees) + " were read from a table of branchwise frequencies; " + plural(rare, "branch was", "branches were")
                        + " classed as rare under incomplete lineage sorting (present in at most " + Settings.fmtPercent(s.ilsRareThreshold)
                        + "% of simulated gene trees, or flagged in the table) and " + (ilsN - rare) + " as compatible with it.");
            if (s.connectorColourMode == Settings.ColourMode.MOVING)
                sent.add("A taxon was treated as moving between two trees when its smallest clade, after weak branches were collapsed, contains a different set of shared taxa.");
        }
        cophyloMethods(ses, s, sent);
        // drawing
        List<String> clad = new ArrayList<>(), phy = new ArrayList<>(), time = new ArrayList<>();
        for (int i : d) {
            Settings.TreeSettings ts = s.trees[i];
            if (ts.timeTree) time.add(tree(ses, i));
            else if (ts.phylogram && ses.work[i].hasBranchLengths()) phy.add(tree(ses, i));
            else clad.add(tree(ses, i));
        }
        List<String> dr = new ArrayList<>();
        if (!clad.isEmpty()) dr.add(list(clad) + (clad.size() == 1 ? " is" : " are") + " drawn as " + (clad.size() == 1 ? "a cladogram" : "cladograms") + " with aligned tips");
        if (!phy.isEmpty()) dr.add(list(phy) + (phy.size() == 1 ? " is" : " are") + " drawn with branch lengths");
        if (!time.isEmpty()) dr.add(list(time) + (time.size() == 1 ? " is" : " are") + " drawn on a time axis in " + esc(s.trees[d.get(0)].timeUnit));
        if (!dr.isEmpty()) sent.add(cap(String.join("; ", dr)) + ".");
        return String.join(" ", sent);
    }

    private static String corrName(Linalg.Correction c) {
        return switch (c) {
            case NONE -> "without correction for negative eigenvalues";
            case LINGOES -> "with the Lingoes correction for negative eigenvalues";
            case CAILLIEZ -> "with the Cailliez correction for negative eigenvalues";
            case SQRT -> "on the square roots of the distances, which makes tree distances Euclidean";
        };
    }

    private static void cophyloMethods(Session ses, Settings s, List<String> sent) {
        for (Cophylo.Result r : ses.cophylo) {
            if (r == null) continue;
            Cophylo.Data dt = r.data;
            String host = tree(ses, dt.hostTree), para = tree(ses, dt.paraTree);
            List<String> tests = new ArrayList<>();
            if (r.parafit != null && r.parafit.error == null) tests.add("ParaFit (Legendre et al. 2002)");
            if (r.paco != null) tests.add("PACo (Balbuena et al. 2013)");
            int perm = r.paco != null ? r.paco.nperm : r.parafit != null ? r.parafit.nperm : 0;
            if (!tests.isEmpty()) {
                String dist = dt.hostLengths && dt.paraLengths ? "patristic distances" : !dt.hostLengths && !dt.paraLengths ? "the number of branches separating tips"
                        : "patristic distances (" + (dt.hostLengths ? para : host) + " lacks branch lengths, so its distances count branches)";
                String tips = dt.hosts.size() == dt.paras.size() && dt.links.length == dt.hosts.size()
                        ? "the " + dt.hosts.size() + " tips linked one to one"
                        : "the " + dt.hosts.size() + " host and " + dt.paras.size() + " parasite tips joined by " + plural(dt.links.length, "link", "links");
                sent.add("Congruence between " + host + ", treated as the host tree, and " + para + ", treated as the parasite tree, was tested with "
                        + list(tests) + " on " + dist + " among " + tips + ", using principal coordinates " + corrName(r.correction)
                        + " and " + perm + " permutations of the association matrix.");
                List<String> res = new ArrayList<>();
                if (r.parafit != null && r.parafit.error == null)
                    res.add("ParaFitGlobal was " + Cophylo.f(r.parafit.global, 4) + " (<i>P</i> " + pText(r.parafit.p, r.parafit.nperm, true) + ")");
                if (r.paco != null)
                    res.add("PACo gave <i>m</i><sup>2</sup> = " + Cophylo.f(r.paco.m2, 4) + " (<i>P</i> " + pText(r.paco.p, r.paco.nperm, false) + "; "
                            + (r.paco.symmetric ? "symmetric Procrustes, " : "parasite configuration fitted to the host configuration, ")
                            + (r.paco.nullModel == Cophylo.NullModel.R0 ? "links of each host shuffled" : "links of each parasite shuffled") + ")");
                if (!res.isEmpty()) sent.add(cap(String.join(", and ", res)) + ".");
                List<String> lk = new ArrayList<>();
                if (r.parafit != null && r.parafit.error == null) lk.add("ParaFitLink1 and ParaFitLink2");
                if (r.paco != null && r.paco.phi != null) lk.add("bias-corrected jackknife estimates of each link's PACo residual (Hutchinson et al. 2017)");
                if (!lk.isEmpty()) sent.add("The contribution of each link was assessed with " + list(lk) + ".");
            }
            if (r.recon != null) {
                Reconcile.Result rc = r.recon;
                String evs = plural(rc.cospeciations, "cospeciation", "cospeciations") + ", " + plural(rc.duplications, "duplication", "duplications")
                        + ", " + plural(rc.transfers, "host switch", "host switches") + " and " + plural(rc.losses, "loss", "losses");
                String t = "The most parsimonious reconciliation of " + para + " with " + host + " under the undated duplication, transfer and loss model "
                        + "(Bansal et al. 2012; costs " + Reconcile.costs(rc) + ", cospeciation 0) had a cost of " + Reconcile.num(rc.cost)
                        + " (" + plural((int) Math.min(Integer.MAX_VALUE, Math.round(rc.count)), "optimal reconciliation", "optimal reconciliations")
                        + "), and the one shown requires " + evs + ".";
                sent.add(t);
                if (rc.samples > 0) {
                    String rg = rng(rc, 0) + " cospeciations, " + rng(rc, 1) + " duplications, " + rng(rc, 2) + " host switches and " + rng(rc, 3) + " losses";
                    sent.add("Across " + rc.samples + " optimal reconciliations sampled in proportion to their number, the reconstructions required " + rg
                            + ", and " + rc.consistentSamples + " of them could be ordered in time on the host tree (Tofigh et al. 2011)"
                            + (rc.consistentSamples > 0 && rc.shownConsistent ? "; the one shown is one of these" : "") + ".");
                }
                if (rc.nperm > 0) {
                    long k = Math.round(rc.p * (rc.nperm + 1)) - 1;
                    sent.add((k == 0 ? "None of the " + rc.nperm : k + " of " + rc.nperm) + " random reassignments of hosts to parasite tips reached a cost this low"
                            + (k == 0 ? "" : " or lower") + " (<i>P</i> " + pText(rc.p, rc.nperm, true) + ").");
                }
                if (rc.resolvedHost + rc.resolvedPara > 0) sent.add("Polytomies were resolved arbitrarily for the reconciliation.");
                if (rc.multiHost > 0) sent.add("Parasites with several hosts were placed on whichever host gave the lower cost.");
            }
        }
    }

    private static String pText(double p, int nperm, boolean plusOne) {
        if (Double.isNaN(p)) return "not computed";
        double min = plusOne ? 1.0 / (nperm + 1) : 1.0 / nperm;
        if (plusOne ? p <= min + 1e-12 : p < min) return (plusOne ? "\u2264 " : "&lt; ") + Cophylo.plain(Double.parseDouble(String.format(java.util.Locale.ROOT, "%.2g", min)));
        return "= " + String.format(java.util.Locale.ROOT, p < 0.01 ? "%.4f" : "%.3f", p);
    }

    private static void cophyloCaption(Session ses, Settings s, List<String> sent) {
        for (Cophylo.Result r : ses.cophylo) {
            if (r == null) continue;
            String host = tree(ses, r.data.hostTree), para = tree(ses, r.data.paraTree);
            if (s.connectorColourMode == Settings.ColourMode.PACO && r.paco != null)
                sent.add("Connectors between " + host + " and " + para + " are shaded by " + (r.paco.phi != null ? "jackknifed " : "") + "PACo residual, from " + colourName(s.linkCongruentColour)
                        + " (links most consistent with congruence) to " + colourName(s.linkIncongruentColour) + ".");
            if (s.connectorColourMode == Settings.ColourMode.PARAFIT && r.parafit != null && r.parafit.error == null)
                sent.add(cap(colourName(s.linkCongruentColour)) + " connectors between " + host + " and " + para + " are links significant in "
                        + (s.parafitUseF2 ? "ParaFitLink2" : "ParaFitLink1") + " (<i>P</i> \u2264 " + Cophylo.plain(s.linkAlpha) + "); "
                        + colourName(s.linkIncongruentColour) + " connectors are not.");
            if (s.showEvents && r.recon != null && !r.recon.events.isEmpty()) {
                List<String> k = new ArrayList<>();
                if (r.recon.cospeciations > 0) k.add(colourName(s.cospeciationColour) + " diamonds mark cospeciations");
                if (r.recon.duplications > 0) k.add(colourName(s.duplicationColour) + " squares" + (k.isEmpty() ? " mark" : "") + " duplications");
                if (r.recon.transfers > 0) k.add(colourName(s.transferColour) + " triangles" + (k.isEmpty() ? " mark" : "") + " host switches");
                sent.add(cap(list(k)) + " on " + para + " in one most parsimonious reconciliation with " + host
                        + (r.recon.losses > 0 ? "; its " + plural(r.recon.losses, "loss is", "losses are") + " not drawn" : "") + ".");
            }
        }
    }

    private static boolean hasMatchColumn(Session ses) {
        if (ses.taxa == null) return false;
        for (Taxa.Row r : ses.taxa.mapping.values()) if (r.match != null) return true;
        return false;
    }

    private static String otherTrees(Session ses, List<Integer> d, int self) {
        List<String> o = new ArrayList<>();
        for (int j : d) if (j != self) o.add(tree(ses, j));
        return o.size() == 1 ? o.get(0) : "at least one of " + list(o);
    }

    private static String outgroupGroup(Session ses, int i) {
        Set<String> g = new LinkedHashSet<>();
        for (Node l : ses.work[i].leaves()) {
            List<Node> tips = l.wedge != null ? l.wedge : List.of(l);
            for (Node t : tips) {
                Taxa.Info in = ses.info.get(t);
                if (in != null && ses.stats[i].outgroup.contains(Taxa.plain(in.display)) && in.group != null) g.add(in.group);
            }
        }
        if (g.size() != 1) return "";
        String name = g.iterator().next();
        Settings.GroupStyle gs = ses.s.group(name);
        String legend = gs == null ? name : Taxa.plain(gs.legend);
        return ses.s.legendGroupsItalic ? "<i>" + esc(legend) + "</i>" : esc(legend);
    }

    private static String ordering(Session ses, Settings s, List<Integer> d) {
        String exact = "reordering the descendants of every node to minimize crossing connectors against the neighboring "
                + (d.size() > 2 ? "trees" : "tree") + ", which is exact for binary nodes and for polytomies of up to " + Untangle.EXACT
                + " descendants (Fernau et al. 2010)";
        String disp = s.objective == Settings.Objective.DISPLACEMENT
                ? ", followed by rotations that reduce the mean taxon displacement between connected tips" : "";
        switch (s.untangle) {
            case AS_INPUT:
                return "Nodes are drawn in the order of the input files.";
            case LADDERIZE:
                return "All trees were ladderized.";
            case REFERENCE: {
                int r = d.contains(s.referenceTree) ? s.referenceTree : d.get(0);
                String fix = !s.tipOrderFile.isBlank() ? "was fixed to a supplied tip order" : s.ladderizeReference ? "was ladderized and kept fixed" : "was kept fixed in its input order";
                return cap(tree(ses, r)) + " " + fix + ", and the other " + (d.size() > 2 ? "trees were" : "tree was") + " untangled by " + exact + disp + ".";
            }
            default:
                return "Tip orders of all trees were optimized together by alternating this step between trees, " + exact
                        + disp + ", starting from a ladderized layout and " + plural(Math.max(1, s.restarts) - 1, "random rotation", "random rotations")
                        + " (seed " + s.seed + ") and keeping the layout with the " + (s.objective == Settings.Objective.DISPLACEMENT ? "least displacement" : "fewest crossings") + ".";
        }
    }

    // ------------------------------------------------------------------ caption

    private static String caption(Session ses, Settings s, List<Integer> d) {
        List<String> sent = new ArrayList<>();
        String[] pos = d.size() == 3 ? new String[]{"left", "middle", "right"} : new String[]{"left", "right"};
        if (d.size() > 1) {
            List<String> parts = new ArrayList<>();
            for (int k = 0; k < d.size(); k++) parts.add(tree(ses, d.get(k)) + " (" + pos[k] + ")");
            sent.add("Tanglegram comparing " + list(parts) + ".");
        } else sent.add(cap(tree(ses, d.get(0))) + ".");
        // connectors
        if (d.size() > 1) {
            Set<String> present = new LinkedHashSet<>();
            List<String> hl = new ArrayList<>();
            for (int i : d)
                for (Node l : ses.work[i].leaves()) {
                    Taxa.Info in = ses.info.get(l);
                    if (in == null) continue;
                    if (in.group != null) present.add(in.group);
                    if (in.highlighted && l.wedge == null && !hl.contains(Taxa.plain(in.display))) hl.add(Taxa.plain(in.display));
                }
            boolean many = !s.associationFile.isBlank() || hasMatchColumn(ses);
            String c = many ? "Lines connect associated tips in neighboring trees" : "Lines connect the same taxon in neighboring trees";
            if (s.connectorColourMode != Settings.ColourMode.SINGLE && !present.isEmpty()) {
                List<String> g = new ArrayList<>();
                for (Settings.GroupStyle gs : s.groups) {
                    if (!present.contains(gs.name)) continue;
                    String n = Taxa.plain(gs.legend);
                    g.add(s.legendGroupsItalic ? "<i>" + esc(n) + "</i>" : esc(n));
                }
                c += s.connectorColourMode == Settings.ColourMode.MOVING ? "; taxa that change position are colored by group (" + list(g) + ") and the rest are gray"
                        : " and are colored by group (" + list(g) + ")";
            }
            if (!hl.isEmpty()) {
                List<String> e = new ArrayList<>();
                for (String h : hl) e.add(esc(h));
                c += "; thick lines and bold names mark " + list(e);
            }
            sent.add(c + ".");
        }
        // collapsing and dots
        List<String> col = new ArrayList<>(), st = new ArrayList<>(), wk = new ArrayList<>(), vals = new ArrayList<>();
        for (int k = 0; k < d.size(); k++) {
            int i = d.get(k);
            Settings.TreeSettings ts = s.trees[i];
            Session.Stats ss = ses.stats[i];
            if (!ss.hasSupport) continue;
            String where = d.size() > 1 ? " (" + pos[k] + ")" : "";
            String nm = md(ss.supportName);
            if (ts.collapse) col.add(nm + " below " + thr(ss.weak, ss.weak) + where);
            if (ts.supportDisplay == Settings.SupportDisplay.DOTS) {
                double below = ss.strong <= 1 ? ss.strong - 0.01 : ss.strong - 1;
                st.add(nm + " ≥ " + thr(ss.strong, ss.strong) + where);
                wk.add(nm + " " + thr(ss.weak, ss.strong) + " to " + thr(below, ss.strong));
            } else if (ts.supportDisplay == Settings.SupportDisplay.VALUES) vals.add(nm + where);
        }
        if (!col.isEmpty()) sent.add("Branches with " + orList(col) + " were collapsed.");
        if (!st.isEmpty()) sent.add("Filled circles mark nodes with " + orList(st) + ", and open circles nodes with " + orList(wk) + ".");
        if (!vals.isEmpty()) sent.add("Numbers at nodes give " + list(vals) + ".");
        // shading
        if (s.shading) {
            boolean shaded = false;
            for (Settings.GroupStyle g : s.groups) shaded |= g.shade != null;
            if (shaded) sent.add("Shaded blocks group neighboring tips of the same " + groupWord(s) + ".");
        }
        // triangles, data, time
        for (int k = 0; k < d.size(); k++) {
            int i = d.get(k);
            if (s.trees[i].wedges && ses.stats[i].wedges > 0) {
                sent.add("Triangles in " + tree(ses, i) + " stand for clades of a single " + groupWord(s) + ", with the number of tips in parentheses; line width grows with the number of taxa a connector carries.");
                break;
            }
        }
        if (!s.dataColumns.isBlank()) {
            boolean any = false;
            for (int i : d) any |= s.trees[i].showData;
            if (any) {
                List<String> cn = new ArrayList<>();
                for (String part : s.dataColumns.split("[;,]")) {
                    String n = part.replaceAll(":\\s*heat\\s*$", "").strip();
                    if (!n.isEmpty()) cn.add(esc(n) + (part.strip().endsWith("heat") ? " (as a color scale)" : ""));
                }
                sent.add("Columns beside the names give " + list(cn) + ".");
            }
        }
        for (int i : d) {
            Settings.TreeSettings ts = s.trees[i];
            if (ts.timeTree) {
                sent.add("The axis under " + tree(ses, i) + " is in " + esc(ts.timeUnit) + (ts.showHpd ? ", and bars at nodes show 95% highest posterior density intervals of node ages" : "") + ".");
            } else if (ts.phylogram && ts.scaleBar && ses.work[i].hasBranchLengths()) {
                sent.add("The scale bar under " + tree(ses, i) + " is in expected substitutions per site.");
            }
        }
        // conflict colours and annotations
        if (s.conflictMap && !ses.conflicts.isEmpty()) {
            int ref = d.contains(s.conflictReference) ? s.conflictReference : d.get(0);
            List<String> k = new ArrayList<>();
            Set<Compare.Kind> kinds = new LinkedHashSet<>(ses.conflicts.values());
            if (kinds.contains(Compare.Kind.HARD)) k.add(colourName(s.hardColour) + " branches conflict with " + tree(ses, ref) + " with strong support in both trees");
            if (kinds.contains(Compare.Kind.SOFT)) k.add(colourName(s.softColour) + " branches conflict only with weak support");
            if (kinds.contains(Compare.Kind.UNRESOLVED) && s.showUnresolved) k.add(colourName(s.unresolvedColour) + " branches are not resolved in the compared tree");
            if (!k.isEmpty()) sent.add(cap(String.join("; ", k)) + ".");
        }
        Map<String, List<String>> branchLegends = new LinkedHashMap<>();
        Map<String, List<String>> labels = new LinkedHashMap<>();
        Map<String, List<String>> shades = new LinkedHashMap<>();
        List<Settings.Annotation> anns = new ArrayList<>(s.annotations);
        anns.addAll(ses.ilsAnnotations);
        for (Settings.Annotation a : anns) {
            if (ses.work[a.tree] == null) continue;
            String t = tree(ses, a.tree);
            if (a.type == Settings.AnnType.BRANCH && !a.legend.isBlank()) {
                List<String> l = branchLegends.computeIfAbsent(t, x -> new ArrayList<>());
                String e = md(a.legend) + " (" + colourName(a.colour) + ")";
                if (!l.contains(e)) l.add(e);
            } else if (a.type == Settings.AnnType.CLADE_SHADE && !a.legend.isBlank()) {
                List<String> l = shades.computeIfAbsent(t, x -> new ArrayList<>());
                String e = md(a.legend) + " (" + colourName(a.colour) + ")";
                if (!l.contains(e)) l.add(e);
            } else if (a.type == Settings.AnnType.CLADE_LABEL && !a.text.isBlank()) {
                List<String> l = labels.computeIfAbsent(t, x -> new ArrayList<>());
                if (!l.contains(md(a.text))) l.add(md(a.text));
            }
        }
        for (Map.Entry<String, List<String>> e : branchLegends.entrySet())
            sent.add("Highlighted branches in " + e.getKey() + " are " + orList(e.getValue()) + ".");
        if (!ses.ilsAnnotations.isEmpty() && s.ilsShowValues)
            sent.add("Values beside these branches give the percentage of simulated gene trees that contain the branch, the largest value across simulation settings for rare branches and the smallest for compatible ones.");
        for (Map.Entry<String, List<String>> e : shades.entrySet())
            sent.add("Shaded backgrounds in " + e.getKey() + " mark " + list(e.getValue()) + ".");
        for (Map.Entry<String, List<String>> e : labels.entrySet())
            sent.add("Labels in " + e.getKey() + " mark " + list(e.getValue()) + ".");
        cophyloCaption(ses, s, sent);
        // rooting
        List<String> roots = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (int i : d) if (!ses.stats[i].outgroup.isEmpty()) seen.add(names(ses.stats[i].outgroup));
        roots.addAll(seen);
        if (roots.size() == 1) sent.add((d.size() > 1 ? "Trees are" : "The tree is") + " rooted with " + roots.get(0) + ".");
        return String.join(" ", sent);
    }

    private static String orList(List<String> items) {
        if (items.size() <= 1) return list(items);
        if (items.size() == 2) return items.get(0) + " or " + items.get(1);
        return String.join(", ", items.subList(0, items.size() - 1)) + ", or " + items.get(items.size() - 1);
    }

    private static String groupWord(Settings s) {
        boolean species = !s.groups.isEmpty();
        for (Settings.GroupStyle g : s.groups) species &= Taxa.plain(g.legend).matches("^[A-Z][a-z]*\\.? [a-z-]+.*");
        return species ? "species" : "group";
    }
}
