#!/bin/sh
# Redraws the figure and writes the cophylogeny report (run from this folder).
J=../../../TangleTree.jar
java -jar $J render ficus_ceratosolen.tangle ficus_ceratosolen.pdf ficus_ceratosolen.png 150
java -jar $J cophylo ficus_ceratosolen.tangle cophylo
