<p align="center">
  <img src="docs/images/logo.png" alt="TangleTree logo" width="128">
</p>

<h1 align="center">TangleTree</h1>

<p align="center">A desktop and command-line application for tanglegrams of phylogenetic trees</p>

Phylogenies inferred from the nuclear, plastid and mitochondrial genomes of the same plants often disagree, and showing where and how they disagree is frequently a central result of a phylogenomic study. To make such comparisons easier to draw, test and report, I developed TangleTree, a desktop and command line application for tanglegrams of two to six phylogenetic trees. Although it was designed with cytonuclear discordance in mind, TangleTree can be used with any set of trees that share at least some tips.

Peter Poczai, Museomics Research Group, Finnish Museum of Natural History & Department of Organismal and Evolutionary Biology, Faculty of Biological and Environmental Sciences, University of Helsinki

TangleTree is released under the MIT License (see `LICENSE`). If you use it in published work, please cite it as given in `CITATION.cff`. A guide with screenshots is available in [docs/MANUAL.md](docs/MANUAL.md).

![TangleTree with the Format panel open](docs/images/03_format_panel.png)

## Running

TangleTree requires Java 17 or newer and has no other dependencies.

```
java -jar TangleTree.jar                      # desktop application
java -jar TangleTree.jar project.tangle       # open a project
```

The Help menu contains demonstrations with two and three trees (Help › Load demo) and three synthetic examples. These comprise a dated species tree drawn against accessions, with links from many tips to many tips, data columns and a time axis, a set of parasites and hosts linked through an association table, and a pair of large trees drawn with triangles and conflict mapping. These demonstration data are simulated. Three examples built from published trees are described under Examples with published data.

## Installing, and the security warning on first start

Each release on GitHub offers an installer for Windows (`.msi`), macOS (`.dmg`) and Debian or Ubuntu Linux (`.deb`), each with its own Java runtime, and `TangleTree.jar` for any computer with Java 17 or newer. The installers are not yet signed with an Apple or Microsoft developer certificate, so the first time TangleTree is opened, Windows and macOS warn that they cannot check who made it and may call it unsafe. The warning means only that the publisher is unknown to the operating system, not that harmful code was found. TangleTree is open source, and the installers are built from this repository by the release workflow in `.github/workflows`.

Please download TangleTree only from the Releases page of this repository, and, if in doubt, compare the file with `SHA256SUMS.txt` on the same page. The command below prints a checksum that must equal the one listed for that file. Use the Terminal on macOS, PowerShell on Windows, or a terminal on Linux.

```
shasum -a 256 TangleTree-1.0.0.dmg          # macOS
Get-FileHash TangleTree-1.0.0.msi           # Windows (PowerShell)
sha256sum tangletree_1.0.0_amd64.deb        # Linux
```

Running `java -jar TangleTree.jar` avoids the warning altogether, because the operating system then starts Java, which is already trusted, rather than a new application.

### macOS

On macOS 15 (Sequoia) and later, the first double-click shows a message that Apple could not verify TangleTree. Click Done, not Move to Trash. Then open System Settings › Privacy & Security, scroll down to Security, and click Open Anyway beside the line about TangleTree. Confirm with Open and your login password. The Open Anyway button appears only for about an hour after the blocked attempt, so double-click TangleTree again if it is missing. macOS remembers the choice, and later starts need no confirmation.

On macOS 14 (Sonoma) and earlier, Control-click (or right-click) TangleTree in the Applications folder, choose Open, and click Open again in the message.

If macOS reports instead that TangleTree is damaged and cannot be opened, the download still carries the quarantine flag that browsers add to downloaded files. For a copy downloaded from the Releases page, the flag can be removed in the Terminal, after which TangleTree starts normally.

```
xattr -dr com.apple.quarantine /Applications/TangleTree.app
```

### Windows

The browser may first warn that the installer is not commonly downloaded. In Edge, open the menu of the download (the three dots) and choose Keep, then Show more and Keep anyway. In Chrome, choose Keep. When the installer is opened, Microsoft Defender SmartScreen shows a blue window titled Windows protected your PC. Click More info, check that the app is TangleTree, and click Run anyway. The publisher is shown as unknown until the installer is signed.

On computers managed by a university or company, the Run anyway button may be hidden by policy. In that case, ask your IT support to install the `.msi`, or run `TangleTree.jar` with Java instead. If Windows blocks the file without offering Run anyway, right-click the `.msi`, choose Properties, tick Unblock at the bottom of the General tab, and click OK.

### Linux

The `.deb` package opens without a warning. Install it with `sudo apt install ./tangletree_1.0.0_amd64.deb`, after which TangleTree appears among the applications.

## What it does

### Reading and preparing trees

TangleTree reads Newick and NEXUS files, including NEXUS translate tables, and keeps underscores in tip labels. Files can be encoded in UTF-8, UTF-16 or Windows Latin 1, with or without a byte order mark. Files that cannot be read, such as an alignment, an empty file or a malformed tree, are reported by name rather than skipped.

To avoid choosing support values by hand, TangleTree identifies them from the data. Numbers in node labels are used first, and for IQ-TREE labels in the form `SH-aLRT/UFBoot` the user chooses which value to show. Otherwise, support is read from ASTRAL annotations (`pp1`, shown as LPP), BEAST `posterior` and MrBayes `prob` values, or other `[&key=value]` comments. When values run from 0 to 100, thresholds are applied on the same scale, so that 0.70 becomes 70. If no name is given, the name follows the source (UFBoot, SH-aLRT, LPP, PP or BS). Subtitles, legends and the methods text mention support only for trees that contain it.

