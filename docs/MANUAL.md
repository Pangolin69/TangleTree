# TangleTree manual

This guide walks through a typical figure, a nuclear species tree against a plastid tree, and then covers the remaining features. It describes version 1.0.0. Help › Load demo opens the data used in the screenshots, so every step can be tried without your own trees.

## 1. Start a figure

Start TangleTree with `java -jar TangleTree.jar` (or from the installed shortcut). The window has three parts. The settings tabs are on the left, the figure is in the middle, and the Format panel is on the right.

![The main window with the two-way demonstration](images/01_main.png)

In the Trees tab, choose tree A with the tree selector and press the "..." button beside Tree file to open a Newick or NEXUS file. Do the same for tree B. A file with several trees (a set of gene trees, or a BEAST sample) has a Tree number in file field. Set the title, then the support settings. Support name is the word used in the legend and the methods text (PP, UFBoot, BS). For IQ-TREE labels such as `95.2/100`, Value in node labels chooses the part to use. Weak and Strong thresholds set the open and filled dots, and the Collapse box collapses branches below the weak threshold.

Leave Support name blank and TangleTree names the support from the data: UFBoot or SH-aLRT for IQ-TREE labels, LPP for ASTRAL, PP for posterior probabilities and BS for values up to 100. With Support from comment key blank, it reads numbers in the node labels, or else ASTRAL, BEAST and MrBayes annotations. The thresholds are applied on the scale of the values, so 0.70 works for bootstrap percentages too. The status bar says where the support came from.

Name the outgroup under Rooting and pruning. Prune taxa removes tips by name. The Use FigTree colours box draws colours that FigTree saved in the file. Tips deleted by clicking in the figure are added to Prune taxa, so removing a name there brings the tip back, and Restore deleted nodes brings back internal nodes deleted by clicking (section 3).

Up to six trees can be loaded (A to F). Tree A always faces right and the last tree faces left. Every tree in between gets dotted leaders that run through it to the next tree. Move this tree left and Move this tree right swap the tree of the open tab with its neighbour, together with its settings and formatting, and Remove tree empties the slot. A tree file that cannot be read is named in a message, with the reason.

## 2. Names, groups and untangling

The Taxa tab takes a mapping table (tab, comma or semicolon separated) with the columns `label`, `display`, `group`, `highlight` and `match`, described in the README. Without a table, a regular expression on the raw labels can extract display names and groups. The Groups tab sets the colour of each group, which colours connectors, tip dots and the shaded bands behind each group.

The Untangle tab chooses the goal (fewest crossings or least taxon displacement) and which trees may be reordered. Press Untangle on the toolbar (or Edit › Untangle now) after changing trees. The status bar shows the crossings between each pair of neighbouring trees. For two trees, untangling with one tree fixed is exact, and with both trees free it alternates exact steps from several starting orders and keeps the best one.

## 3. Click to format

Every element of the figure can be clicked: tip names, branches, nodes, support dots, connectors, clade and branch labels, titles, subtitles, legend entries and the free text and arrows described in section 4. The element under the mouse is outlined and named in a tooltip. Clicking selects it, and Shift-click adds more elements to the selection.

![A connector selected, with the Format panel on the right](images/03_format_panel.png)

The Format panel then shows the selection's settings. Apply to decides how far a change reaches.

* This element changes only what was clicked.
* This taxon or clade in every tree applies the change in each tree where that taxon or clade occurs, for example the same accession's name in all three trees.
* Every one of its kind in this tree applies it to, say, every tip name of tree A.
* The last choice applies it to every tip name of every tree.

The panel sets the text, font, size, bold, italic, colour (from the palette or any colour), line width, dashes and hiding. For a branch, Whole clade below colours the clade it leads to. Group colour opens the colour of the clicked taxon's group, so all its connectors and dots change together. Reset formatting returns the selection to the settings in the tabs, and Hide (or Delete for tips, clades and nodes) removes it.

Right-click gives the same choices as a menu, together with the tree edits: rotate, flip, ladderise, reroot here, collapse this branch, highlight, add a clade label, shade the clade and enter an ILS result for a branch. The toolbar above the figure and the Tree and Format menus carry the same edits, each with a single-key shortcut (listed at the end of this manual). Shade clade (S, or the Shade clade button in the Format panel) draws a coloured band behind the selected clade, as in the three-way demonstration, with an optional legend entry and its own opacity. The section Shading opacity and colour at the bottom of the Format panel folds out with one click (or from Format › Shading opacity and the right-click menu) and rolls back with another. Its sliders set the opacity of the selected shaded clade, of every shaded clade and of the group bands, its boxes turn the fade toward the connectors and the group bands on or off, and its palette recolours the selected shaded clade. The figure follows the sliders as they move.

![Right-click on a tip name](images/02_rightclick.png)

