#!/bin/sh
# Draws example_uneven.pdf and .png from the trees in this folder (run from this folder).
java -jar ../../TangleTree.jar render -t nuclear.tre -t plastome.tre -t mito.tre -m taxa.tsv \
  --title A="Nuclear (30 species)" --title B="Plastome (54 accessions, 40 species)" --title C="Mitochondrion (44 species)" \
  --outgroup A=Solanum_sp01 --outgroup B=Solanum_sp01_A --outgroup C=Solanum_sp01 \
  --set keepSharedOnly=false --set shorterTrees=STRETCH --preset nature2 \
  --group-colour "clade 1=#E69F00" --group-colour "clade 2=#CC79A7" --group-colour "clade 3=#009E73" \
  --save-project uneven.tangle ../example_uneven.pdf ../example_uneven.png 200
