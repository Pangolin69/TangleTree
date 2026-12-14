package fi.helsinki.tangletree;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * TangleTree: tanglegrams of two to six phylogenetic trees.
 *
 * <pre>
 * java -jar TangleTree.jar                         start the desktop application
 * java -jar TangleTree.jar project.tangle          open a project
 * java -jar TangleTree.jar --help                  the command line (see {@link Cli})
 * </pre>
 */
public final class TangleTree {
    static final String NAME = "TangleTree";
    static final String VERSION = "1.0.0";
    static final String AUTHOR = "Peter Poczai";
    static final String TITLE = "TangleTree, a desktop and command-line application for tanglegrams of phylogenetic trees";

    private TangleTree() {}

    public static void main(String[] args) throws Exception {
        if (Cli.wanted(args)) {
            boolean gui = args.length > 0 && (args[0].equalsIgnoreCase("gui") || args[0].equals("--gui"));
            if (!gui) System.setProperty("java.awt.headless", "true");
            int status = Cli.run(Arrays.asList(args));
            if (status >= 0) System.exit(status);
            return;
        }
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            System.err.println(NAME + ": no display was found, so the window cannot open.");
            System.err.println("On a server or cluster, use the command line instead: java -jar TangleTree.jar --help");
            System.exit(1);
        }
        MainFrame.launch(args.length == 0 ? null : args[0]);
    }

    /** Loads a project and prepares it for drawing. */
    static Session open(Path project) throws Exception {
        Session ses = new Session(Settings.load(project));
        ses.loadAll();
        ses.rebuild(true);
        return ses;
    }

    /** Writes the demonstration figures and projects. */
    static int demo(Path dir) throws Exception {
        Files.createDirectories(dir);
        for (boolean three : new boolean[]{false, true}) {
            Session ses = new Session(Demo.settings(three));
            ses.loadAll();
            ses.rebuild(true);
            String base = three ? "demo_threeway" : "demo_twoway";
            for (String ext : new String[]{".pdf", ".svg", ".png"}) Exporter.export(ses, dir.resolve(base + ext));
            ses.s.save(dir.resolve(base + ".tangle"));
        }
        for (String ex : new String[]{"dated", "hostparasite", "large"}) {
            Session ses = new Session(Demo.example(ex));
            ses.loadAll();
            ses.rebuild(true);
            if (ses.s.cophyloInFigure) ses.runCophylo(null);
            Exporter.export(ses, dir.resolve("example_" + ex + ".png"));
            Exporter.export(ses, dir.resolve("example_" + ex + ".pdf"));
            ses.s.save(dir.resolve("example_" + ex + ".tangle"));
        }
        System.out.println("wrote demo figures to " + dir);
        return 0;
    }
}