Double-click edits text in place: tip display names, titles, subtitles, clade labels, legend entries and text boxes. Delete removes a tip (it is pruned), a branch (its clade is pruned), or a node (it is collapsed), and hides other kinds of element. Every change can be undone with Ctrl+Z and is saved in the project file. Deleted tips are listed under Prune taxa in the Trees tab, and Restore deleted nodes there brings back deleted internal nodes.

## 4. Moving things and adding labels

Titles, subtitles, the legend, clade and branch labels, text boxes and arrows can be dragged to any position. A tip name or branch dragged up or down moves its clade among its sister clades, which is a quick way to fine-tune the order after untangling. A faint outline shows where the element will land.

Right-click an empty part of the figure (or use the Edit menu) to add a text box, an arrow or a panel letter. Panel letters are bold 12 pt letters placed at the top left of the figure, and Ctrl+L adds the next one (a, then b). Double-click a letter to change it, for example to a capital. The ends of an arrow can be dragged separately.

## 5. Comparing trees

The Compare tab turns on conflict mapping. Branches missing from the compared tree are coloured by kind: conflict supported in both trees, weak conflict, or a branch not resolved in the other tree. File › Tree distances and conflicts (Ctrl+D) lists Robinson-Foulds (raw and normalised), information theoretic Robinson-Foulds, clustering information distance and quartet distance for each pair of trees, and a table of the conflicting clades with their support in both trees.

An ILS test table (for example TreesPy Table S5) loaded in the Trees tab marks tested branches as rare under ILS or compatible with ILS, with the frequency printed as ≤0.13% or ≥8.8%.

## 6. Cophylogeny tests

File › Cophylogeny tests (Ctrl+K) runs ParaFit, PACo and an event-based reconciliation for each pair of neighbouring trees. The Compare tab sets which tree of the first pair is the host tree, the number of permutations, the correction for negative eigenvalues, the PACo null model and the reconciliation costs.

![The cophylogeny report for the two-way demonstration](images/05_cophylogeny.png)

Connectors can be coloured by PACo residual or ParaFit link significance (Connectors tab, Colour), and the events of one optimal reconciliation can be drawn on the parasite tree. Above about 500 links, choose the Lingoes or square-root correction instead of Cailliez, which becomes slow. The PACo jackknife is skipped above 300 links (adjustable).

## 7. Preparing the figure for a journal

The Legend & export tab has a Journal size menu with column widths and minimum sizes for Nature, Elsevier, Cell Press and BMC journals, or Custom for your own limits. Choosing a preset sets the figure width and the smallest text and thinnest line to check for.

File › Check the figure before export (also the button in the Legend & export tab) then reports problems before export: a figure wider or narrower than the column, text smaller than the minimum after scaling to the printed width, lines thinner than the minimum, and pairs of colours that readers with protanopia or deuteranopia may not tell apart.

![The figure check on the demonstration](images/04_figure_check.png)

In the demonstration, the check points out that the S. commersonii and S. malmeanum group colours differ strongly in normal vision (ΔE 93) but hardly at all with deuteranopia (ΔE 5). The Use colour-blind-safe colours button in the check gives every group an Okabe-Ito colour, leaving out those close to colours that already mean something else (the ILS or conflict colours), and the check runs again. Ctrl+Z undoes it.

When a journal size is chosen, exports come out at exactly the column width. If the figure does not fit at the current text size, connectors and trees are narrowed first and the rest is scaled down, and the check says how much and what the text size becomes in print.

## 8. Export

Export figure on the toolbar writes PDF (fonts embedded, text editable), SVG (with named layers for Inkscape and Illustrator), PNG or TIFF at any dpi. File › Methods and caption text (Ctrl+M) writes a methods paragraph and figure caption from the current settings, including the cophylogeny results if they were computed. File › Export trees with colours for FigTree writes a NEXUS file in which branch and tip colours are kept as FigTree `!color` comments.

## 9. Batch mode

File › Batch export of many trees draws one fixed tree against each tree in a list of files, for example the nuclear tree against every gene tree or every bootstrap replicate. Choose which slot the files replace (normally B), pick the files, and TangleTree writes a multi-page PDF with one page per tree, each untangled, plus a summary table (`_summary.tsv`) with the shared taxa, Robinson-Foulds distances, clustering information distance, quartet distance and crossings for every page. The same run from the command line is

```
java -jar TangleTree.jar --batch project.tangle B pages.pdf genetrees/*.tre
```

## 10. iTOL annotation files

File › Import iTOL annotation file reads `LABELS` and `TREE_COLORS` files into the chosen tree. Labels become display names. In `TREE_COLORS`, `clade` and `branch` lines colour branches (with the width factor and dashes), `label` lines colour tip names (with bold and italic), and `range` lines become clade labels. An id written as `tipA|tipB` means the smallest clade holding both tips, as in iTOL. The message after import says how many lines were used and which ids were not found.

