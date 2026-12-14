#!/usr/bin/env python3
"""Convert a Jane / Tarzan .tree file (HOSTTREE, HOSTNAMES, PARASITETREE, PARASITENAMES, PHI)
into two Newick files and a tab-separated association table for TangleTree.

usage: jane_to_newick.py FILE.tree OUTPREFIX
writes OUTPREFIX_host.tre, OUTPREFIX_parasite.tre and OUTPREFIX_assoc.tsv (parasite, host).
Spaces, dots and quotes in names become underscores; trees carry no branch lengths."""
import re, sys

def blocks(text):
    out, cur = {}, None
    for line in text.splitlines():
        s = line.strip()
        if not s:
            continue
        if re.fullmatch(r"[A-Z]+", s):
            cur = s; out[cur] = []
        elif cur:
            out[cur].append(line.rstrip("\n").split("\t"))
    return out

def label(name):
    name = name.replace("'", "").strip()
    name = re.sub(r"^([A-Z])\.? +", r"\1._", name)       # 'F variegata' and 'F. sur' -> 'F._sur'
    return re.sub(r"[\s]+", "_", name)

def newick(rows, names):
    kids = {r[0]: (r[1], r[2]) for r in rows}
    nm = {r[0]: r[1] for r in names}
    root = rows[0][0]
    def rec(v):
        a, b = kids[v]
        if a == "null":
            return label(nm[v])
        return "(" + rec(a) + "," + rec(b) + ")"
    return rec(root) + ";"

def main(path, prefix):
    b = blocks(open(path, encoding="latin-1").read())
    hn = {r[0]: r[1] for r in b["HOSTNAMES"]}
    pn = {r[0]: r[1] for r in b["PARASITENAMES"]}
    open(prefix + "_host.tre", "w").write(newick(b["HOSTTREE"], b["HOSTNAMES"]) + "\n")
    open(prefix + "_parasite.tre", "w").write(newick(b["PARASITETREE"], b["PARASITENAMES"]) + "\n")
    with open(prefix + "_assoc.tsv", "w") as f:
        f.write("parasite\thost\n")
        for h, p in b["PHI"]:
            f.write(label(pn[p]) + "\t" + label(hn[h]) + "\n")

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
