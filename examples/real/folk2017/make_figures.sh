#!/bin/sh
# Draws the Heuchera three-genome figure, its methods text and distance table (run from this folder).
# nuclear.tre, chloroplast.tre and mito.tre are NuclearTreeUnpartitioned.tre, ChloroplastOneIRunpartitioned.tre
# and MitochondrionTree66taxaUnpartitioned.tre of Folk et al. (2017), Dryad doi:10.5061/dryad.cd546 (CC0).
J=../../../TangleTree.jar
java -jar $J render folk_threeway.tangle folk_threeway.pdf folk_threeway.png 150
java -jar $J methods folk_threeway.tangle folk_threeway_methods.txt -q
java -jar $J compare folk_threeway.tangle folk_threeway_distances.tsv -q
