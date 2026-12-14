# Reference values for the two host and parasite examples, from ape and paco in R.
# Run from examples/real:  Rscript cophylo_check_in_R.R
# Trees have no branch lengths, so every branch counts 1, as TangleTree does.
# Results with ape 5.8.1, paco 0.5.0 and vegan 2.7.5 (R 4.5.3):
#   weiblen2002  ParaFitGlobal 32585.0156  PACo m2 59.6539
#   hafner1988   ParaFitGlobal  6959.2000  PACo m2 39.2564
suppressMessages({library(ape); library(paco); library(vegan)})
run <- function(dir, pre) {
  h <- read.tree(file.path(dir, paste0(pre, "_host.tre")))
  p <- read.tree(file.path(dir, paste0(pre, "_parasite.tre")))
  a <- read.delim(file.path(dir, paste0(pre, "_assoc.tsv")))
  hD <- cophenetic(compute.brlen(h, 1)); pD <- cophenetic(compute.brlen(p, 1))
  HP <- matrix(0, nrow(hD), nrow(pD), dimnames = list(rownames(hD), rownames(pD)))
  for (i in seq_len(nrow(a))) HP[a$host[i], a$parasite[i]] <- 1
  set.seed(1)
  pf <- parafit(hD, pD, HP, nperm = 999, test.links = TRUE, correction = "none", silent = TRUE)
  D <- add_pcoord(prepare_paco_data(H = hD, P = pD, HP = HP), correction = "none")
  pc <- suppressWarnings(PACo(D, nperm = 999, seed = 1, method = "r0", symmetric = FALSE))
  cat("\n==", dir, "\n")
  cat(sprintf("ParaFitGlobal %.4f  P %.4f\n", pf$ParaFitGlobal, pf$p.global))
  cat(sprintf("PACo m2 %.4f  P %.4f\n", pc$gof$ss, pc$gof$p))
  print(pf$link.table)
  print(round(residuals_paco(pc$proc), 4))
}
run("weiblen2002", "ficus_ceratosolen")
run("hafner1988", "gopher_louse")
