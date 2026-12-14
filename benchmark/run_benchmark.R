# Untangling benchmark: TangleTree (both trees free; exact one-sided with tree A fixed) against phytools::cophylo(rotate = TRUE).
# Tree pairs: random trees (ape::rtree) of 20, 50, 100 and 200 tips; the second tree is the first after 5%, 10% or 20% of n
# random SPR moves (phangorn::rSPR, one move at a time); both trees are then given random child orders. Five replicates each.
# Run from the repository folder after ./build.sh:
#   javac -cp TangleTree.jar -d benchmark/classes benchmark/Bench.java
#   Rscript benchmark/run_benchmark.R
suppressMessages({library(ape); library(phangorn); library(phytools)})
set.seed(2026)
wd <- file.path(tempdir(), "bench"); dir.create(wd, recursive = TRUE, showWarnings = FALSE)
design <- expand.grid(n = c(20, 50, 100, 200), spr = c(0.05, 0.1, 0.2), rep = 1:5)
shuffle <- function(tr) {
  rec <- function(node) {
    if (node <= Ntip(tr)) return(tr$tip.label[node])
    ch <- tr$edge[tr$edge[, 1] == node, 2]; ch <- ch[sample.int(length(ch))]
    parts <- vapply(ch, function(c) paste0(rec(c), ":", format(tr$edge.length[match(c, tr$edge[, 2])], digits = 6)), "")
    paste0("(", paste(parts, collapse = ","), ")")
  }
  read.tree(text = paste0(rec(Ntip(tr) + 1), ";"))
}
pairTrees <- function(n, k) {
  repeat {
    t1 <- rtree(n, br = runif); t1$tip.label <- paste0("t", seq_len(n))
    t2 <- t1; ok <- TRUE
    for (j in seq_len(k)) {
      t2 <- tryCatch(rSPR(t2, moves = 1), error = function(e) NULL)
      if (is.null(t2)) { ok <- FALSE; break }
      if (!is.binary(t2)) t2 <- multi2di(t2)
    }
    if (ok) return(list(t1, t2))
  }
}
rows <- list()
for (i in seq_len(nrow(design))) {
  n <- design$n[i]; k <- max(1, round(design$spr[i] * n))
  tp <- pairTrees(n, k); t1 <- shuffle(tp[[1]]); t2 <- shuffle(tp[[2]])
  f1 <- file.path(wd, sprintf("p%03d_a.tre", i)); f2 <- file.path(wd, sprintf("p%03d_b.tre", i))
  write.tree(t1, f1); write.tree(t2, f2)
  rows[[i]] <- data.frame(id = sprintf("p%03d", i), a = f1, b = f2, n = n, spr = k)
}
pairs <- do.call(rbind, rows)
write.table(pairs[, c("id", "a", "b")], file.path(wd, "pairs.tsv"), sep = "\t", quote = FALSE, row.names = FALSE, col.names = FALSE)
system2("java", c("-cp", "TangleTree.jar:benchmark/classes", "fi.helsinki.tangletree.Bench", file.path(wd, "pairs.tsv"), file.path(wd, "tangletree.tsv")))
tt <- read.delim(file.path(wd, "tangletree.tsv"), header = FALSE, col.names = c("id", "mode", "sec", "orderA", "orderB"), colClasses = "character")
metrics <- function(oa, ob) {
  pa <- setNames(seq_along(oa), oa); pb <- setNames(seq_along(ob), ob)[oa]
  n <- length(oa); x <- as.numeric(pa); y <- as.numeric(pb); cr <- 0
  for (u in 1:(n - 1)) cr <- cr + sum((y[(u + 1):n] - y[u]) < 0)
  c(crossings = cr, displacement = mean(abs(x - y)))
}
res <- list()
for (r in seq_len(nrow(tt))) {
  m <- metrics(strsplit(tt$orderA[r], ",")[[1]], strsplit(tt$orderB[r], ",")[[1]])
  res[[length(res) + 1]] <- data.frame(id = tt$id[r], tool = ifelse(tt$mode[r] == "MINIMISE", "TangleTree, both free", "TangleTree, one side (exact)"),
                                       crossings = m[[1]], displacement = m[[2]], sec = as.numeric(tt$sec[r]))
}
tipOrder <- function(tr) { tr <- reorder(tr, "cladewise"); tr$tip.label[tr$edge[tr$edge[, 2] <= Ntip(tr), 2]] }
for (i in seq_len(nrow(pairs))) {
  t1 <- read.tree(pairs$a[i]); t2 <- read.tree(pairs$b[i])
  m0 <- metrics(tipOrder(t1), tipOrder(t2))
  res[[length(res) + 1]] <- data.frame(id = pairs$id[i], tool = "input order", crossings = m0[[1]], displacement = m0[[2]], sec = NA)
  o <- NULL
  tm <- system.time(o <- tryCatch(suppressMessages(cophylo(t1, t2, rotate = TRUE, print = FALSE)), error = function(e) NULL))[["elapsed"]]
  if (is.null(o)) next
  m <- metrics(tipOrder(o$trees[[1]]), tipOrder(o$trees[[2]]))
  res[[length(res) + 1]] <- data.frame(id = pairs$id[i], tool = "phytools cophylo", crossings = m[[1]], displacement = m[[2]], sec = tm)
}
all <- merge(do.call(rbind, res), pairs[, c("id", "n", "spr")], by = "id")
write.csv(all, "untangling_benchmark_raw.csv", row.names = FALSE)
