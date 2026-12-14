#!/bin/sh
# Draws the two Solanum figures, their methods text and distance tables from the projects in this folder
# (run from this folder). Trees 7 (tc_40min20_Astral) and 4 (pl_all_151_BestScheme) of
# Appendix_S17_10_species_trees.nex, Gagnon et al. (2022), Dryad doi:10.5061/dryad.2v6wwpzpt (CC0).
J=../../../TangleTree.jar
for p in gagnon_shared gagnon_alltips; do
  java -jar $J render $p.tangle $p.pdf $p.png 150
  java -jar $J methods $p.tangle ${p}_methods.txt -q
  java -jar $J compare $p.tangle ${p}_distances.tsv -q
done