Each tree can be rooted on an outgroup. Because support is stored on the split it describes rather than on a node, rerooting never moves a value to the wrong branch. Named taxa can be pruned, as can every taxon without a partner in the other trees, and branches below a support threshold can be collapsed.

### Matching tips across trees

Tips are matched one to one by tip label or display name. Alternatively, they can be matched many to many through a `match` column in the mapping table, with several keys separated by `|`, or through an association table in which each row names the tips to connect. This covers several accessions per species, hosts and parasites, and gene copies or homeologs. In these cases connectors fan out, and their width increases with the number of taxa they carry.

### Untangling

To minimize crossings, each tree is reordered exactly while its neighbors are held fixed. This holds for every binary node and for polytomies of up to seven children, for which every order is tried (Fernau et al. 2010). When all trees may be reordered, TangleTree alternates exact steps between trees, starting from a ladderized layout and from seeded random restarts, and keeps the best layout. The goal can be either the fewest crossings or the least taxon displacement. Additionally, tips can follow a reference tree or a file of tip orders.

### Comparing trees

For each pair of trees, TangleTree computes the Robinson-Foulds distance (raw and normalized), the information theoretic Robinson-Foulds distance, the clustering information distance (Smith 2020) and the quartet distance, each before and after collapsing weakly supported branches. All distances are calculated on the taxa that the two trees share one to one. I checked these values against TreeDist 2.15.0 in R, and the unit tests cover them.

Conflict mapping colors every branch that is missing from the compared tree as a conflict supported in both trees, a weakly supported conflict, or a branch not resolved in the other tree. A table lists every conflicting clade together with its support in both trees. Taxa whose smallest clade differs between trees can also be highlighted by connector color.

Results of coalescent simulation tests for incomplete lineage sorting (ILS) can be added to each tree as a table with one row per branch, such as Table S5 from TreesPy. The table has a taxa column, one or more frequency columns in percent, and optional Status and Flag columns. Tested branches are drawn either as rare under ILS, labeled with their largest frequency (e.g., ≤0.13%), or as compatible with ILS, labeled with their smallest frequency (e.g., ≥8.8%). Branches are classified by the Flag column or by a threshold (1% by default), and values for a single branch can also be entered by right-clicking it.

### Cophylogeny tests

TangleTree tests for cophylogeny between each pair of neighboring trees (File › Cophylogeny tests, or the `cophylo` command), treating one tree as the host (or species) tree and the other as the parasite (or gene) tree. The tests use patristic distances among linked tips, or branch counts where branch lengths are missing, and allow links from many tips to many tips. ParaFit (Legendre et al. 2002) is computed as in `ape::parafit`, with the global test and the ParaFitLink1 and ParaFitLink2 link tests. PACo (Balbuena et al. 2013) is computed as in the `paco` package (Hutchinson et al. 2017), with the m² statistic, an r0 or c0 null model, asymmetric or symmetric Procrustes fitting, and jackknifed link residuals. Principal coordinates are computed as in `ape::pcoa`, with the Lingoes, Cailliez (1983) or square root correction for negative eigenvalues.

In addition, an event based reconciliation finds the most parsimonious scenario of cospeciations, duplications, host switches and losses under the undated DTL model (Bansal et al. 2012), which is also the model used by eMPRess (Santichaivekin et al. 2021). The report gives the minimum cost and the number of optimal reconciliations. Because a single optimal reconciliation can be misleading, TangleTree also samples up to 1,000 optimal reconciliations at random and reports the range of each event count among them, together with how many can be ordered in time on the host tree (Tofigh et al. 2011). It then shows a reconciliation that is consistent in time when the sample contains one, and gives a P value from random tip mappings. When ParaFit and PACo disagree, the report explains how the two tests differ. Connectors can be colored by PACo residual or by ParaFit link significance, the inferred events are marked on the parasite tree, and the methods and caption text describe the tests and their results.

### Drawing

Trees are drawn side by side, with tree A on the left and tree B on the right. With three trees, B sits in the middle and dotted leaders run through it to tree C. Chains of up to six trees (A to F) are drawn in the same way, with every middle tree carrying leaders through to the next. Neighboring trees can be swapped in the Trees tab or the Edit menu, and untangling, crossing counts, distances and cophylogeny tests are computed for every neighboring pair.

Trees can be drawn as cladograms, as phylograms with a scale bar, or as dated trees on a time axis with 95% HPD bars from TreeAnnotator annotations. For large trees, clades whose tips all belong to one group can be drawn as triangles with bundled connectors. Further options include group colors, shaded bands behind groups or behind any clade, highlighted taxa, highlighted branches with legend entries, clade labels and clade colors. Names can carry *italic* and **bold** markup (`*S. chacoense* Hawkes 3196`). Without markup, a genus and species at the start of a tip name, including subsp., var. or f. epithets, are set in italics (e.g., *Solanum commersonii* PI243503), unless a mapping table gives the display name. Extra columns of the mapping table can be shown as data columns beside the labels, either as text or as a color scale (e.g., `year:heat; country`). Last, a Find box and hover tracing highlight a taxon in every tree.

### Editing, export and projects

Every part of the figure can be clicked and formatted, including tip names, branches, nodes, support dots and values, connectors, clade and branch labels, titles, subtitles, legend entries, tip dots and reconciliation events. The Format panel sets color (with a palette of 16 colors), font, size, bold, italic, line width, dashes, visibility and replacement text. Changes can be applied to the clicked element, to the same taxon or clade in every tree, or to every element of that kind. Shift-click selects several elements, double-click edits text such as display names, labels, titles and legend entries, and right-click opens quick colors together with the tree edits (rotate, ladderize, flip, reroot, collapse, highlight, shade, rename, regroup, prune and annotate). The same edits sit on the toolbar and in the Tree and Format menus, each with a single-key shortcut, as listed under Menus, toolbar and shortcuts. The Delete key removes tips, clades or nodes and hides other elements. All changes are saved in the project, can be undone and redone (Ctrl+Z, Ctrl+Shift+Z), and appear in exported files.

