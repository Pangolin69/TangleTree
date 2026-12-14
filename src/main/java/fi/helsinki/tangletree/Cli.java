package fi.helsinki.tangletree;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.imageio.ImageIO;

/**
 * The command line: every figure, table and report of the desktop application can be made
 * without the GUI, from a project file, from tree files, or both. Options change any setting
 * ({@code --set}), format any element as clicking it would ({@code --style}), and add labels,
 * text and arrows.
 */
final class Cli {

    private Cli() {}

    /** A command: its name, the arguments after the options, and one line saying what it does. */
    private record Command(String name, String args, String summary, String details) {}

    private static final Map<String, Command> COMMANDS = new LinkedHashMap<>();

    private static void cmd(String name, String args, String summary, String details) {
        COMMANDS.put(name, new Command(name, args, summary, details));
    }

    static {
        cmd("render", "OUTPUT [DPI]", "draw the figure as PDF, SVG, PNG or TIFF (chosen by the file ending)",
                "Several outputs may be given, e.g. fig.pdf fig.png. A number after an image file sets its dpi.");
        cmd("check", "[OUTPUT.txt]", "check sizes and colours before export (journal width, small text, thin lines, colour-blind clashes)",
                "Exits with status 3 when problems are found, so scripts can stop on them.");
        cmd("methods", "[OUTPUT.txt]", "write the methods paragraph and figure caption", "");
        cmd("compare", "[OUTPUT.tsv]", "tree distances (RF, nRF, information theoretic RF, CID, quartets) and conflicting clades", "");
        cmd("cophylo", "[OUTDIR]", "ParaFit, PACo and event-based reconciliation for each pair of neighbouring trees",
                "Without OUTDIR the report is printed. With OUTDIR, cophylo_report.txt and one link table per pair are written.");
        cmd("figtree", "OUTPUT.nex", "write the drawn trees with their colours for FigTree", "");
        cmd("export-trees", "OUTDIR", "write the processed trees (rooted, pruned, collapsed), tip orders and methods text", "");
        cmd("batch", "SLOT OUTPUT.pdf TREEFILE...", "draw one page per tree file, each placed in SLOT (A to F), plus a summary table",
                "Writes OUTPUT.pdf and OUTPUT_summary.tsv with shared taxa, distances and crossings for every page.\n"
                + "Files that cannot be read, or that share no taxa, are skipped and listed; the other pages are still written,\n"
                + "and the exit status is then 4.");
        cmd("save", "OUTPUT.tangle", "build a project from the options and save it (open it later in the GUI)", "");
        cmd("info", "", "list the trees, tip numbers, groups, crossings and messages", "");
        cmd("settings", "[WORD]", "list every setting usable with --set, with its type, value, place in the GUI and description",
                "With a project or --set options, the values shown are those after loading them. WORD keeps settings whose\n"
                + "key, label or description contains it, e.g. 'settings axis' or 'settings colour'.");
        cmd("demo", "[OUTDIR]", "write the demonstration figures and projects", "");
        cmd("icons", "[OUTDIR]", "write the application icon in several sizes", "");
        cmd("gui", "[PROJECT]", "start the desktop application (the default with no command)", "");
        cmd("version", "", "print the version", "");
        cmd("help", "[COMMAND]", "this help, or the help for one command", "");
    }

    private static final String OPTIONS = """
            Input (a project, tree files, or both; trees given here replace those of the project):
              PROJECT.tangle               a project saved by the GUI or by the save command
              -t, --tree FILE              add a tree file in the next free slot (A, B, C ... F)
              -t, --tree SLOT=FILE         put a tree file in a given slot, e.g. -t C=mito.tre
                  --tree-number SLOT=N     use the Nth tree of a file with several trees
              -m, --map FILE               mapping table (label, display, group, highlight, match, ...)
                  --assoc FILE             association table (each row lists tips to connect)
                  --title SLOT=TEXT        title of a tree
                  --outgroup SLOT=TAXA     outgroup taxa, separated by ';'
                  --prune SLOT=TAXA        taxa to remove, separated by ';'
                  --itol SLOT=FILE         read an iTOL LABELS or TREE_COLORS annotation file

            Settings (any option of the GUI; 'settings' lists them all):
              -s, --set KEY=VALUE          e.g. --set labelPt=8 --set treeB.phylogram=true --set keepSharedOnly=false
                  --preset NAME            journal size: nature1, nature1.5, nature2, elsevier1, elsevier2,
                                           cell1, cell1.5, cell2, bmc1, bmc2 or custom
              -w, --width MM               figure width in mm
                  --dpi N                  resolution of PNG and TIFF output
                  --untangle               untangle again, ignoring tip orders saved in the project
                  --group-colour NAME=COLOUR   colour of a group (and its connectors and shading)
                  --palette okabe-ito      give every group a colour-blind-safe Okabe-Ito colour
                  --rename TAXON=NAME      display name of a tip (raw label or current name)
                  --regroup TAXON=GROUP    move a tip to another group

            Formatting, as clicking an element in the GUI:
                  --style ELEMENT FORMAT   ELEMENT is PART[:SLOT[:TARGET]]
                                             PART   tip, dot, branch, node, support, link, annotation,
                                                    title, subtitle, legend, event, free
                                             SLOT   A to F, or * for every tree (default *)
                                             TARGET a taxon, or taxa separated by ';' meaning their clade,
                                                    or * for every element of that kind (default *)
                                           FORMAT is KEY=VALUE pairs separated by ';' or ','. Keys: colour,
                                           font, size, bold, italic, dashed, width, hidden, text, clade
                                           (whole clade below a branch), dx, dy (moves, in mm)
                                           e.g. --style "tip:A:Okada 7303" "colour=#D55E00;bold=true"
                                                --style "branch:B:Okada 7303;Okada 7313" "colour=#0072B2;width=2;clade=true"
                                                --style title "size=10"
                  --annotate SLOT:KIND TAXA TEXT [COLOUR]
                                           KIND is clade-label, branch (highlight with legend TEXT),
                                           clade-colour or clade-shade (background band, legend TEXT,
                                           COLOUR may end in @OPACITY%, e.g. #3B6FB6@60, or @60solid);
                                           TAXA separated by ';', e.g.
                                           --annotate B:clade-label "Spooner 6739;Ochoa 15584" "lineage I"
                  --text X,Y TEXT          a text box, X and Y in mm from the figure's top left
                  --arrow X1,Y1,X2,Y2      an arrow, in mm
                  --panel-letter LETTER    a bold panel letter (a, b, A, B ...) at the top left

            Output and messages:
              -o, --output FILE            output file or folder (instead of giving it after the command)
                  --save-project FILE      also save the project with every option applied
              -q, --quiet                  print errors only
                  --debug                  print the full error trace
              -h, --help                   help (also: java -jar TangleTree.jar COMMAND --help)
              -v, --version                print the version
            """;

    // ------------------------------------------------------------------ entry point

