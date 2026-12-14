# TangleTree 1.0.0

TangleTree is a desktop and command line application for tanglegrams of two to six phylogenetic trees. It reads Newick and NEXUS files, links tips one to one or many to many, untangles the trees, reports tree distances, conflicting clades and cophylogeny tests (ParaFit, PACo and reconciliation), and exports figures at journal column width as PDF, SVG, PNG or TIFF. This is the first public release.

## Downloads

| File | For |
|---|---|
| `TangleTree-1.0.0.msi` | Windows, with a bundled Java runtime |
| `TangleTree-1.0.0.dmg` | macOS, with a bundled Java runtime |
| `tangletree_1.0.0_amd64.deb` | Debian and Ubuntu Linux, with a bundled Java runtime |
| `TangleTree.jar` | any computer with Java 17 or newer (`java -jar TangleTree.jar`) |

The installers are not signed, so Windows and macOS warn at the first start that they cannot verify the publisher. On Windows, click More info and then Run anyway. On macOS 15 and later, click Done, then open System Settings › Privacy & Security and click Open Anyway beside TangleTree; on macOS 14 and earlier, Control-click the app and choose Open. `SHA256SUMS.txt` lists the checksum of every file, and the README (Installing, and the security warning on first start) explains each step. `TangleTree.jar` runs with Java without any warning.

## Highlights

* Two to six trees in one figure, with untangling that solves each step exactly for binary nodes and for polytomies of up to seven children.
* Robinson-Foulds, information theoretic, clustering information and quartet distances, checked against TreeDist 2.15.0, and conflict mapping of every branch missing from the compared tree.
* ParaFit, PACo and event based reconciliation, checked against ape 5.8.1 and paco 0.5.0 on simulated and published data.
* Click formatting of every element, journal presets, a figure check for print size, fonts and color vision deficiency, and a methods paragraph written from the settings.
* A toolbar and single-key shortcuts to rotate, ladderize, flip, root, collapse and delete, undo and redo buttons, and clade shading with opacity set live in the Format panel.
* A full command line (`java -jar TangleTree.jar --help`), including batch export of one tree against many gene trees.

## Examples with published data

The `examples/real` folder holds four published datasets with their projects, figures and distance tables, and `RealDataTest` checks them on every build.

* Nuclear and plastome trees of *Solanum* (Gagnon et al. 2022, Dryad doi:10.5061/dryad.2v6wwpzpt).
* Nuclear, plastid and mitochondrial trees of *Heuchera* (Folk et al. 2017, Dryad doi:10.5061/dryad.cd546).
* Figs and their pollinating wasps (Weiblen and Bush 2002) and pocket gophers and chewing lice (Hafner and Nadler 1988), from the Jane sample files.

## Citation

Poczai P (2026) TangleTree, a desktop and command line application for tanglegrams of phylogenetic trees. Version 1.0.0. https://github.com/Pangolin69/TangleTree

TangleTree is released under the MIT License.
