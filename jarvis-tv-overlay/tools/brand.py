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

def c_bytes(s):
    """Decode a C string literal body to the bytes the C compiler emits.

    idioma.c binary-searches with strcmp(), so the table must be sorted
    by these decoded bytes, not by the raw escaped source text (sorting
    by source puts e.g. \\303\\241 after plain letters it precedes).
    """
    out = bytearray(); i = 0
    simple = {"a":7,"b":8,"f":12,"n":10,"r":13,"t":9,"v":11,
              "\\":92,"'":39,'"':34,"?":63}
    while i < len(s):
        c = s[i]
        if c != "\\":
            out += c.encode("utf-8"); i += 1; continue
        i += 1
        if i >= len(s):
            out += b"\\"; break
        c = s[i]
        if c in simple:
            out.append(simple[c]); i += 1
        elif c == "x":
            j = i + 1
            while j < len(s) and s[j] in "0123456789abcdefABCDEF":
                j += 1
            assert j > i + 1, "bad \\x escape in " + s
            out.append(int(s[i+1:j], 16) & 0xFF); i = j
        elif c in "01234567":
            j = i
            while j < len(s) and j < i + 3 and s[j] in "01234567":
                j += 1
            out.append(int(s[i:j], 8) & 0xFF); i = j
        elif c in "uU":
            n = 4 if c == "u" else 8
            out += chr(int(s[i+1:i+1+n], 16)).encode("utf-8"); i += 1 + n
        else:
            out += c.encode("utf-8"); i += 1
    return bytes(out)
for i in entry_idx:
    if key_of(lines[i]) in keep_keys:
        # translation may still say Nuviofy (attribution) - keep as is
        continue
    lines[i], n = quoted(lines[i]); total += n
entries = [lines[i] for i in entry_idx]
order = sorted(range(len(entries)),
               key=lambda j: c_bytes(key_of(entries[j])))
assert len(set(key_of(e) for e in entries)) == len(entries), "dup keys"
sorted_keys = [c_bytes(key_of(entries[j])) for j in order]
assert all(a < b for a, b in zip(sorted_keys, sorted_keys[1:])), \
    "idioma_tab.h not strictly increasing by decoded key bytes"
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