    /** True when the arguments ask for the command line rather than the GUI. */
    static boolean wanted(String[] args) {
        if (args.length == 0) return false;
        String a = args[0];
        if (a.startsWith("-")) return true;
        String c = a.toLowerCase(Locale.ROOT);
        return COMMANDS.containsKey(c) && !c.equals("gui") && !Files.exists(Path.of(a));
    }

    static int run(List<String> args) {
        boolean debug = args.contains("--debug");
        System.setOut(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, java.nio.charset.StandardCharsets.UTF_8));
        System.setErr(new java.io.PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.err), true, java.nio.charset.StandardCharsets.UTF_8));
        try {
            return dispatch(args);
        } catch (UsageError e) {
            System.err.println("tangletree: " + e.getMessage());
            System.err.println("Run 'java -jar TangleTree.jar " + (e.command == null ? "" : e.command + " ") + "--help' for help.");
            return 2;
        } catch (Exception e) {
            System.err.println("tangletree: " + (e.getMessage() != null ? e.getMessage() : e.toString()));
            if (debug) e.printStackTrace();
            return 1;
        }
    }

    static final class UsageError extends Exception {
        final String command;

        UsageError(String command, String msg) {
            super(msg);
            this.command = command;
        }
    }

    // ------------------------------------------------------------------ parsing

    private static final class Opts {
        String command;
        Path project;
        final List<String> positional = new ArrayList<>();
        final List<String[]> trees = new ArrayList<>();      // slot or "" , file
        final List<String[]> treeNumbers = new ArrayList<>();
        final List<String[]> sets = new ArrayList<>();
        final List<String[]> styles = new ArrayList<>();
        final List<String[]> annotations = new ArrayList<>();
        final List<String[]> texts = new ArrayList<>();
        final List<String> arrows = new ArrayList<>();
        final List<String> letters = new ArrayList<>();
        final List<String[]> titles = new ArrayList<>(), outgroups = new ArrayList<>(), prunes = new ArrayList<>(), itol = new ArrayList<>();
        final List<String[]> groupColours = new ArrayList<>(), renames = new ArrayList<>(), regroups = new ArrayList<>();
        String map, assoc, preset, output, saveProject, palette;
        Double width;
        Integer dpi;
        boolean untangle, quiet, help, version;
    }

    private static int dispatch(List<String> args) throws Exception {
        Opts o = parse(args);
        if (o.version) {
            System.out.println(TangleTree.NAME + " " + TangleTree.VERSION);
            return 0;
        }
        if (o.command == null) {
            if (o.help || (o.project == null && o.trees.isEmpty())) {
                System.out.print(help());
                return o.help ? 0 : 2;
            }
            o.command = "gui";
        }
        if (o.help) {
            System.out.print(help(o.command));
            return 0;
        }
        return execute(o);
    }

    private static Opts parse(List<String> args) throws UsageError {
        Opts o = new Opts();
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i);
            String val = null;
            if (a.startsWith("--") && a.contains("=") && !a.startsWith("--set=") && optionTakesValue(a.substring(0, a.indexOf('=')))) {
                val = a.substring(a.indexOf('=') + 1);
                a = a.substring(0, a.indexOf('='));
            }
            if (o.command == null && !a.startsWith("-") && COMMANDS.containsKey(a.toLowerCase(Locale.ROOT)) && !a.endsWith(".tangle")) {
                o.command = a.toLowerCase(Locale.ROOT);
                continue;
            }
            if (o.command == null && a.startsWith("--") && COMMANDS.containsKey(a.substring(2)) && !a.equals("--help") && !a.equals("--version")) {
                o.command = a.substring(2); // the older --render style
                continue;
            }
            switch (a) {
                case "-h", "--help", "-help", "-?" -> o.help = true;
                case "-v", "--version", "-version" -> o.version = true;
                case "-q", "--quiet" -> o.quiet = true;
                case "--debug" -> { }
                case "--untangle" -> o.untangle = true;
                case "-t", "--tree" -> {
                    String v = val != null ? val : next(args, ++i, a, o);
                    o.trees.add(slotValue(v, true, a, o));
                }
                case "--tree-number" -> o.treeNumbers.add(slotValue(val != null ? val : next(args, ++i, a, o), false, a, o));
                case "-m", "--map" -> o.map = val != null ? val : next(args, ++i, a, o);
                case "--assoc" -> o.assoc = val != null ? val : next(args, ++i, a, o);
                case "--title" -> o.titles.add(slotValue(val != null ? val : next(args, ++i, a, o), false, a, o));
                case "--outgroup" -> o.outgroups.add(slotValue(val != null ? val : next(args, ++i, a, o), false, a, o));
                case "--prune" -> o.prunes.add(slotValue(val != null ? val : next(args, ++i, a, o), false, a, o));
                case "--itol" -> o.itol.add(slotValue(val != null ? val : next(args, ++i, a, o), false, a, o));
                case "-s", "--set" -> o.sets.add(keyValue(next(args, ++i, a, o), a, o));
                case "--preset" -> o.preset = val != null ? val : next(args, ++i, a, o);
                case "--palette" -> {
                    o.palette = (val != null ? val : next(args, ++i, a, o)).toLowerCase(Locale.ROOT).replace("_", "-");
                    if (!o.palette.equals("okabe-ito")) throw new UsageError(o.command, "--palette knows only okabe-ito, got '" + o.palette + "'");
                }
                case "-w", "--width" -> o.width = number(val != null ? val : next(args, ++i, a, o), a, o);
                case "--dpi" -> o.dpi = (int) Math.round(number(val != null ? val : next(args, ++i, a, o), a, o));
                case "--group-colour", "--group-color" -> o.groupColours.add(keyValue(val != null ? val : next(args, ++i, a, o), a, o));
                case "--rename" -> o.renames.add(keyValue(val != null ? val : next(args, ++i, a, o), a, o));
                case "--regroup" -> o.regroups.add(keyValue(val != null ? val : next(args, ++i, a, o), a, o));
                case "--style", "--format" -> {
                    String el = next(args, ++i, a, o), fmt = next(args, ++i, a, o);
                    o.styles.add(new String[]{el, fmt});
                }
                case "--annotate" -> {
                    String what = next(args, ++i, a, o), taxa = next(args, ++i, a, o), text = next(args, ++i, a, o);
                    String col = i + 1 < args.size() && args.get(i + 1).startsWith("#") ? args.get(++i) : null;
                    o.annotations.add(new String[]{what, taxa, text, col});
                }
                case "--text" -> {
                    String xy = next(args, ++i, a, o), text = next(args, ++i, a, o);
                    o.texts.add(new String[]{xy, text});
                }
                case "--arrow" -> o.arrows.add(val != null ? val : next(args, ++i, a, o));
                case "--panel-letter" -> o.letters.add(val != null ? val : next(args, ++i, a, o));
                case "-o", "--output" -> o.output = val != null ? val : next(args, ++i, a, o);
                case "--save-project" -> o.saveProject = val != null ? val : next(args, ++i, a, o);
                default -> {
                    if (a.startsWith("-") && a.length() > 1 && !isNumber(a))
                        throw new UsageError(o.command, "unknown option " + a + suggestOption(a));
                    if (o.project == null && a.toLowerCase(Locale.ROOT).endsWith(".tangle") && o.positional.isEmpty()
                            && Files.exists(Path.of(a))) o.project = Path.of(a);
                    else if (o.command == null && o.project == null && a.toLowerCase(Locale.ROOT).endsWith(".tangle")) o.project = Path.of(a);
                    else o.positional.add(a);
                }
            }
        }
        // save: the last project file named is the output (it may exist already)
        if ("save".equals(o.command) && o.output == null && o.positional.isEmpty() && o.project != null && !o.trees.isEmpty()) {
            o.positional.add(o.project.toString());
            o.project = null;
        }
        if (o.command != null && "gui".equals(o.command) && o.project == null && !o.positional.isEmpty()) o.project = Path.of(o.positional.remove(0));
        return o;
    }

    private static boolean optionTakesValue(String opt) {
        return switch (opt) {
            case "--tree", "--tree-number", "--map", "--assoc", "--title", "--outgroup", "--prune", "--itol", "--preset", "--palette", "--width",
                 "--dpi", "--group-colour", "--group-color", "--rename", "--regroup", "--arrow", "--panel-letter", "--output",
                 "--save-project" -> true;
            default -> false;
        };
    }

    private static final List<String> ALL_OPTIONS = List.of("--tree", "--tree-number", "--map", "--assoc", "--title", "--outgroup",
            "--prune", "--itol", "--set", "--preset", "--palette", "--width", "--dpi", "--untangle", "--group-colour", "--rename", "--regroup",
            "--style", "--annotate", "--text", "--arrow", "--panel-letter", "--output", "--save-project", "--quiet", "--debug",
            "--help", "--version");

    private static String suggestOption(String a) {
        String best = null;
        int bd = Integer.MAX_VALUE;
        List<String> all = new ArrayList<>(ALL_OPTIONS);
        for (String c : COMMANDS.keySet()) all.add("--" + c);
        for (String c : all) {
            int d = distance(a.toLowerCase(Locale.ROOT), c);
            if (d < bd) {
                bd = d;
                best = c;
            }
        }
        if (best != null && COMMANDS.containsKey(best.substring(2))) best = best.substring(2);
        return best != null && bd <= 3 ? " (did you mean " + best + "?)" : "";
    }

    private static String next(List<String> args, int i, String opt, Opts o) throws UsageError {
        if (i >= args.size()) throw new UsageError(o.command, opt + " needs a value");
        return args.get(i);
    }

    private static String[] slotValue(String v, boolean slotOptional, String opt, Opts o) throws UsageError {
        if (v.length() >= 2 && v.charAt(1) == '=' && Settings.LETTERS.indexOf(Character.toUpperCase(v.charAt(0))) >= 0)
            return new String[]{String.valueOf(Character.toUpperCase(v.charAt(0))), v.substring(2)};
        if (slotOptional) return new String[]{"", v};
        throw new UsageError(o.command, opt + " needs SLOT=VALUE with a slot from A to F, e.g. " + opt + " B=...");
    }

    private static String[] keyValue(String v, String opt, Opts o) throws UsageError {
        int e = v.indexOf('=');
        if (e <= 0) throw new UsageError(o.command, opt + " needs KEY=VALUE, got '" + v + "'");
        return new String[]{v.substring(0, e).strip(), v.substring(e + 1)};
    }

    private static double number(String v, String opt, Opts o) throws UsageError {
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            throw new UsageError(o.command, opt + " needs a number, got '" + v + "'");
        }
    }

    private static boolean isNumber(String s) {
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ help

    static String help() {
        StringBuilder b = new StringBuilder();
        b.append(TangleTree.NAME).append(' ').append(TangleTree.VERSION)
                .append(": tanglegrams of two to six phylogenetic trees\n\n")
                .append("Usage:\n")
                .append("  java -jar TangleTree.jar                       start the desktop application\n")
                .append("  java -jar TangleTree.jar PROJECT.tangle        open a project in the desktop application\n")
                .append("  java -jar TangleTree.jar COMMAND [INPUT] [OPTIONS] [ARGUMENTS]\n\n")
                .append("Commands:\n");
        for (Command c : COMMANDS.values())
            b.append(String.format(Locale.ROOT, "  %-13s %s%n", c.name, c.summary));
        b.append('\n').append(OPTIONS).append('\n').append(EXAMPLES);
        return b.toString();
    }

    static String help(String command) {
        Command c = COMMANDS.get(command);
        if (c == null) return help();
        StringBuilder b = new StringBuilder();
        b.append("Usage: java -jar TangleTree.jar ").append(c.name);
        boolean input = !Set.of("demo", "icons", "version", "help").contains(c.name);
        if (input) b.append(" [PROJECT.tangle] [-t TREE ...] [OPTIONS]");
        if (!c.args.isEmpty()) b.append(' ').append(c.args);
        b.append("\n\n").append(cap(c.summary)).append(".\n");
        if (!c.details.isEmpty()) b.append(c.details).append('\n');
        if (input) b.append('\n').append(OPTIONS);
        return b.toString();
    }

    private static final String EXAMPLES = """
            Examples:
              # three trees with different taxa, names and groups from a table, PDF and PNG
              java -jar TangleTree.jar render -t nuclear.tre -t plastome.tre -t mito.tre -m taxa.tsv \\
                   --title A="Nuclear (ASTRAL)" --title B="Plastome (ML)" --title C="Mitochondrion (ML)" \\
                   --outgroup A=Waterfall_13489 --outgroup B=Waterfall_13489 --outgroup C=Waterfall_13489 \\
                   --set keepSharedOnly=false --set shorterTrees=STRETCH --preset nature2 fig.pdf fig.png

              # change a saved project from a script, and save the result as a new project
              java -jar TangleTree.jar render project.tangle --set labelPt=8 \\
                   --style "tip:*:Okada 7303" "bold=true;colour=#D55E00" --save-project project2.tangle fig.svg

              # stop a pipeline when the figure breaks journal limits
              java -jar TangleTree.jar check project.tangle --preset cell2 || exit 1

              # gene trees against the species tree, one page each
              java -jar TangleTree.jar batch species.tangle B genetrees.pdf genes/*.treefile

              # every setting containing 'colour'
              java -jar TangleTree.jar settings colour
            """;

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ building the session

    private static Settings settings(Opts o) throws Exception {
        Settings s;
        if (o.project != null) {
            if (!Files.exists(o.project)) throw new IOException("project not found: " + o.project);
            s = Settings.load(o.project);
        } else {
            s = new Settings();
        }
        // trees
        int nextFree = 0;
        boolean fromScratch = o.project == null;
        for (String[] t : o.trees) {
            Path p = Path.of(t[1]);
            if (!Files.exists(p)) throw new IOException("tree file not found: " + p);
            int slot;
            if (t[0].isEmpty()) {
                if (!fromScratch) {
                    slot = nextFree++;
                } else {
                    while (nextFree < Settings.MAX_TREES && !s.trees[nextFree].path.isBlank()) nextFree++;
                    slot = nextFree++;
                }
                if (slot >= Settings.MAX_TREES) throw new UsageError(o.command, "at most " + Settings.MAX_TREES + " trees can be drawn");
            } else slot = Settings.LETTERS.indexOf(t[0]);
            s.trees[slot].path = p.toAbsolutePath().normalize().toString();
            if (fromScratch && s.trees[slot].title.isBlank()) s.trees[slot].title = titleFromFile(p);
        }
        for (String[] t : o.treeNumbers) s.trees[Settings.LETTERS.indexOf(t[0])].treeIndexInFile = (int) number(t[1], "--tree-number", o);
        if (o.map != null) s.mappingFile = existing(o.map, "mapping table").toString();
        if (o.assoc != null) s.associationFile = existing(o.assoc, "association table").toString();
        for (String[] t : o.titles) s.trees[Settings.LETTERS.indexOf(t[0])].title = t[1];
        for (String[] t : o.outgroups) s.trees[Settings.LETTERS.indexOf(t[0])].outgroup = t[1];
        for (String[] t : o.prunes) s.trees[Settings.LETTERS.indexOf(t[0])].prune = t[1];
        for (String[] kv : o.sets) set(s, kv[0], kv[1], o);
        if (o.preset != null) {
            Preflight.Preset p = preset(o.preset, o);
            Preflight.apply(s, p);
        }
        if (o.width != null) s.figureWidthMm = o.width;
        if (o.dpi != null) s.dpi = o.dpi;
        if (o.untangle) s.savedOrders.clear();
        return s;
    }

    private static Path existing(String f, String what) throws IOException {
        Path p = Path.of(f);
        if (!Files.exists(p)) throw new IOException(what + " not found: " + p);
        return p.toAbsolutePath().normalize();
    }

    private static String titleFromFile(Path p) {
        String n = p.getFileName().toString();
        int dot = n.indexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    private static Preflight.Preset preset(String name, Opts o) throws UsageError {
        String n = name.toLowerCase(Locale.ROOT).replace(" ", "").replace("-", "").replace("_", "");
        Map<String, String> codes = new LinkedHashMap<>();
        codes.put("custom", "Custom");
        codes.put("nature1", "Nature, single column (89 mm)");
        codes.put("nature1.5", "Nature, 1.5 columns (120 mm)");
        codes.put("nature2", "Nature, double column (183 mm)");
        codes.put("elsevier1", "Elsevier, single column (90 mm)");
        codes.put("elsevier2", "Elsevier, double column (190 mm)");
        codes.put("cell1", "Cell Press, single column (85 mm)");
        codes.put("cell1.5", "Cell Press, 1.5 columns (114 mm)");
        codes.put("cell2", "Cell Press, double column (174 mm)");
        codes.put("bmc1", "BMC, single column (85 mm)");
        codes.put("bmc2", "BMC, double column (176 mm)");
        if (codes.containsKey(n)) return Preflight.preset(codes.get(n));
        for (Preflight.Preset p : Preflight.PRESETS) if (p.name().equalsIgnoreCase(name)) return p;
        throw new UsageError(o.command, "unknown preset '" + name + "'; use one of " + String.join(", ", codes.keySet()));
    }

    /** Session with every option applied; styles are resolved against a first drawing. */
    private static Session session(Opts o) throws Exception {
        Settings s = settings(o);
        if (s.trees[0].path.isBlank() && loadedCount(s) == 0)
            throw new UsageError(o.command, "no trees: give a project file or tree files with -t FILE");
        Session ses = new Session(s);
        ses.loadAll();
        if (!ses.loadErrors.isEmpty()) throw new IOException(String.join("\n  ", ses.loadErrors));
        ses.rebuild(true);
        if (ses.loaded().size() < 2 && !"info".equals(o.command))
            throw new UsageError(o.command, "a tanglegram needs at least two trees; only " + ses.loaded().size() + " was given");
        List<String> fatal = ses.fatalProblems();
        if (!fatal.isEmpty() && !"info".equals(o.command)) throw new IOException(String.join("\n  ", fatal));
        boolean again = false;
        for (String[] t : o.itol) {
            int slot = Settings.LETTERS.indexOf(t[0]);
            String msg = Interop.readItol(ses, slot, Files.readString(existing(t[1], "iTOL file")));
            note(o, "Tree " + t[0] + ", " + Path.of(t[1]).getFileName() + ": " + msg);
            again = true;
        }
        for (String[] kv : o.renames) {
            ses.s.displayOverrides.put(taxonKey(ses, kv[0], o), kv[1]);
            again = true;
        }
        for (String[] kv : o.regroups) {
            ses.s.groupOverrides.put(taxonKey(ses, kv[0], o), kv[1].strip());
            again = true;
        }
        if (again) ses.rebuild(false);
        if (o.palette != null) note(o, Preflight.applySafePalette(ses));
        for (String[] kv : o.groupColours) {
            Settings.GroupStyle g = null;
            for (Settings.GroupStyle q : ses.s.groups) if (q.name.equalsIgnoreCase(kv[0].strip())) g = q;
            if (g == null) {
                List<String> names = new ArrayList<>();
                for (Settings.GroupStyle q : ses.s.groups) names.add(q.name);
                throw new UsageError(o.command, "no group named '" + kv[0] + "'; groups are " + (names.isEmpty() ? "none" : String.join(", ", names)));
            }
            g.colour = colour(kv[1], "--group-colour", o);
            g.shade = g.colour;
        }
        for (String[] an : o.annotations) annotate(ses, an, o);
        for (String[] t : o.texts) {
            double[] xy = numbers(t[0], 2, "--text", o);
            Settings.Free f = new Settings.Free();
            f.kind = Settings.Free.Kind.TEXT;
            f.x = xy[0] * Renderer.MM;
            f.y = xy[1] * Renderer.MM;
            f.text = t[1];
            ses.s.free.add(f);
        }
        for (String a : o.arrows) {
            double[] v = numbers(a, 4, "--arrow", o);
            Settings.Free f = new Settings.Free();
            f.kind = Settings.Free.Kind.ARROW;
            f.x = v[0] * Renderer.MM;
            f.y = v[1] * Renderer.MM;
            f.x2 = v[2] * Renderer.MM;
            f.y2 = v[3] * Renderer.MM;
            ses.s.free.add(f);
        }
        for (String l : o.letters) {
            Settings.Free f = new Settings.Free();
            f.x = 0;
            f.y = 9;
            f.text = l;
            ses.s.free.add(f);
            Style st = new Style();
            st.bold = true;
            st.size = 12;
            ses.s.styles.put(Style.key(Style.Part.FREE, -1, f.id), st);
        }
        if (!o.styles.isEmpty()) {
            Renderer r = new Renderer(ses, null);
            r.render();
            for (String[] st : o.styles) style(ses, r, st[0], st[1], o);
        }
        return ses;
    }

    private static int loadedCount(Settings s) {
        int n = 0;
        for (Settings.TreeSettings t : s.trees) if (!t.path.isBlank()) n++;
        return n;
    }

    private static double[] numbers(String v, int n, String opt, Opts o) throws UsageError {
        String[] f = v.split(",");
        if (f.length != n) throw new UsageError(o.command, opt + " needs " + n + " numbers separated by commas, got '" + v + "'");
        double[] r = new double[n];
        for (int i = 0; i < n; i++) r[i] = number(f[i].strip(), opt, o);
        return r;
    }

    /** The match key of a tip named by raw label or display name. */
    private static String taxonKey(Session ses, String name, Opts o) throws UsageError {
        String n = name.strip();
        for (int i : ses.loaded()) {
            if (ses.work[i] == null) continue;
            for (Node l : ses.work[i].leaves()) {
                Taxa.Info in = ses.infoOf(i, l);
                if (in == null) continue;
                if (n.equals(in.raw) || n.equals(Taxa.plain(in.display)) || n.equals(in.key)) return in.key;
            }
        }
        throw new UsageError(o.command, "no tip named '" + name + "' in any tree");
    }

    private static void annotate(Session ses, String[] an, Opts o) throws UsageError {
        String[] w = an[0].split(":", 2);
        if (w.length != 2 || w[0].length() != 1 || Settings.LETTERS.indexOf(Character.toUpperCase(w[0].charAt(0))) < 0)
            throw new UsageError(o.command, "--annotate needs SLOT:KIND, e.g. B:clade-label, got '" + an[0] + "'");
        Settings.Annotation a = new Settings.Annotation();
        a.tree = Settings.LETTERS.indexOf(Character.toUpperCase(w[0].charAt(0)));
        a.type = switch (w[1].toLowerCase(Locale.ROOT).replace('_', '-')) {
            case "clade-label", "label" -> Settings.AnnType.CLADE_LABEL;
            case "branch", "branch-label", "highlight" -> Settings.AnnType.BRANCH;
            case "clade-colour", "clade-color", "colour", "color" -> Settings.AnnType.CLADE_COLOUR;
            case "clade-shade", "shade", "shading" -> Settings.AnnType.CLADE_SHADE;
            default -> throw new UsageError(o.command, "--annotate kind must be clade-label, branch, clade-colour or clade-shade, got '" + w[1] + "'");
        };
        List<String> taxa = new ArrayList<>();
        for (String t : an[1].split(";")) if (!t.isBlank()) taxa.add(t.strip());
        if (taxa.isEmpty()) throw new UsageError(o.command, "--annotate needs at least one taxon");
        a.taxa = String.join("; ", taxa);
        a.text = an[2];
        if (a.type == Settings.AnnType.BRANCH || a.type == Settings.AnnType.CLADE_SHADE) a.legend = an[2];
        if (a.type == Settings.AnnType.CLADE_SHADE) a.text = "";
        if (an[3] != null) {
            String c = an[3];
            int at = c.indexOf('@');
            if (at > 0 && a.type == Settings.AnnType.CLADE_SHADE) {
                // e.g. #3B6FB6@60 or #3B6FB6@60solid: opacity in percent, solid for no fade
                String op = c.substring(at + 1).strip().toLowerCase(Locale.ROOT);
                c = c.substring(0, at);
                if (op.endsWith("solid")) {
                    a.fade = false;
                    op = op.substring(0, op.length() - 5);
                }
                double v = Settings.parseD(op.replace("%", ""), Double.NaN);
                if (Double.isNaN(v) || v < 0 || v > 100)
                    throw new UsageError(o.command, "--annotate opacity must be 0 to 100, as in #3B6FB6@60, got '" + an[3] + "'");
                a.opacity = v / 100;
            }
            a.colour = colour(c, "--annotate", o);
        }
        ses.s.annotations.add(a);
    }

    // ------------------------------------------------------------------ --set

    /** Every public setting: key → [owner, field]. Tree settings are listed as treeA.key and so on. */
    private static Map<String, Object[]> fields(Settings s) {
        Map<String, Object[]> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Field f : Settings.class.getDeclaredFields()) if (usable(f)) m.put(f.getName(), new Object[]{s, f});
        for (int i = 0; i < Settings.MAX_TREES; i++)
            for (Field f : Settings.TreeSettings.class.getDeclaredFields())
                if (usable(f)) m.put("tree" + Settings.LETTERS.charAt(i) + "." + f.getName(), new Object[]{s.trees[i], f});
        return m;
    }

    private static boolean usable(Field f) {
        int m = f.getModifiers();
        if (!Modifier.isPublic(m) || Modifier.isStatic(m) || Modifier.isFinal(m)) return false;
        Class<?> t = f.getType();
        return t == double.class || t == int.class || t == long.class || t == boolean.class || t == String.class || t == Color.class || t.isEnum();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(Settings s, String key, String value, Opts o) throws UsageError {
        String k = key;
        // shorthand: A.title for treeA.title
        if (k.length() > 2 && k.charAt(1) == '.' && Settings.LETTERS.indexOf(Character.toUpperCase(k.charAt(0))) >= 0)
            k = "tree" + Character.toUpperCase(k.charAt(0)) + k.substring(1);
        if (k.length() > 5 && k.regionMatches(true, 0, "tree", 0, 4) && k.charAt(5) == '.')
            k = "tree" + Character.toUpperCase(k.charAt(4)) + k.substring(5);
        Map<String, Object[]> all = fields(s);
        Object[] of = all.get(k);
        if (of == null) throw new UsageError(o.command, "unknown setting '" + key + "'" + suggestSetting(k, all.keySet()));
        Field f = (Field) of[1];
        Object owner = of[0];
        Class<?> t = f.getType();
        String v = value.strip();
        String opt = "--set " + key;
        try {
            if (t == double.class) f.setDouble(owner, number(v, opt, o));
            else if (t == int.class || t == long.class) {
                double d = number(v, opt, o);
                if (d != Math.rint(d)) throw new UsageError(o.command, opt + " needs a whole number, got '" + v + "'");
                if (t == int.class) f.setInt(owner, (int) d);
                else f.setLong(owner, (long) d);
            } else if (t == boolean.class) f.setBoolean(owner, bool(v, opt, o));
            else if (t == Color.class) f.set(owner, colour(v, opt, o));
            else if (t.isEnum()) {
                Object hit = null;
                List<String> names = new ArrayList<>();
                for (Object c : t.getEnumConstants()) {
                    Enum<?> e = (Enum<?>) c;
                    names.add(e.name());
                    String norm = v.replace('-', '_').replace(' ', '_');
                    if (e.name().equalsIgnoreCase(norm) || c.toString().equalsIgnoreCase(v)) hit = c;
                }
                if (hit == null) throw new UsageError(o.command, opt + " must be one of " + String.join(", ", names) + ", got '" + v + "'");
                f.set(owner, hit);
            } else {
                if ((f.getName().equals("path") || f.getName().endsWith("File")) && !value.isBlank() && !value.startsWith("demo:"))
                    f.set(owner, existing(value, f.getName()).toString());
                else f.set(owner, value);
            }
        } catch (IllegalAccessException | IOException e) {
            throw new UsageError(o.command, opt + ": " + e.getMessage());
        }
    }

    private static String suggestSetting(String k, Set<String> keys) {
        String low = k.toLowerCase(Locale.ROOT);
        List<String> close = new ArrayList<>();
        for (String c : keys) {
            String cl = c.toLowerCase(Locale.ROOT);
            if (c.startsWith("tree") && !c.startsWith("treeA.") && !low.startsWith("tree")) continue;
            if (distance(low, cl) <= 2 || (low.length() >= 4 && cl.contains(low))) close.add(c);
        }
        if (close.isEmpty()) {
            Map<String, String[]> help = settingsHelp();
            String words = k.replaceAll("^tree[A-Fa-fX]\\.", "").replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
            for (Map.Entry<String, String[]> e : help.entrySet()) {
                String d = (e.getValue()[1] + " " + e.getValue()[2]).toLowerCase(Locale.ROOT);
                if (words.length() >= 4 && d.contains(words)) close.add(e.getKey());
            }
        }
        if (close.isEmpty()) return "; run 'java -jar TangleTree.jar settings WORD' to search the list";
        return "; did you mean " + String.join(", ", close.subList(0, Math.min(5, close.size()))) + "?";
    }

    private static boolean bool(String v, String opt, Opts o) throws UsageError {
        return switch (v.toLowerCase(Locale.ROOT)) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0" -> false;
            default -> throw new UsageError(o.command, opt + " needs true or false, got '" + v + "'");
        };
    }

    private static final Map<String, Color> NAMED = new LinkedHashMap<>();

    static {
        NAMED.put("black", Color.BLACK);
        NAMED.put("white", Color.WHITE);
        NAMED.put("grey", new Color(0x999999));
        NAMED.put("gray", new Color(0x999999));
        NAMED.put("red", new Color(0xD62728));
        NAMED.put("blue", new Color(0x0072B2));
        NAMED.put("green", new Color(0x009E73));
        NAMED.put("orange", new Color(0xE69F00));
        NAMED.put("vermilion", new Color(0xD55E00));
        NAMED.put("skyblue", new Color(0x56B4E9));
        NAMED.put("yellow", new Color(0xF0E442));
        NAMED.put("purple", new Color(0xCC79A7));
    }

    static Color colour(String v, String opt, Opts o) throws UsageError {
        String s = v.strip();
        Color named = NAMED.get(s.toLowerCase(Locale.ROOT).replace(" ", ""));
        if (named != null) return named;
        if (s.matches("#?[0-9A-Fa-f]{6}")) return Color.decode(s.startsWith("#") ? s : "#" + s);
        if (s.matches("#?[0-9A-Fa-f]{8}")) {
            long x = Long.parseLong(s.replace("#", ""), 16);
            return new Color((int) (x >> 8) & 0xFFFFFF | (int) (x & 0xFF) << 24, true);
        }
        throw new UsageError(o == null ? null : o.command, opt + " needs a colour such as #D55E00 or "
                + String.join(", ", NAMED.keySet()) + ", got '" + v + "'");
    }

    // ------------------------------------------------------------------ --style

    private static void style(Session ses, Renderer r, String element, String format, Opts o) throws UsageError {
        String[] e = element.split(":", 3);
        Style.Part part = null;
        for (Style.Part p : Style.Part.values()) if (p.key().equalsIgnoreCase(e[0].strip())) part = p;
        if (part == null) {
            List<String> names = new ArrayList<>();
            for (Style.Part p : Style.Part.values()) names.add(p.key());
            throw new UsageError(o.command, "--style part must be one of " + String.join(", ", names) + ", got '" + e[0] + "'");
        }
        int tree = -1;
        if (e.length > 1 && !e[1].isBlank() && !e[1].equals("*")) {
            tree = Settings.LETTERS.indexOf(Character.toUpperCase(e[1].strip().charAt(0)));
            if (tree < 0 || e[1].strip().length() != 1) throw new UsageError(o.command, "--style slot must be A to F or *, got '" + e[1] + "'");
        }
        String target = e.length > 2 ? e[2].strip() : "*";
        Style st = parseStyle(format, o);
        if (target.isEmpty() || target.equals("*")) {
            merge(ses.s, Style.key(part, tree, null), st);
            return;
        }
        final Style.Part fp = part;
        final int ft = tree;
        List<Renderer.Pick> cands = new ArrayList<>();
        for (Renderer.Pick p : r.picks) if (p.part() == fp && (ft < 0 || p.tree() == ft)) cands.add(p);
        Set<String> keys = new LinkedHashSet<>();
        if (target.contains(";")) {
            // a clade: the smallest clade holding every named tip, in each tree in scope
            List<String> names = new ArrayList<>();
            for (String t : target.split(";")) if (!t.isBlank()) names.add(t.strip());
            for (int ti : ses.drawn()) {
                if (ft >= 0 && ti != ft) continue;
                List<Node> tips = new ArrayList<>();
                for (Node l : ses.work[ti].leaves()) if (named(ses, ti, l, names)) tips.add(l);
                if (tips.size() < 2) continue;
                Node m = Tree.mrca(tips);
                for (Renderer.Pick p : cands) if (p.tree() == ti && p.node() == m) keys.add(Style.key(fp, ti, p.id()));
            }
        } else {
            for (Renderer.Pick p : cands) {
                if (p.part() == Style.Part.TITLE || p.part() == Style.Part.SUBTITLE) {
                    keys.add(Style.key(fp, p.tree(), p.id()));
                    continue;
                }
                Node n = p.node();
                boolean hit = n != null && n.isLeaf() && named(ses, p.tree(), n, List.of(target));
                if (!hit && p.what() != null && Taxa.plain(p.what()).equalsIgnoreCase(target)) hit = true;
                if (!hit && p.id() != null && p.id().equals(target)) hit = true;
                if (hit) keys.add(Style.key(fp, p.tree(), p.id()));
            }
        }
        if (keys.isEmpty())
            throw new UsageError(o.command, "--style " + element + ": no " + part.label.toLowerCase(Locale.ROOT) + " matches '" + target + "'"
                    + (ft >= 0 ? " in tree " + Settings.LETTERS.charAt(ft) : ""));
        for (String k : keys) merge(ses.s, k, st);
    }

    private static boolean named(Session ses, int tree, Node l, List<String> names) {
        Taxa.Info in = ses.infoOf(tree, l);
        for (String n : names) {
            if (n.equals(l.label)) return true;
            if (in != null && (n.equals(in.raw) || n.equalsIgnoreCase(Taxa.plain(in.display)) || n.equals(in.key))) return true;
            if (l.wedge != null) for (Node w : l.wedge) if (n.equals(w.label)) return true;
        }
        return false;
    }

    private static void merge(Settings s, String key, Style st) {
        Style old = s.styles.get(key);
        s.styles.put(key, old == null ? st : st.over(old));
    }

    private static Style parseStyle(String format, Opts o) throws UsageError {
        Style st = new Style();
        for (String kv : format.split("[;,]")) {
            if (kv.isBlank()) continue;
            int e = kv.indexOf('=');
            String k = (e < 0 ? kv : kv.substring(0, e)).strip().toLowerCase(Locale.ROOT), v = e < 0 ? "true" : kv.substring(e + 1).strip();
            String opt = "--style " + k;
            switch (k) {
                case "colour", "color" -> st.colour = colour(v, opt, o);
                case "font" -> st.font = v;
                case "size" -> st.size = number(v, opt, o);
                case "bold" -> st.bold = bool(v, opt, o);
                case "italic" -> st.italic = bool(v, opt, o);
                case "dashed" -> st.dashed = bool(v, opt, o);
                case "width" -> st.width = number(v, opt, o);
                case "hidden", "hide" -> st.hidden = bool(v, opt, o);
                case "clade" -> st.clade = bool(v, opt, o);
                case "text" -> st.text = v;
                case "dx" -> st.dx = number(v, opt, o) * Renderer.MM;
                case "dy" -> st.dy = number(v, opt, o) * Renderer.MM;
                default -> throw new UsageError(o.command, "unknown --style key '" + k
                        + "'; use colour, font, size, bold, italic, dashed, width, hidden, text, clade, dx or dy");
            }
        }
        return st;
    }

    // ------------------------------------------------------------------ running a command

    private static int execute(Opts o) throws Exception {
        String c = o.command;
        List<String> pos = new ArrayList<>(o.positional);
        if (o.output != null) pos.add(0, o.output);
        switch (c) {
            case "gui" -> {
                if (java.awt.GraphicsEnvironment.isHeadless())
                    throw new IOException("no display was found, so the window cannot open; use the commands listed by --help instead");
                MainFrame.launch(o.project == null ? null : o.project.toString());
                return -1;
            }
            case "help" -> {
                System.out.print(pos.isEmpty() ? help() : help(pos.get(0)));
                return 0;
            }
            case "version" -> {
                System.out.println(TangleTree.NAME + " " + TangleTree.VERSION);
                return 0;
            }
            case "demo" -> {
                return TangleTree.demo(Path.of(pos.isEmpty() ? "tangletree_demo" : pos.get(0)));
            }
            case "icons" -> {
                Path dir = Path.of(pos.isEmpty() ? "icons" : pos.get(0));
                Files.createDirectories(dir);
                for (int sz : new int[]{16, 24, 32, 48, 64, 128, 256, 512, 1024}) {
                    BufferedImage img = Logo.image(sz);
                    ImageIO.write(img, "png", dir.resolve("tangletree_" + sz + ".png").toFile());
                }
                note(o, "wrote icons to " + dir);
                return 0;
            }
            case "settings" -> {
                Settings s = o.project != null || !o.sets.isEmpty() || !o.trees.isEmpty() ? settings(o) : new Settings();
                System.out.print(settingsList(s, pos.isEmpty() ? "" : pos.get(0)));
                return 0;
            }
            default -> { }
        }
        Session ses = session(o);
        warnings(ses);
        int status = 0;
        switch (c) {
            case "render" -> {
                if (pos.isEmpty()) throw new UsageError(c, "render needs an output file, e.g. figure.pdf");
                if (ses.s.cophyloInFigure) ses.runCophylo(null);
                for (int i = 0; i < pos.size(); i++) {
                    String out = pos.get(i);
                    if (isNumber(out)) continue;
                    String ext = out.toLowerCase(Locale.ROOT).replaceAll(".*\\.", "");
                    if (!Set.of("pdf", "svg", "png", "tif", "tiff").contains(ext))
                        throw new UsageError(c, "cannot tell the format of '" + out + "'; end it with .pdf, .svg, .png or .tif");
                    int dpi = ses.s.dpi;
                    if (i + 1 < pos.size() && isNumber(pos.get(i + 1))) ses.s.dpi = (int) Double.parseDouble(pos.get(i + 1));
                    Path p = Path.of(out);
                    if (p.toAbsolutePath().getParent() != null) Files.createDirectories(p.toAbsolutePath().getParent());
                    Exporter.export(ses, p);
                    ses.s.dpi = dpi;
                    note(o, "wrote " + out);
                }
                report(ses, o);
            }
            case "check" -> {
                Preflight.Report rep = Preflight.check(ses);
                write(pos, rep.text(), o);
                if (!rep.problems.isEmpty()) status = 3;
            }
            case "methods" -> {
                if (ses.s.cophyloInFigure) ses.runCophylo(null);
                Methods.Text t = Methods.build(ses);
                write(pos, "METHODS\n\n" + t.methods() + "\n\nFIGURE CAPTION\n\n" + t.caption() + "\n", o);
            }
            case "compare" -> write(pos, Compare.table(ses) + "\n" + Compare.conflictTable(ses), o);
            case "cophylo" -> {
                ses.runCophylo(null);
                StringBuilder txt = new StringBuilder();
                Path dir = pos.isEmpty() ? null : Path.of(pos.get(0));
                if (dir != null) Files.createDirectories(dir);
                for (int k = 0; k < ses.cophylo.length; k++) {
                    if (ses.cophylo[k] == null) continue;
                    txt.append("PAIR ").append(k + 1).append("\n\n").append(Cophylo.report(ses, ses.cophylo[k])).append("\n");
                    if (dir != null) Files.writeString(dir.resolve("cophylo_links_pair" + (k + 1) + ".tsv"), Cophylo.linkTable(ses.cophylo[k]));
                }
                if (txt.length() == 0) txt.append("No pair of neighbouring trees could be tested.\n");
                if (dir != null) {
                    Files.writeString(dir.resolve("cophylo_report.txt"), txt);
                    note(o, "wrote " + dir.resolve("cophylo_report.txt"));
                } else System.out.print(txt);
            }
            case "figtree" -> {
                if (pos.isEmpty()) throw new UsageError(c, "figtree needs an output file, e.g. coloured.nex");
                Files.writeString(Path.of(pos.get(0)), Interop.figTreeNexus(ses));
                note(o, "wrote " + pos.get(0));
            }
            case "export-trees" -> {
                if (pos.isEmpty()) throw new UsageError(c, "export-trees needs an output folder");
                for (Path p : ses.exportTrees(Path.of(pos.get(0)))) note(o, "wrote " + p);
            }
            case "batch" -> {
                if (pos.size() < 3) throw new UsageError(c, "batch needs SLOT OUTPUT.pdf and at least one tree file");
                int slot = Settings.LETTERS.indexOf(pos.get(0).toUpperCase(Locale.ROOT));
                if (slot < 0 || pos.get(0).length() != 1) throw new UsageError(c, "batch slot must be a letter from A to F, got '" + pos.get(0) + "'");
                List<Path> files = new ArrayList<>();
                List<String> missing = new ArrayList<>();
                for (String f : pos.subList(2, pos.size())) {
                    if (Files.exists(Path.of(f))) files.add(Path.of(f));
                    else missing.add(f);
                }
                if (files.isEmpty()) throw new UsageError(c, "none of the tree files exist: " + String.join(", ", missing)
                        + (missing.size() == 1 && missing.get(0).contains("*") ? " (the pattern matched no file)" : ""));
                Path out = Path.of(pos.get(1));
                Exporter.Batch b = Exporter.batch(ses, slot, files, out, o.quiet ? m -> { } : System.out::println);
                Path tsv = out.resolveSibling(out.getFileName().toString().replaceFirst("\\.pdf$", "") + "_summary.tsv");
                Files.writeString(tsv, b.summary());
                note(o, "wrote " + out + " (" + b.pages() + (b.pages() == 1 ? " page" : " pages") + ") and " + tsv);
                List<String> skip = new ArrayList<>(b.skipped());
                for (String m : missing) skip.add(m + ": file not found");
                if (!skip.isEmpty()) {
                    System.err.println("tangletree: " + skip.size() + (skip.size() == 1 ? " input was" : " inputs were") + " skipped:");
                    for (String m : skip) System.err.println("  " + m);
                    status = 4;
                }
            }
            case "save" -> {
                if (pos.isEmpty() && o.saveProject == null) throw new UsageError(c, "save needs an output file, e.g. project.tangle");
                if (!pos.isEmpty()) save(ses, Path.of(pos.get(0)), o);
            }
            case "info" -> System.out.print(info(ses));
            default -> throw new UsageError(null, "unknown command " + c);
        }
        if (o.saveProject != null) save(ses, Path.of(o.saveProject), o);
        return status;
    }

    private static void save(Session ses, Path p, Opts o) throws IOException {
        ses.s.savedOrders.clear();
        for (int i : ses.loaded()) if (ses.work[i] != null) ses.s.savedOrders.put(i, Untangle.order(ses.work[i], ses.keyFn()));
        ses.s.save(p);
        note(o, "wrote " + p);
    }

    private static void write(List<String> pos, String txt, Opts o) throws IOException {
        if (pos.isEmpty()) System.out.print(txt);
        else {
            Files.writeString(Path.of(pos.get(0)), txt);
            note(o, "wrote " + pos.get(0));
        }
    }

    private static void note(Opts o, String msg) {
        if (!o.quiet) System.out.println(msg);
    }

    /** Warnings go to the error stream, even with --quiet, so that a script's log shows them. */
    private static void warnings(Session ses) {
        for (String m : ses.messages) if (Session.isWarning(m)) System.err.println("tangletree: warning: " + m);
    }

    private static void report(Session ses, Opts o) {
        if (o.quiet) return;
        for (String m : ses.messages) if (!Session.isWarning(m)) System.out.println("  " + m);
        List<Integer> d = ses.drawn();
        for (int k = 0; k < ses.crossings.length && k + 1 < d.size(); k++)
            if (ses.crossings[k] >= 0)
                System.out.println("  crossings " + Settings.LETTERS.charAt(d.get(k)) + "-" + Settings.LETTERS.charAt(d.get(k + 1)) + ": " + ses.crossings[k]);
    }

    static String info(Session ses) {
        StringBuilder b = new StringBuilder();
        b.append("tree\ttips\tinternal_nodes\ttitle\tfile\n");
        for (int i : ses.loaded()) {
            Tree t = ses.work[i];
            if (t == null) continue;
            b.append(Settings.LETTERS.charAt(i)).append('\t').append(t.leaves().size()).append('\t').append(t.internalNodes().size())
                    .append('\t').append(ses.s.trees[i].title).append('\t').append(ses.s.trees[i].path).append('\n');
        }
        b.append("\ngroup\tcolour\n");
        for (Settings.GroupStyle g : ses.s.groups) b.append(g.name).append('\t').append(Settings.hex(g.colour)).append('\n');
        List<Integer> d = ses.drawn();
        b.append("\npair\tcrossings\n");
        for (int k = 0; k + 1 < d.size(); k++)
            b.append(Settings.LETTERS.charAt(d.get(k))).append('-').append(Settings.LETTERS.charAt(d.get(k + 1))).append('\t')
                    .append(ses.crossings[k]).append('\n');
        if (!ses.messages.isEmpty()) {
            b.append("\nmessages\n");
            for (String m : ses.messages) b.append(m).append('\n');
        }
        return b.toString();
    }

    /** Tab, label and description of each setting, as the GUI shows them (written by tools/settings_help.py). */
    static Map<String, String[]> settingsHelp() {
        Map<String, String[]> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        try (java.io.InputStream in = Cli.class.getResourceAsStream("settings_help.tsv")) {
            if (in == null) return m;
            String[] lines = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n");
            for (int i = 1; i < lines.length; i++) {
                String[] c = lines[i].split("\t", -1);
                if (c.length >= 4) m.put(c[0], new String[]{c[1], c[2], c[3]});
            }
        } catch (IOException e) {
            // no descriptions; the list still works
        }
        return m;
    }

    static String settingsList(Settings s, String filter) {
        StringBuilder b = new StringBuilder();
        b.append("key\ttype\tvalue\tGUI place and description\n");
        String f = filter.toLowerCase(Locale.ROOT);
        Map<String, String[]> help = settingsHelp();
        for (Map.Entry<String, Object[]> e : fields(s).entrySet()) {
            String k = e.getKey();
            if (k.startsWith("tree") && k.charAt(5) == '.' && k.charAt(4) != 'A') continue;
            String hk = k.startsWith("treeA.") ? "treeX." + k.substring(6) : k;
            String[] h = help.get(hk);
            String desc = h == null ? "" : (h[0].isEmpty() ? "" : h[0] + " › ") + h[1] + (h[2].isEmpty() ? "" : ": " + h[2]);
            if (!f.isEmpty() && !k.toLowerCase(Locale.ROOT).contains(f) && !desc.toLowerCase(Locale.ROOT).contains(f)) continue;
            Field fd = (Field) e.getValue()[1];
            Object v;
            try {
                v = fd.get(e.getValue()[0]);
            } catch (IllegalAccessException x) {
                continue;
            }
            String type;
            Class<?> t = fd.getType();
            if (t == double.class) type = "number";
            else if (t == int.class || t == long.class) type = "whole number";
            else if (t == boolean.class) type = "true/false";
            else if (t == Color.class) type = "colour";
            else if (t.isEnum()) {
                List<String> names = new ArrayList<>();
                for (Object c : t.getEnumConstants()) names.add(((Enum<?>) c).name());
                type = String.join("|", names);
            } else type = fd.getName().equals("path") || fd.getName().endsWith("File") ? "file" : "text";
            String sv = v instanceof Color c ? Settings.hex(c) : v instanceof Enum<?> en ? en.name() : String.valueOf(v);
            b.append(hk).append('\t').append(type).append('\t').append(sv).append('\t').append(desc).append('\n');
        }
        b.append("\ntreeX stands for treeA to treeF (or A. to F.), e.g. --set treeB.phylogram=true or --set B.phylogram=true.\n");
        return b.toString();
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++)
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
