# Source of the fig and fig wasp trees

`Ficus-Ceratosolen.tree` is the sample file distributed with Jane (Conow et al. 2010), which encodes the phylogenies of 16 species of *Ficus* and their pollinating wasps (*Ceratosolen*) from Weiblen and Bush (2002), with one link per fig and wasp pair. `ficus_ceratosolen_host.tre`, `ficus_ceratosolen_parasite.tre` and `ficus_ceratosolen_assoc.tsv` were written from it by `tools/jane_to_newick.py`. The trees carry topology only, so ParaFit and PACo count branches. `taxa.tsv` gives the full genus names for display.

Conow C, Fielder D, Ovadia Y, Libeskind-Hadas R (2010) Jane: a new tool for the cophylogeny reconstruction problem. Algorithms for Molecular Biology 5, 16. https://doi.org/10.1186/1748-7188-5-16

Weiblen GD, Bush GL (2002) Speciation in fig pollinators and parasites. Molecular Ecology 11, 1573-1578. https://doi.org/10.1046/j.1365-294X.2002.01529.x
