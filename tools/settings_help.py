#!/usr/bin/env python3
"""Writes src/main/resources/fi/helsinki/tangletree/settings_help.tsv: for every setting, the GUI tab,
the label and the tooltip, read from the form calls in MainFrame.java, plus the settings that have no
form field. Run it after adding or renaming a setting; SettingsHelpTest fails when one is missing."""
import re, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
src = (root / "src/main/java/fi/helsinki/tangletree/MainFrame.java").read_text(encoding="utf-8")
methods = {"treesTab": "Trees", "taxaTab": "Taxa", "groupsTab": "Groups", "layoutForm": "Layout", "connectorForm": "Connectors",
           "untangleForm": "Untangle", "annotationsTab": "Annotations", "compareForm": "Compare", "legendForm": "Legend & export"}
starts = sorted((m.start(), methods.get(m.group(1))) for m in re.finditer(r'private \w+ (\w+)\(', src))
def tab(pos):
    t = None
    for p, n in starts:
        if p < pos: t = n
    return t or ""
out = {}
for m in re.finditer(r'\bf\.(\w+)\(', src):
    i = m.end(); depth = 1; j = i; inq = False
    while depth > 0 and j < len(src):
        c = src[j]
        if inq:
            if c == '\\': j += 1
            elif c == '"': inq = False
        elif c == '"': inq = True
        elif c == '(': depth += 1
        elif c == ')': depth -= 1
        j += 1
    stmt = src[i:j - 1]
    lab = re.match(r'\s*"((?:[^"\\]|\\.)*)"', stmt)
    fld = re.search(r'\(\)\s*->\s*(s|ts\(\w\))\.(\w+)', stmt)
    if not lab or not fld: continue
    tail = stmt[stmt.find(fld.group(0)):]
    tip = " ".join(re.findall(r'"((?:[^"\\]|\\.)*)"', tail))
    key = ("treeX." if fld.group(1) != "s" else "") + fld.group(2)
    out.setdefault(key, (tab(m.start()), lab.group(1), tip))
extra = {
    "conflictReference": ("Compare", "Conflict reference tree", "Tree that branch conflicts are mapped against (0 = A, 1 = B and so on); that tree itself is compared with its neighbour"),
    "journalPreset": ("Legend & export", "Journal size", "Name of the journal size preset used by the figure check; set it with --preset"),
    "pdfEmbedFonts": ("Legend & export", "Embed fonts in PDF", "Keep PDF text editable with the font embedded; when off, text is drawn as outlines"),
    "referenceTree": ("Untangle", "Reference tree", "Tree whose tip order stays fixed when untangling against a reference (0 = A, 1 = B ...)"),
    "refineFlips": ("Untangle", "Refine by single flips", "After untangling, try rotating single nodes and keep each rotation that removes crossings"),
    "treeX.collapseClades": ("Trees", "Nodes removed by hand", "Clades (sorted tip labels joined by ;) collapsed with Delete in the figure, one per line; Restore deleted nodes clears it"),
}
for k, v in extra.items(): out.setdefault(k, v)
def clean(t): return t.replace("\\n", " ").replace("\\\"", "\"").replace("\t", " ")
lines = ["key\ttab\tlabel\tdescription"] + [f"{k}\t{a}\t{clean(b)}\t{clean(c)}" for k, (a, b, c) in sorted(out.items())]
dest = root / "src/main/resources/fi/helsinki/tangletree/settings_help.tsv"
dest.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(f"{len(out)} settings described in {dest.relative_to(root)}")
