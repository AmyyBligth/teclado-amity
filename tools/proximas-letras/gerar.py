#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Makes assets/next_letters_pt.txt (how likely each letter is after the start of a word) from the bundled dictionary.
Usage: gerar.py main_pt-BR.dict ChatWords.kt next_letters_pt.txt"""
import collections, math, os, re, struct, sys, unicodedata

data = open(sys.argv[1], 'rb').read()
magic, version, flags, size = struct.unpack('>IHHI', data[:12])
assert magic == 0x9BC13AFE
i, attrs = 12, []
while i < size:
    text = ''
    while data[i] != 0x1f:
        if data[i] >= 0x20: text += chr(data[i]); i += 1
        else: text += chr(int.from_bytes(data[i:i+3], 'big')); i += 3
    i += 1; attrs.append(text)
attrs = dict(zip(attrs[::2], attrs[1::2]))
table = attrs.get('codePointTable')
words = {}

def char(i):
    if data[i] >= 0x20: return (table[data[i] - 0x20] if table and data[i] - 0x20 < len(table) else chr(data[i])), i + 1
    return chr(int.from_bytes(data[i:i+3], 'big')), i + 3

def nodes(i, prefix):
    count = data[i]; i += 1
    if count & 0x80: count = (count & 0x7f) << 8 | data[i]; i += 1
    for _ in range(count):
        f = data[i]; i += 1
        text = prefix
        if f & 0x20:
            while data[i] != 0x1f:
                c, i = char(i); text += c
            i += 1
        else:
            c, i = char(i); text += c
        if f & 0x10:
            if not f & 0x03: words[text] = data[i]
            i += 1
        n = f >> 6
        if n:
            nodes(i + int.from_bytes(data[i:i+n], 'big'), text)
            i += n
        if f & 0x08: i += int.from_bytes(data[i:i+2], 'big')
        if f & 0x04:
            while True:
                b = data[i]; i += 1 + (b >> 4 & 3)
                if not b & 0x80: break

nodes(size, '')
chat = re.search(r'PORTUGUESE = \((.*?)\)\.split', open(sys.argv[2]).read(), re.S)[1]
for w in re.findall(r'[^"+\s]+', chat): words[w] = max(words.get(w, 0), 130)

weight = 0
for l in open(os.path.join(os.path.dirname(os.path.abspath(sys.argv[0])), 'conversa.txt'), encoding='utf8'):
    if l.strip().isdigit(): weight = int(l)
    elif not l.startswith('#'):
        for w in l.split(): words[w] = max(words.get(w, 0), weight)

def plain(w): return ''.join('ç' if c == 'ç' else unicodedata.normalize('NFD', c)[0] for c in w.lower())
start, inside = collections.defaultdict(collections.Counter), collections.defaultdict(collections.Counter)
total = 0
for word, f in words.items():
    w = plain(word)
    if not re.fullmatch('[a-zç]+', w): continue
    p = 1.15 ** f; total += p
    for n, c in enumerate(w + ' '):
        if n <= 5: start['^' + w[:n]][c] += p
        if n >= 3: inside[w[n-3:n]][c] += p

def line(context, counts):
    s = sum(counts.values())
    # one digit per letter: 0 is certain, each step halves the chance
    levels = collections.defaultdict(str)
    for c, v in counts.items():
        level = round(-math.log2(v / s))
        if level <= 6: levels[level] += c
    return context + ':' + ''.join(f'{k}{"".join(sorted(v)).replace(" ", "_")}' for k, v in sorted(levels.items()))
out = [line(c, n) for c, n in sorted(start.items()) if len(c) < 5 or sum(n.values()) > total * 4e-6]
out += [line(c, n) for c, n in sorted(inside.items()) if sum(n.values()) > total * 4e-6]
open(sys.argv[3], 'w').write('\n'.join(out) + '\n')
print(attrs, len(words), 'words', sorted(words, key=words.get)[-25:])