Titles, subtitles, the legend, clade and branch labels, text boxes and arrows can be dragged anywhere, and dragging a tip or branch up or down moves its clade among its sister clades. Text boxes, arrows and panel letters (a, b, c, Ctrl+L) can be added by right-clicking an empty part of the figure or from the Edit menu, and their positions are saved in the project.

To prepare figures for submission, the Legend & export tab sets the figure to the column widths and minimum sizes of Nature, Elsevier, Cell Press or BMC journals. Exports then match that width exactly, with connectors and trees narrowed first and the remainder scaled. The figure check (File › Check the figure before export, or the `check` command) reports the printed size, the smallest text and thinnest line as printed, the font and its embedding, and pairs of colors that readers with protanopia or deuteranopia may not tell apart (simulated after Viénot et al. 1999). A single click, or `--palette okabe-ito`, then gives every group an Okabe-Ito color that differs from the colors of the other marks in the figure.

TangleTree also exchanges colors with other tree viewers. Branch and tip colors saved by FigTree (`!color`) are drawn, and File › Export trees with colours for FigTree writes them back. iTOL `LABELS` and `TREE_COLORS` annotation files, including clade, branch, label and range entries, can be imported for each tree. SVG exports group the figure into named layers (trees, connectors, labels, legend and annotations), which Inkscape and Illustrator show as separate layers.

For larger analyses, batch export (File › Batch export of many trees, or the `batch` command) draws one fixed tree against each tree in a list of files, such as gene trees, bootstrap replicates or alternative analyses. The result is a PDF with one page per tree and a summary table of distances and crossings for every page. Methods and caption text can be written from the current settings in US English without colons or dashes, and are copied into Word with their italics.

Figures can be exported as PDF with embedded TrueType fonts, so that text stays editable (with outlines as a fallback), or as SVG, PNG and TIFF at any resolution, cropped tightly. Projects (`.tangle`, plain text) store every option, annotation and the current tip order, with paths relative to the project file. Processed trees (rooted, pruned and collapsed, with comments), rooted uncollapsed trees, tip orders and the methods text can be exported as well. Together with these files, open work is saved every minute to `~/.tangletree`, and after a crash TangleTree offers to restore the unsaved state at the next start.

## Menus, toolbar and shortcuts

Most of TangleTree works by selecting part of the figure and then choosing what to do with it, either from the toolbar, from a menu or by right-clicking. On macOS, Ctrl in the shortcuts below is the Command key and Alt is the Option key. Shortcuts made of a single key act on the figure and are ignored while you type in a text field or table.

### Toolbar

The toolbar above the figure holds the actions used most often. Actions on a clade use the selected branch, node or tip. The flip, width and phylogram buttons act on the tree of the selection, or on every tree when nothing is selected.

| Button | What it does | Key |
|---|---|---|
| Undo, redo | Steps back or forward through every change | Ctrl+Z, Ctrl+Shift+Z |
| Untangle | Reorders tips to reduce crossings, using the method chosen in the Untangle tab | Ctrl+U |
| Zoom out, zoom in | Changes the magnification of the figure on screen (the export is not affected) | Ctrl+−, Ctrl+= |
| Fit | Fits the whole figure to the window | Ctrl+0 |
| Rotate | Swaps the two sides of the selected clade (for a tip, its parent clade) | R |
| Ladderize | Orders the selected clade so that larger subclades come first | L |
| Flip | Turns the selected tree, or every tree, upside down | F |
| Root | Roots the tree on the selected branch or tip, which becomes the outgroup | O |
| Collapse | Removes the selected internal branch, so that its children join the node above it | C |
| Delete | Prunes a selected tip or clade, collapses a selected node and hides any other element | Delete |
| Shade clade | Draws a colored band behind the selected clade (select a branch or node) or a single taxon (select its tip), replacing its group band, with an optional legend entry | S |
| Phylogram or cladogram | Switches between branch lengths and aligned tips | P |
| Narrower, wider | Changes the width of the selected tree, or of every tree, by 15% | Alt+←, Alt+→ |
| Shorter, taller | Changes the height of every row, and so of the whole figure, by 10% | Alt+↓, Alt+↑ |
| Export | Saves the figure as PDF, SVG, PNG or TIFF | Ctrl+E |
| Find | Highlights every taxon whose name contains the text, in every tree | Ctrl+F |

### File menu

| Item | What it does | Key |
|---|---|---|
| Open tree A to F | Loads a Newick or NEXUS file into that slot | Ctrl+1 to Ctrl+6 |
| New project | Clears all trees and settings | |
| Open project, Save project, Save project as | Reads or writes a `.tangle` file with every setting, annotation and the tip order | Ctrl+O, Ctrl+S, Ctrl+Shift+S |
| Export figure | Saves the figure as PDF, SVG, PNG or TIFF | Ctrl+E |
| Export processed trees | Saves the trees as drawn (rooted, pruned and collapsed), the tip orders and the methods text | |
| Methods and caption text | Writes a methods paragraph and a figure caption from the current settings | Ctrl+M |
| Tree distances and conflicts | Lists Robinson-Foulds, information theoretic, clustering information and quartet distances, and the conflicting clades | Ctrl+D |
| Cophylogeny tests | Runs ParaFit, PACo and the event based reconciliation for each pair of neighboring trees | Ctrl+K |
| Batch export of many trees | Draws one fixed tree against each tree in a list of files, as one PDF with a summary table | |
| Check the figure before export | Reports the printed size, smallest text, thinnest line, fonts and colors that readers with color vision deficiency may confuse | |
| Import iTOL annotation file | Reads iTOL `LABELS` and `TREE_COLORS` files for one tree | |
| Export trees with colours for FigTree | Writes the trees with their branch and tip colors as FigTree comments | |
| Quit | Closes TangleTree (open work is autosaved) | Ctrl+Q |