## 11. Projects, autosave and recovery

File › Save project writes a `.tangle` project, a plain text file that keeps every setting, formatting change, added label and the current tip order, with tree paths relative to the project. While TangleTree is open, it saves the current state every minute to the `.tangletree` folder in your home folder. If TangleTree or the computer crashes, the next start offers to restore that state, to discard it, or to ask again later. After a normal exit the autosaved copy is removed.

## 12. Trees with different numbers of taxa

Untick Keep only taxa present in every tree in the Taxa tab to draw every tip of every tree, for example 30 nuclear species against 54 plastome accessions and 44 mitochondrial species. Tips without a partner in the neighbouring tree have no connector and are shown in grey (the colour is set in the Taxa tab). To connect several accessions to one species, give them the same `match` key in the mapping table. Layout › Trees with fewer taxa places a shorter tree at the top, in the middle or stretched to the height of the tallest tree.

## 13. Command line

Every command runs without opening a window. `java -jar TangleTree.jar --help` lists the commands and options, and `java -jar TangleTree.jar render --help` (or any other command) shows that command's use. A figure can come from a project, from tree files given with `-t`, or from a project whose trees are replaced with `-t`.

```
java -jar TangleTree.jar render -t nuclear.tre -t plastome.tre -t mito.tre -m taxa.tsv \
     --outgroup A=Waterfall_13489 --outgroup B=Waterfall_13489 --outgroup C=Waterfall_13489 \
     --set keepSharedOnly=false --preset nature2 --save-project figure.tangle figure.pdf
java -jar TangleTree.jar check figure.tangle
java -jar TangleTree.jar methods figure.tangle methods.txt
java -jar TangleTree.jar compare figure.tangle distances.tsv
java -jar TangleTree.jar cophylo figure.tangle cophylo_results
java -jar TangleTree.jar figtree figure.tangle coloured.nex
java -jar TangleTree.jar export-trees figure.tangle processed_trees
java -jar TangleTree.jar batch figure.tangle B pages.pdf genetrees/*.tre
java -jar TangleTree.jar settings colour
```

What is done by clicking in the GUI has an option here.

| in the GUI | on the command line |
|---|---|
| any setting in the tabs | `--set KEY=VALUE` (list with `settings`) |
| Format panel on a clicked element | `--style "tip:A:Okada 7303" "colour=#D55E00;bold=true"` |
| colour or format a clade | `--style "branch:B:taxon1;taxon2" "colour=#0072B2;clade=true"` |
| hide an element | `--style "legend:*:*" "hidden=true"` |
| drag an element | `--style title:A "dx=5;dy=-2"` (mm) |
| rename a tip, move it to a group | `--rename LABEL=NAME`, `--regroup LABEL=GROUP` |
| group colour | `--group-colour "S. commersonii=#009E73"` |
| clade label, branch highlight, clade colour | `--annotate B:clade-label "taxon1;taxon2" "lineage I"` |
| text box, arrow, panel letter | `--text 60,5 "note"`, `--arrow 60,8,80,20`, `--panel-letter a` |
| prune tips, set the outgroup | `--prune A="t1;t2"`, `--outgroup A=taxon` |
| journal preset | `--preset nature2` (also nature1, nature1.5, elsevier1, elsevier2, cell1, cell1.5, cell2, bmc1, bmc2) |
| import iTOL annotations | `--itol B=colours.txt` |
| Untangle button | `--untangle` |
| Save project | `--save-project FILE` or the `save` command |

A mistyped option, setting, value, taxon or file stops the run with a message (exit status 2), so a script never draws a figure that silently ignored an option. `check` exits with status 3 when it finds a problem.

## Keyboard shortcuts

Single keys act on the selected branch, node or tip, and are ignored while typing in a field. On macOS, Ctrl is the Command key and Alt the Option key.

| keys | action |
|---|---|
| Ctrl+Z, Ctrl+Shift+Z | undo, redo |
| Ctrl+U | untangle |
| Ctrl+E | export the figure |
| Ctrl+M | methods and caption text |
| Ctrl+D | tree distances |
| Ctrl+K | cophylogeny tests |
| Ctrl+L | add the next panel letter |
| Ctrl+F | find a taxon |
| Ctrl+=, Ctrl+−, Ctrl+0 | zoom in, zoom out, fit |
| R | rotate the selected clade |
| L | ladderise the selected clade |
| F | flip the selected tree (or every tree) upside down |
| O | root on the selection |
| C | collapse the selected branch |
| S | shade the selected clade |
| P | phylogram or cladogram |
| Alt+→, Alt+← | wider or narrower trees |
| Alt+↑, Alt+↓ | taller or shorter rows |
| Delete | delete or hide the selection |
| Escape | clear the selection |
| Ctrl+wheel | zoom |
