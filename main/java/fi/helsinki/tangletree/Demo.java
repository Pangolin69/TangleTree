package fi.helsinki.tangletree;

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Built-in demonstration data: trees hand-transcribed from the Commersoniana Fig. 7
 * (approximate, for testing only) plus a synthetic third tree.
 */
final class Demo {
    private Demo() {}

    static String resource(String name) throws IOException {
        try (InputStream in = Demo.class.getResourceAsStream("demo/" + name)) {
            if (in == null) throw new IOException("demo resource not found: " + name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static Settings settings(boolean threeWay) {
        Settings s = new Settings();
        s.mappingFile = "demo:taxa.tsv";
        s.tipOrderFile = "demo:nuclear_tip_order.txt";
        s.untangle = Settings.UntangleMethod.REFERENCE;
        s.referenceTree = 0;
        s.refineFlips = false;

        Settings.TreeSettings a = s.trees[0];
        a.path = "demo:nuclear_ASTRAL.tre";
        a.title = "Nuclear species tree (ASTRAL)";
        a.supportName = "PP";
        a.autoSubtitle = false;
        a.subtitle = "branches with local PP < 0.70 collapsed";
        a.outgroup = "Waterfall & Wallis 13489";

        Settings.TreeSettings b = s.trees[1];
        b.path = "demo:plastid_ML.treefile";
        b.title = "Plastid tree (ML)";
        b.supportName = "UFBoot";
        b.supportComponent = Settings.SupportComponent.LAST;
        b.outgroup = "Waterfall & Wallis 13489";

        if (threeWay) {
            Settings.TreeSettings c = s.trees[2];
            c.path = "demo:mito_synthetic.tre";
            c.title = "Mitochondrial tree (synthetic demo)";
            c.supportName = "BS";
            c.outgroup = "Waterfall & Wallis 13489";
            s.figureWidthMm = 260;
        }

        String[][] groups = {
                {"S. commersonii", "#138A7E", "#E58BE0"},
                {"S. malmeanum", "#C2418F", "#E58BE0"},
                {"S. chacoense", "#E08A2E", "#E88A80"},
                {"S. stoloniferum", "#8C8C8C", "#9E9E9E"}};
        for (String[] g : groups) {
            Settings.GroupStyle gs = new Settings.GroupStyle(g[0], Color.decode(g[1]));
            gs.shade = Color.decode(g[2]);
            s.groups.add(gs);
        }
        Color brown = new Color(0x9A5410);
        b.ilsFile = "demo:fig7_ils_table.csv";
        if (threeWay) s.trees[2].ilsFile = "demo:synthetic_mito_ils_table.csv";
        label(s, "Spooner & Salas 7204; Spooner 6739", "lineage I", brown);
        label(s, "Correll 707A; Hawkes 3706; Hjerting 56; Okada 5628; Sleumer 3566", "lineage II", brown);
        label(s, "Bordas s.n.; Hawkes 3196; Hjerting 6377; Okada 7309", "lineage III", brown);
        return s;
    }

    /** Synthetic examples of the newer features; none of these data are real. */
    static Settings example(String which) {
        Settings s = new Settings();
        switch (which) {
            case "dated" -> {
                s.mappingFile = "demo:synthetic_accession_taxa.tsv";
                s.trees[0].path = "demo:synthetic_species_dated.nex";
                s.trees[0].title = "Species tree (BEAST, synthetic)";
                s.trees[0].supportKey = "posterior";
                s.trees[0].weak = 0.5;
                s.trees[0].collapse = false;
                s.trees[0].timeTree = true;
                s.trees[0].treeWidthMm = 45;
                s.trees[0].showData = false;
                s.trees[1].path = "demo:synthetic_accessions.tre";
                s.trees[1].title = "Accession tree (ML, synthetic)";
                s.trees[1].supportName = "BS";
                s.trees[1].phylogram = true;
                s.trees[1].showData = true;
                s.trees[1].ilsFile = "demo:synthetic_accession_ils_table.csv";
                s.dataColumns = "year:heat; country";
                s.figureWidthMm = 200;
            }
            case "hostparasite" -> {
                s.associationFile = "demo:synthetic_host_parasite.tsv";
                s.trees[0].path = "demo:synthetic_parasites.tre";
                s.trees[0].title = "*Peronospora* (synthetic)";
                s.trees[0].supportName = "BS";
                s.trees[0].weak = 70;
                s.trees[0].strong = 95;
                s.trees[1].path = "demo:synthetic_hosts.tre";
                s.trees[1].title = "*Rubus* hosts (synthetic)";
                s.trees[1].supportName = "BS";
                s.figureWidthMm = 150;
                s.cophyloHostLeft1 = false;
                s.cophyloInFigure = true;
                s.connectorColourMode = Settings.ColourMode.PACO;
            }
            default -> {
                s.mappingFile = "demo:synthetic_large_taxa.tsv";
                s.legendGroupsItalic = false;
                for (int i = 0; i < 2; i++) {
                    s.trees[i].supportName = "BS";
                    s.trees[i].weak = 70;
                    s.trees[i].strong = 95;
                }
                s.trees[0].path = "demo:synthetic_large_a.tre";
                s.trees[0].title = "Tree A (120 tips, synthetic)";
                s.trees[0].wedges = true;
                s.trees[1].path = "demo:synthetic_large_b.tre";
                s.trees[1].title = "Tree B (120 tips, synthetic)";
                s.trees[1].ilsFile = "demo:synthetic_large_ils_table.csv";
                s.rowHeightMm = 2.2;
                s.labelPt = 5;
                s.conflictMap = true;
            }
        }
        return s;
    }

    private static void label(Settings s, String taxa, String text, Color c) {
        Settings.Annotation a = new Settings.Annotation();
        a.tree = 1;
        a.type = Settings.AnnType.CLADE_LABEL;
        a.taxa = taxa;
        a.text = text;
        a.colour = c;
        s.annotations.add(a);
    }
}