### Edit menu

| Item | What it does | Key |
|---|---|---|
| Undo, Redo | Steps back or forward through every change | Ctrl+Z, Ctrl+Shift+Z (or Ctrl+Y) |
| Find taxon | Moves the cursor to the Find box | Ctrl+F |
| Untangle now | Reorders tips to reduce crossings | Ctrl+U |
| Swap neighbouring trees | Exchanges two neighboring trees together with their settings | |
| Clear selection | Deselects everything | Escape |
| Add text box, Add arrow | Places a text box or an arrow at the top left of the figure, to be dragged into place | |
| Add panel letter | Adds the next bold panel letter (a, b, c) | Ctrl+L |

### Tree menu

| Item | What it does | Key |
|---|---|---|
| Rotate clade | Swaps the two sides of the selected clade | R |
| Ladderize clade | Orders the selected clade by subclade size | L |
| Flip tree upside down | Reverses the tip order of the selected tree, or of every tree | F |
| Root here | Roots the tree on the selected branch or tip | O |
| Collapse branch | Removes the selected internal branch | C |
| Delete selection | Prunes tips and clades, collapses nodes and hides other elements | Delete |
| Order other trees to match this one | Makes the tree of the selection the reference and rotates the others to follow it | |
| Untangle now | Reorders tips to reduce crossings | |
| Restore collapsed and deleted nodes | Brings back internal nodes removed by Collapse or Delete in the selected tree, or in every tree | |

### Format menu

| Item | What it does | Key |
|---|---|---|
| Shade clade | Draws a colored background band behind the selected clade, fading toward the connectors like the group bands | S |
| Colour clade | Colors every branch of the selected clade | |
| Label clade | Adds a bracket and a label beside the selected clade | |
| Highlight branch | Draws the selected branch thick and colored, with an optional label and legend entry | |
| Shading opacity | Unfolds the shading section of the Format panel (see below) | |
| Group colours and shading | Opens the Groups tab, where each group gets its connector color and its shade | |
| Phylogram or cladogram | Switches between branch lengths and aligned tips | P |
| Wider trees, Narrower trees | Changes tree width by 15% | Alt+→, Alt+← |
| Taller rows, Shorter rows | Changes row height by 10% | Alt+↑, Alt+↓ |
| Reset formatting of the selection | Returns the selected elements to the settings in the tabs | |
| Show hidden elements again | Shows every element hidden with Delete or the Hidden box | |

### View and Help menus

| Item | What it does | Key |
|---|---|---|
| Zoom in, Zoom out, Fit to window | Changes the magnification on screen | Ctrl+=, Ctrl+−, Ctrl+0 |
| Load demo (two-way, three-way) | Opens the wild potato demonstration with two or three trees | |
| Example files | Open the synthetic dated tree, host and parasite, and large tree examples | |
| Quick guide | Shows a short guide to the main steps | F1 |
| About TangleTree | Shows the version, the title of the paper, the author and the license | |

### Right-click menus

Right-clicking an element selects it and opens a menu with the actions that suit it. For any element the menu offers a color, text size, bold and italic for text, line width and dashes for lines, the group color of a taxon, a link to the Format panel, Reset formatting, and Delete or Hide. On a branch, node or tip it adds the tree edits listed above (rotate, flip, ladderize, order other trees to match, root, collapse, highlight branch, label, colour and shade clade, shading opacity, and an ILS test result entered by hand), together with Remove annotations on this node and Copy taxon names. On a tip it also offers Highlight taxon, Edit display name, Set group and Prune this tip. Right-clicking an empty part of the figure adds a text box, an arrow or a panel letter at that spot.

### Format panel

The panel on the right of the figure formats whatever is selected. Apply to sets the reach of a change (this element, this taxon or clade in every tree, every element of the kind in this tree, or in every tree). Below it are the text, font, size, weight, slant, color (with a palette of 16 colors), line width, dashes, Whole clade below (for branches) and Hidden, and the buttons Group colour, Shade clade, Reset formatting and Delete. A size, width or font left at 0 or Default follows the settings tabs. At the bottom, a section titled Shading opacity and colour folds out or rolls back with one click. It holds sliders for the opacity of the selected shaded clade (click the clade or any of its tips), of every shaded clade and of the group bands at the tree and at the connectors, boxes for fading toward the connectors and for turning the group bands on or off, and a palette for the color of the selected shaded clade. The figure changes while a slider is dragged, so the shading can be judged on the tree itself, and each finished change is one undo step.

### Settings tabs

The tabs on the left hold the settings that apply to the whole figure. Trees loads each tree and sets its title, support, rooting, pruning, drawing and dating options. Taxa reads the mapping table, builds display names and groups, and chooses how tips are matched across trees. Groups sets the color, shade and legend order of each group. Layout sets the figure size, row height, fonts, branches and dots. Connectors sets the connector style, colors, leaders and group shading. Untangle chooses the method, the reference tree and the number of restarts. Annotations lists every branch highlight, clade label, clade color and clade shading as an editable table, including the opacity of each shading. Compare sets conflict mapping, ILS results and the cophylogeny tests. Legend & export sets titles, the legend, the journal size and the export options. Hovering over a setting shows a short explanation.

