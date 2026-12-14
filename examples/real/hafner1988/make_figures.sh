#!/bin/sh
# Redraws the figure and writes the cophylogeny report (run from this folder).
J=../../../TangleTree.jar
java -jar $J render gopher_louse.tangle gopher_louse.pdf gopher_louse.png 150
java -jar $J cophylo gopher_louse.tangle cophylo
