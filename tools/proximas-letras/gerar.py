#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Makes assets/next_letters_pt.txt (how likely each letter is after the start of a word)
and assets/next_words_pt.txt (which words follow a word) from ready-made lists:
 - the bundled dictionary main_pt-BR.dict
 - https://github.com/hermitdave/FrequencyWords content/2018/pt_br/pt_br_50k.txt (CC BY-SA 4.0)
 - https://github.com/orgtre/top-open-subtitles-sentences bld/top_sentences/pt_br_top_sentences.csv (CC BY 3.0)
 - https://downloads.tatoeba.org/exports/per_language/por/por_sentences.tsv.bz2, unpacked (CC BY 2.0)
Usage: gerar.py main_pt-BR.dict ChatWords.kt pt_br_50k.txt pt_br_top_sentences.csv por_sentences.tsv assets-folder"""
import collections, csv, math, os, re, struct, sys, unicodedata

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
chat = set(re.findall(r'[^"+\s]+', re.search(r'PORTUGUESE = \((.*?)\)\.split', open(sys.argv[2]).read(), re.S)[1]))
known = {w.lower() for w in words} | chat
# chance of each word: mostly from subtitles, the dictionary only adds the rare ones
total = sum(1.15 ** f for f in words.values())
chance = collections.Counter()
for w, f in words.items(): chance[w.lower()] += 0.05 * 1.15 ** f / total
spoken = [(l.split()[0], int(l.split()[1])) for l in open(sys.argv[3], encoding='utf8')]
spoken = [(w, n) for w, n in spoken if w in known]
total = sum(n for w, n in spoken)
for w, n in spoken: chance[w] += 0.95 * n / total
for w in chat: chance[w] += 5e-6
weight = 0
for l in open(os.path.join(os.path.dirname(os.path.abspath(sys.argv[0])), 'conversa.txt'), encoding='utf8'):
    if l.strip().isdigit(): weight = int(l) * 1e-6
    elif not l.startswith('#'):
        for w in l.split(): chance[w] = max(chance[w], weight)

def plain(w): return ''.join('ç' if c == 'ç' else unicodedata.normalize('NFD', c)[0] for c in w.lower())
start, inside = collections.defaultdict(collections.Counter), collections.defaultdict(collections.Counter)
total = 0
for word, p in chance.items():
    w = plain(word)
    if not re.fullmatch('[a-zç]+', w): continue
    total += p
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
folder = sys.argv[6]
open(folder + '/next_letters_pt.txt', 'w').write('\n'.join(out) + '\n')

follows = collections.defaultdict(collections.Counter)
def learn(sentence, n):
    before = '^'
    for part in re.findall(r"[a-zà-ÿ]+(?:-[a-zà-ÿ]+)*|[^\sa-zà-ÿ]", sentence.lower()):
        if not part[0].isalpha():
            # words are not related over the end of a sentence
            before = '^' if part in '.!?' else None if part not in '"\'' else before
            continue
        if part not in known: before = None; continue
        if before: follows[before][part] += n
        before = part
top = [(s, int(n)) for s, n in list(csv.reader(open(sys.argv[4], encoding='utf8')))[1:]]
sentences = [l.rstrip('\n').split('\t')[2] for l in open(sys.argv[5], encoding='utf8')]
# both sources count the same; the root keeps the few most common sentences from drowning the others
scale = len(sentences) / sum(n ** 0.5 for s, n in top)
for s, n in top: learn(s, n ** 0.5 * scale)
for s in sentences: learn(s, 1)
SKIP = {'tom', 'mary', 'maria', 'john', 'boston', 'jackson'}  # the favourite examples of Tatoeba
lines = []
for word, after in sorted(follows.items()):
    after = [(w, round(n)) for w, n in after.most_common(60) if n >= 2 and w not in SKIP][:40]
    if after and word not in SKIP: lines.append(word + ':' + ' '.join(f'{w} {n}' for w, n in after))
open(folder + '/next_words_pt.txt', 'w').write('\n'.join(lines) + '\n')
print(len(known), 'words,', len(lines), 'words with followers', sum(l.count(' ') + 1 for l in lines) // 2, 'pairs')