## Mapping table

The mapping table can be separated by tabs, commas or semicolons and must have a header row. Only the `label` column is required. The `match` column links tips across trees, with several keys separated by `|`, and every other column can be shown as a data column.

```
label	display	group	highlight	match	year
13_S_cmm_Costa_8_S113	CST s.n.	S. commersonii	1		1950
106_S_sto_Waterfall_Wallis_13489_S878	Waterfall & Wallis 13489	S. stoloniferum	0		1985
```


Without a table, display names and groups can be derived from the raw labels with a regular expression, for example `\d+_S_(\w{3})_(.+)_S\d+` with display `$2` and group `$1`, together with replacements such as `Brucher=Brücher`.

## Command line

Everything that the desktop application produces can also be produced from the command line, starting from a project file, from tree files or from both. `java -jar TangleTree.jar --help` lists the commands and options, and `java -jar TangleTree.jar COMMAND --help` explains a single command.

```
java -jar TangleTree.jar COMMAND [PROJECT.tangle] [-t TREE ...] [OPTIONS] [ARGUMENTS]

render        draw the figure as PDF, SVG, PNG or TIFF (chosen by the file ending)
check         check sizes and colours before export (exits with status 3 on problems)
methods       write the methods paragraph and figure caption
compare       tree distances and conflicting clades
cophylo       ParaFit, PACo and event-based reconciliation
figtree       write the drawn trees with their colours for FigTree
export-trees  write the processed trees, tip orders and methods text
batch         one page per tree file, plus a summary table
save          build a project from the options (open it later in the GUI)
info          trees, tip numbers, groups, crossings and messages
settings      every setting usable with --set, with its type and value
demo, icons, gui, version, help
```


Trees are given with `-t FILE`, which fills slots A, B, C and so on in order, or with `-t C=FILE` for a named slot, and the mapping table is given with `-m FILE`. Any option of the GUI can be changed with `--set KEY=VALUE`, and the `settings` command lists all of them. Any element can be formatted as it would be by clicking it, with `--style PART:SLOT:TARGET FORMAT`. The options `--annotate`, `--text`, `--arrow`, `--panel-letter`, `--rename`, `--regroup`, `--group-colour`, `--palette`, `--itol` and `--preset` cover the remaining edits of the GUI, and `--save-project` keeps the result as a project. `settings WORD` searches the settings by key, GUI label and description (for example, `settings axis`).

Warnings about the input, such as names in the association table that match no tip or repeated tip labels, are written to the error stream even with `--quiet`. The exit status tells a script what happened.

| status | meaning |
|---|---|
| 0 | done |
| 1 | an input could not be used, because a tree file could not be read or the trees share no taxa |
| 2 | the command contains a mistake, such as an unknown option, setting, value, taxon or file name |
| 3 | `check` found problems |
| 4 | `batch` skipped some files, which are listed on the error stream, and wrote the other pages |

```
java -jar TangleTree.jar render -t nuclear.tre -t plastome.tre -t mito.tre -m taxa.tsv \
     --title A="Nuclear (30 species)" --title B="Plastome (54 accessions)" --title C="Mitochondrion (44 species)" \
     --set keepSharedOnly=false --set shorterTrees=STRETCH --preset nature2 \
     --style "tip:B:Solanum_sp30_A" "bold=true;colour=#D55E00" --save-project uneven.tangle fig.pdf fig.png

java -jar TangleTree.jar check project.tangle --preset cell2 || exit 1
java -jar TangleTree.jar batch species.tangle B genetrees.pdf genes/*.treefile
```


The older form of the commands (for example, `--render project.tangle out.pdf`) still works.

## Trees with different taxa

Trees do not need to contain the same taxa. When Keep only taxa present in every tree is switched off (in the Taxa tab, or with `--set keepSharedOnly=false`), every tip is drawn. For example, a nuclear tree of 30 species can be drawn against a plastome tree of 54 accessions and a mitochondrial tree of 44 species. Tips without a partner in a neighboring tree have no connector and are drawn in gray (`greyUnmatched`, `unmatchedColour`), and several accessions of one species connect to the same tip when the mapping table gives them the same `match` key. A tree with fewer rows than the tallest tree can be aligned at the top, centered (the default) or stretched to the same height (Layout tab, Trees with fewer taxa, or `--set shorterTrees=TOP|CENTRE|STRETCH`). Because tree distances are computed on the taxa that each pair shares one to one, a species with two accessions in one tree is left out of that pair's distances. The files behind this example are in `examples/uneven`.

![Nuclear, plastome and mitochondrial trees with 30, 54 and 44 tips](examples/example_uneven.png)

## Examples with published data

To show how TangleTree handles published phylogenomic data, I redrew the cytonuclear comparisons of two studies whose trees are openly available on Dryad under CC0, and I tested cophylogeny between figs and their pollinating wasps. The trees, mapping and association tables, projects, figures, methods text and distance tables are in `examples/real`, and a `make_figures.sh` script in each folder redraws all of them from the saved projects. The same trees and projects also serve as regression tests (`RealDataTest`), so that every build must reproduce the crossings, distances and cophylogeny statistics reported below.

### Nuclear and plastome trees of *Solanum*

