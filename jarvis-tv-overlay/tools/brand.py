#!/usr/bin/env python3
"""Jarvis branding: visible "Nuviofy" -> "Jarvis" in UI strings.

Exceptions (legal attribution): apoio.c (support QR labels) and
novidades*.c (support-the-original-author cards) keep the name.
idioma*.h keys must match the renamed C strings, so they are renamed
too (except attribution keys) and idioma_tab.h is re-sorted by key
bytes with the same permutation applied to every parallel table,
or the binary search in idioma.c silently breaks.
Run from the assembled app root (src/ present).
"""
import pathlib, re, sys

root = pathlib.Path("src")
STR = re.compile(r'"(?:\\.|[^"\\])*"')
KEEP_FILES = ("apoio.c",)

def is_keep(name):
    return name in KEEP_FILES or name.startswith("novidades")

def quoted(s):
    n = 0
    def rep(m):
        nonlocal n
        n += m.group(0).count("Nuviofy")
        return m.group(0).replace("Nuviofy", "Jarvis")
    return STR.sub(rep, s), n

total = 0
keep_keys = set()
for p in sorted(list(root.glob("*.c")) + list(root.glob("*.inc"))):
    s = p.read_text()
    if is_keep(p.name):
        for m in STR.finditer(s):
            if "Nuviofy" in m.group(0):
                keep_keys.add(m.group(0)[1:-1])
        continue
    s2, n = quoted(s)
    if n:
        p.write_text(s2); total += n
        print("brand", p.name, n)

# idioma tables: rename, then re-sort master + permute parallels.
tab = root / "idioma_tab.h"
lines = tab.read_text().split("\n")
entry_idx = [i for i, l in enumerate(lines) if l.strip().startswith("{")]
def key_of(line):
    m = STR.search(line)
    return m.group(0)[1:-1] if m else ""
for i in entry_idx:
    if key_of(lines[i]) in keep_keys:
        # translation may still say Nuviofy (attribution) - keep as is
        continue
    lines[i], n = quoted(lines[i]); total += n
entries = [lines[i] for i in entry_idx]
order = sorted(range(len(entries)),
               key=lambda j: key_of(entries[j]).encode("utf-8"))
assert len(set(key_of(e) for e in entries)) == len(entries), "dup keys"
for pos, i in enumerate(entry_idx):
    lines[i] = entries[order[pos]]
tab.write_text("\n".join(lines))

for p in sorted(root.glob("idioma_*.h")):
    if p.name == "idioma_tab.h":
        continue
    ls = p.read_text().split("\n")
    idx = [i for i, l in enumerate(ls) if l.strip().startswith("T(")]
    if len(idx) != len(entries):
        print("WARN", p.name, "entries", len(idx), "!=", len(entries))
        # still rename in place; alignment was already off upstream
        for i in idx:
            if key_of(ls[i]) not in keep_keys:
                ls[i], n = quoted(ls[i]); total += n
        p.write_text("\n".join(ls))
        continue
    for i in idx:
        if key_of(ls[i]) not in keep_keys:
            ls[i], n = quoted(ls[i]); total += n
    ents = [ls[i] for i in idx]
    for pos, i in enumerate(idx):
        ls[i] = ents[order[pos]]
    p.write_text("\n".join(ls))

print("brand total", total, "keep keys", len(keep_keys))
# Verify: no visible Nuviofy left outside keep files / attribution lines.
left = []
for p in sorted(list(root.glob("*.c")) + list(root.glob("*.inc"))):
    if is_keep(p.name):
        continue
    for m in STR.finditer(p.read_text()):
        if "Nuviofy" in m.group(0):
            left.append((p.name, m.group(0)[:80]))
if left:
    print("LEFTOVER", left[:10]); sys.exit(1)