Gagnon et al. (2022) compared nuclear and plastome phylogenies of *Solanum* and found that the two genomes disagree mainly along the backbone of the genus, where very short internal branches suggest three polytomies at different depths. To see this conflict in a tanglegram, I drew their ASTRAL tree of Angiosperms353 loci (`tc_40min20_Astral`, 40 tips) against their maximum likelihood plastome tree (`pl_all_151_BestScheme`, 151 tips), both from Appendix S17 of the Dryad dataset (Gagnon et al. 2021). Both trees were rooted with *Jaltomata bicolor*, and branches with LPP below 0.70 or BS below 70 were collapsed. Connectors are colored by the major clades of *Solanum*.

I first kept only the species found in both trees (`examples/real/gagnon2022/gagnon_shared.tangle`). The two trees share 25 species. One of them is spelled *S. linnaeanum* in one tree and *S. linneanum* in the other, and the mapping table joins the two labels through a shared `match` key. The plastome tree contains two accessions of *S. etuberosum*, which both connect to the single nuclear tip. After untangling, 26 crossings remain, and on the 24 species shared one to one the normalized Robinson-Foulds distance is 0.429, the normalized clustering information distance 0.282 and the quartet distance 0.200.

![Nuclear ASTRAL tree and plastome tree of Solanum, 25 shared species](examples/real/gagnon2022/gagnon_shared.png)

I found that the crossings come from a small number of rearrangements, each strongly supported in both trees. In the nuclear tree, *S. dulcamara* and *S. americanum* (the Dulcamaroid and Morelloid clades) are sister to the Potato clade (*S. caripense*, tomato, *S. etuberosum* and the potatoes; LPP 1.00), whereas in the plastome tree they group with *S. valdiviense*, *S. laciniatum* and *S. trisectum* (BS 100). The deepest nodes also differ. The nuclear tree places *S. dimorphandrum* (Thelopodium) as sister to the rest of *Solanum*, although with weak support (LPP 0.79), whereas the plastome tree, rooted on the same outgroup, places the potatoes, tomato, *S. etuberosum* and *S. caripense* as successive sisters to the remaining species (BS 100), followed by *S. dimorphandrum*. Additionally, *S. pachyandrum* is sister to *S. clivorum* in the nuclear tree (LPP 0.99) but to Leptostemonum in the plastome tree (BS 99). In contrast, Leptostemonum is recovered in both trees, and its connectors run almost parallel. The few crossings within it come from rearrangements among closely related species. For example, *S. linnaeanum* is sister to *S. melongena* in the nuclear tree but to *S. campylacanthum* in the plastome tree. These conflicts lie almost entirely at deep nodes, consistent with the conclusion of Gagnon et al. (2022) that the discordance between the two genomes is concentrated along the backbone of the genus.

I then drew the same pair with every tip kept (`gagnon_alltips.tangle`), stretching the 40 tips of the nuclear tree to the height of the 151 tips of the plastome tree and drawing tips without a partner in gray. This view places the 25 shared species within the much denser plastome sampling, and the untangled layout has 25 crossings. It also brings two features of the data to light. First, TangleTree reports seven names that occur twice in the plastome tree (for example, *S. boliviense*, *S. candolleanum* and *S. nigrescens*). Second, the tip labeled `J._sinuosa_Jaltomata` falls inside Basarthrum in the plastome tree, next to *S. caripense* and *S. mariae*, rather than with the outgroup *J. bicolor*, which suggests a labeling or identification issue that is worth checking against the original data.

<img src="examples/real/gagnon2022/gagnon_alltips.png" width="520" alt="Nuclear ASTRAL tree (40 tips) and plastome tree (151 tips) of Solanum with every tip kept">

### Nuclear, plastid and mitochondrial trees of *Heuchera*

Folk et al. (2017) showed that nuclear loci recover *Heuchera* as a clade, whereas both organellar genomes recover it as grossly polyphyletic, and that coalescent simulations do not explain this discord by incomplete lineage sorting. They therefore attributed it to ancient hybridization and to the parallel capture of plastid and mitochondrial genomes. To test whether a three-way tanglegram shows this pattern directly, I drew their unpartitioned maximum likelihood trees of nuclear targeted loci (70 tips), of the plastid genome with one inverted repeat (71 tips) and of the mitochondrial genome (67 tips), with the plastid tree in the middle (Folk et al. 2016). The nuclear tree was rooted with H161, the organellar trees with *Saxifraga granulata*, and branches with BS below 70 were collapsed. Connectors are colored by six clades of the nuclear tree, 66 samples occur in all three trees, and tips without a partner are drawn in gray.

![Nuclear, plastid and mitochondrial trees of Heuchera and relatives](examples/real/folk2017/folk_threeway.png)

I found that the nuclear tree disagrees with both organellar trees to a similar degree. The nuclear and plastid trees are joined by 222 crossing connectors, with a normalized Robinson-Foulds distance of 0.866 and a quartet distance of 0.476, and the nuclear and mitochondrial trees differ by almost the same amounts (0.873 and 0.478 on 66 shared samples). In contrast, the plastid and mitochondrial trees are much closer to each other, with 75 crossings, a normalized Robinson-Foulds distance of 0.719 and a quartet distance of 0.275. The figure shows where these differences lie. The nuclear clades form solid blocks of color on the left, but in both organellar trees samples of nuclear clade 6 are interleaved among those of clade 4, samples of clades 2 and 5 are mixed, and clade 1 (H88, H128 and H148) is broken up. Because many of these placements recur in the plastid and the mitochondrial tree, the connectors between the two organellar trees run largely parallel where those leaving the nuclear tree cross. The figure and the distances reproduce the main result of Folk et al. (2017), in which the two organellar genomes share a history that differs from that of the nucleus.

### Figs and their pollinating wasps

Weiblen and Bush (2002) compared phylogenies of *Ficus* and its pollinating wasps of the genus *Ceratosolen* and concluded that the mutualists had cospeciated with their hosts more often than parasitic fig wasps had. To test this association in TangleTree, I used their trees of 16 fig species and 16 wasp species, linked one to one, as distributed with Jane (Conow et al. 2010). I converted the Jane file into two Newick trees and an association table with `tools/jane_to_newick.py`. Because the trees carry no branch lengths, I counted distances in branches.

![Figs and their pollinating wasps, connectors colored by PACo residual](examples/real/weiblen2002/ficus_ceratosolen.png)

After untangling, no connectors crossed, yet the two topologies were not identical. ParaFit and PACo both rejected random association (ParaFitGlobal = 32,585 and m² = 59.65, P ≤ 0.001 with 999 permutations). The reconciliation had a minimum cost of 18 in 14 optimal solutions, all of which could be ordered in time, and these solutions included 10 or 11 cospeciations and three to five host switches. Three links had the largest PACo residuals and were not significant in ParaFit, namely *F. variegata* with *C. appendiculatus*, *F. robusta* with *C. nexilis* and *F. nodosa* with *C. grandii*. Connectors colored by residual therefore show at once which associations depart from cospeciation, information that a tanglegram without crossings would otherwise hide.

To validate these tests on real data, I ran ape 5.8.1 and paco 0.5.0 in R on the same trees and on the pocket gopher and chewing louse trees of Hafner and Nadler (1988), which are in `examples/real/hafner1988`. In both datasets, ParaFitGlobal, the ParaFit link statistics, PACo m² and the PACo link residuals equaled the R values to the precision R reports (for gophers and lice, ParaFitGlobal = 6,959.2 and m² = 39.256). `examples/real/cophylo_check_in_R.R` repeats the R side of this comparison.

## Building and testing

```
./build.sh          # or build.bat on Windows; needs a JDK 17+, no other dependencies
mvn verify          # compiles, runs the unit tests, writes target/TangleTree.jar
./package.sh        # native installer with a bundled runtime via jpackage (run on each OS)
```


GitHub Actions (`.github/workflows`) run the tests on Windows, macOS and Linux for every push. Pushing a tag such as `v0.1.0` builds an `.msi`, a `.dmg` and a `.deb` with a bundled Java runtime and attaches them to a GitHub release. Code signing and Apple notarization run when the secrets listed at the top of `release.yml` are set. Icons for the installers are in `packaging/`, and `docs/RELEASING.md` gives the commands for the first push to GitHub and for tagging a release.

## Speed

To measure speed, I timed TangleTree on two cores of a cloud Linux machine (OpenJDK 21), using random tree pairs of equal size with every tip linked one to one.

| tips per tree | 500 | 1,000 | 2,000 |
|---|---|---|---|
| untangle (both trees free) | 0.5 s | 1.1 s | 2.2 s |
| draw the figure (first time, then on each change) | 0.12 s, 0.05 s | 0.20 s, 0.06 s | 0.34 s, 0.13 s |
| PDF export | 0.6 s | 0.7 s | 0.9 s |
| all tree distances (quartets sampled) | 0.5 s | 0.9 s | 5.3 s |

The cophylogeny tests scaled less favorably. With 500 links, ParaFit with 999 permutations took 2.1 s and the reconciliation with 999 random mappings took 10 s. With 1,000 links, these took 13 s and 49 s, and 19 PACo permutations took 42 s, suggesting that 999 PACo permutations at this size would need about half an hour. The Cailliez correction requires repeated eigendecompositions and took about 13 s with 500 links and 1 to 2 min with 1,000 links, compared with 0.7 s and 8.5 s for the Lingoes and square root corrections. Above 300 links, the jackknife of PACo link residuals is skipped (this limit can be changed in the Compare tab), and links are then colored by their plain residuals.

## Untangling compared with phytools

To evaluate how well TangleTree untangles trees, I compared it with `phytools::cophylo` (rotate = TRUE; Revell 2012), the most widely used untangling routine in R. The `benchmark` folder holds the full comparison so that it can be reproduced. `run_benchmark.R` simulates 15 random tree pairs at each of 20, 50, 100 and 200 tips, with each pair separated by a set number of random subtree prune and regraft moves, shuffles the input order, and scores both programs by crossings and by mean tip displacement. One pair could not be run by `cophylo` and was excluded, leaving 59 pairs.

| tips | crossings in the input | cophylo | TangleTree | seconds, cophylo | seconds, TangleTree |
|---|---|---|---|---|---|
| 20 | 112 | 9.0 | 3.7 | 0.075 | 0.011 |
| 50 | 628 | 86.4 | 53.8 | 0.35 | 0.024 |
| 100 | 2,679 | 522 | 307 | 1.17 | 0.040 |
| 200 | 9,812 | 2,375 | 2,138 | 4.28 | 0.081 |

I found that TangleTree drew fewer crossings than `cophylo` for 43 of the 59 pairs, the same number for 6 and more for 10. Mean tip displacement was lower for 41 pairs, equal for 7 and higher for 11. Both programs were allowed to reorder both trees. When tree A was held fixed in its random input order, TangleTree's crossings increased to 14, 151, 695 and 3,293. Dendroscope and DO-tanglegram could not be run on the benchmark machine and are therefore not included. The summary and raw scores are in `benchmark/untangling_benchmark_summary.csv` and `benchmark/untangling_benchmark_raw.csv`.

## Validation

Tree distances match those from TreeDist 2.15.0 in R. On the demonstration data (6 to 120 linked tips, with the Cailliez, Lingoes or no correction, and with asymmetric and symmetric PACo), ParaFitGlobal, ParaFitLink1, ParaFitLink2, PACo m² and the PACo link residuals agreed with ape 5.8.1 and paco 0.5.0 (vegan 2.7.5, R 4.5.3) to within a relative difference of 1e-5. Jackknifed link residuals agreed to within 1e-4, except for links with values close to zero in the Cailliez case with 120 links, which differed by up to 3e-3. In this case the jackknife multiplies rounding differences by the number of links. `CophyloTest` holds the R reference values. Permutation P values agreed within Monte Carlo error but not digit for digit, because the two programs use different random number generators. For the host and parasite example, ParaFit gave P = 0.016 in both programs (49,999 permutations), and PACo with the r0 null model gave P = 0.0082 in TangleTree and 0.0091 in paco. On the published fig and fig wasp and the gopher and louse trees, the same statistics equaled those from R to the precision R reports (see Figs and their pollinating wasps, and `RealDataTest`). Last, the optimal cost and the number of optimal reconciliations equaled those from exhaustive enumeration of every mapping on 60 random small tree pairs (`ReconcileTest`).

## References

Balbuena JA, Míguez-Lozano R, Blasco-Costa I (2013) PACo: a novel Procrustes application to cophylogenetic analysis. PLoS ONE 8(4):e61048. https://doi.org/10.1371/journal.pone.0061048

Bansal MS, Alm EJ, Kellis M (2012) Efficient algorithms for the reconciliation problem with gene duplication, horizontal transfer and loss. Bioinformatics 28(12):i283-i291. https://doi.org/10.1093/bioinformatics/bts225

Cailliez F (1983) The analytical solution of the additive constant problem. Psychometrika 48(2):305-308. https://doi.org/10.1007/BF02294026

Conow C, Fielder D, Ovadia Y, Libeskind-Hadas R (2010) Jane: a new tool for the cophylogeny reconstruction problem. Algorithms Mol Biol 5:16. https://doi.org/10.1186/1748-7188-5-16

Fernau H, Kaufmann M, Poths M (2010) Comparing trees via crossing minimization. J Comput Syst Sci 76(7):593-608. https://doi.org/10.1016/j.jcss.2009.10.014

Folk RA, Mandel JR, Freudenstein JV (2016) Data from: Ancestral gene flow and parallel organellar genome capture result in extreme phylogenomic discord in a lineage of angiosperms. Dryad. https://doi.org/10.5061/dryad.cd546

Folk RA, Mandel JR, Freudenstein JV (2017) Ancestral gene flow and parallel organellar genome capture result in extreme phylogenomic discord in a lineage of angiosperms. Syst Biol 66(3):320-337. https://doi.org/10.1093/sysbio/syw083

Gagnon E, Hilgenhof R, Orejuela A, et al. (2021) Data from: Phylogenomic discordance suggests polytomies along the backbone of the large genus Solanum. Dryad. https://doi.org/10.5061/dryad.2v6wwpzpt

Gagnon E, Hilgenhof R, Orejuela A, McDonnell A, Sablok G, Aubriot X, Giacomin L, Gouvêa Y, Bragionis T, Stehmann JR, Bohs L, Dodsworth S, Martine C, Poczai P, Knapp S, Särkinen T (2022) Phylogenomic discordance suggests polytomies along the backbone of the large genus Solanum. Am J Bot 109(4):580-601. https://doi.org/10.1002/ajb2.1827

Hafner MS, Nadler SA (1988) Phylogenetic trees support the coevolution of parasites and their hosts. Nature 332:258-259. https://doi.org/10.1038/332258a0

Hutchinson MC, Cagua EF, Balbuena JA, Stouffer DB, Poisot T (2017) paco: implementing Procrustean Approach to Cophylogeny in R. Methods Ecol Evol 8(8):932-940. https://doi.org/10.1111/2041-210X.12736

Legendre P, Desdevises Y, Bazin E (2002) A statistical test for host-parasite coevolution. Syst Biol 51(2):217-234. https://doi.org/10.1080/10635150252899734

Letunic I, Bork P (2024) Interactive Tree of Life (iTOL) v6: recent updates to the phylogenetic tree display and annotation tool. Nucleic Acids Res 52(W1):W78-W82. https://doi.org/10.1093/nar/gkae268

Okabe M, Ito K (2008) Color universal design (CUD): how to make figures and presentations that are friendly to colorblind people. https://jfly.uni-koeln.de/color/

Revell LJ (2012) phytools: an R package for phylogenetic comparative biology (and other things). Methods Ecol Evol 3(2):217-223. https://doi.org/10.1111/j.2041-210X.2011.00169.x

Santichaivekin S, Yang Q, Liu J, et al. (2021) eMPRess: a systematic cophylogeny reconciliation tool. Bioinformatics 37:2481-2482. https://doi.org/10.1093/bioinformatics/btaa978

Smith MR (2020) Information theoretic generalized Robinson-Foulds metrics for comparing phylogenetic trees. Bioinformatics 36(20):5007-5013. https://doi.org/10.1093/bioinformatics/btaa614

Tofigh A, Hallett M, Lagergren J (2011) Simultaneous identification of duplications and lateral gene transfers. IEEE/ACM Trans Comput Biol Bioinform 8(2):517-535. https://doi.org/10.1109/TCBB.2010.14

Viénot F, Brettel H, Mollon JD (1999) Digital video colourmaps for checking the legibility of displays by dichromats. Color Res Appl 24(4):243-252. https://doi.org/10.1002/(SICI)1520-6378(199908)24:4<243::AID-COL5>3.0.CO;2-3

Weiblen GD, Bush GL (2002) Speciation in fig pollinators and parasites. Mol Ecol 11(8):1573-1578. https://doi.org/10.1046/j.1365-294X.2002.01529.x
