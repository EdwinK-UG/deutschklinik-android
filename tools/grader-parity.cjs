#!/usr/bin/env node
// Runs the website's own grader over invented exercises and answers and writes its verdicts to
// core/src/test/resources/grader-parity.json, which GraderParityTest compares with the Kotlin grader.
//   node tools/grader-parity.cjs [path of the website checkout]
// Reads the website's last commit only; nothing is written there and no lesson text is used.
const { execFileSync } = require('node:child_process');
const fs = require('node:fs'), path = require('node:path');
const SITE = process.argv[2] || path.join(process.env.HOME, 'woerterbuch');
const src = execFileSync('git', ['-C', SITE, 'show', (process.argv[3] || 'origin/main') + ':grammatik/grammatik.js'], { encoding: 'utf8', maxBuffer: 1 << 26 });

function cut(start) {                                   // one top-level `const x = …;` line or `function x(…) {…}` block
  const a = src.indexOf('\n' + start) + 1; if (!a) throw new Error('not found: ' + start);
  if (!start.startsWith('function')) return src.slice(a, src.indexOf('\n', a));
  return src.slice(a, src.indexOf('\n}', a) + 2);
}
const parts = ['const plain =', 'const keepApos =', 'const sentenceNorm =', 'const norm =', 'const LET =', 'function answers(', 'function solText('].map(cut);
const CASE = { n: 'Nominativ', d: 'Dativ', a: 'Akkusativ' };
const { answers, solText, sentenceNorm, plain } = new Function('CASE', 'U', parts.join('\n') + '\nreturn { answers, solText, sentenceNorm, plain };')(CASE, s => s);

// the few DOM calls `answers` makes, answered from the learner's input
const cls = () => ({ add() {}, remove() {}, contains: () => false });
function itemEl(x, it, a) {
  const all = {}, one = {};
  if (x.type === 'select') all['input:checked'] = a.map(k => ({ value: String(k) }));
  if (x.type === 'cases') all['.gr-tag'] = [...it.matchAll(/\{([nda]):([^}]*)\}/g)].map((m, k) => ({ dataset: { k: m[1], st: a[k] || '' } }));
  if (x.type === 'choice') all['.gr-gap'] = [...it.replace(/^\{p:[^}]*\}\s*/, '').matchAll(/\(\(([^)]*)\)\)/g)].map((m, k) => ({ dataset: { ok: m[1].split('|')[0] }, querySelector: () => a[k] ? { textContent: a[k] } : null }));
  if (x.type === 'order') { all['.gr-line .gr-tile'] = a.map(t => ({ textContent: t })); one['.gr-pool'] = { children: { length: it.tiles.length - a.length } }; }
  if (x.type === 'fill') all['.gr-fill'] = [...it.replace(/^\{p:[^}]*\}\s*/, '').replace(/^\(([^)]*)\)\s*/, '').matchAll(/\[\[([^\]]*)\]\]/g)].map((m, k) => {
    let v = m[1], h; if (v[0] === '^') { v = v.slice(1); h = v[0]; }
    return { value: a[k] ?? '', dataset: { ok: JSON.stringify(v.split('|')), h }, classList: cls() }; });
  if (x.type === 'match') one.select = { value: a == null ? '' : 'abcdefghijklmnop'[a] };
  if (x.type === 'type') one['input,textarea'] = { value: a };
  return { querySelectorAll: s => all[s] || [], querySelector: s => one[s] || null };
}
function run(x, given) {
  const ue = { querySelectorAll: () => given.map((a, i) => itemEl(x, x.items[i], a)) };
  const res = answers(x, ue);
  // the two sums of check()
  const score = res.reduce((sum, r) => sum + (x.perGap && Number.isFinite(r.points) ? r.points : Number(r.ok)), 0), total = res.reduce((sum, r) => sum + (x.perGap && r.total ? r.total : 1), 0);
  return { score, total, passed: score / total >= .7, items: res.map(r => ({ ok: r.ok, ci: !!r.ci, given: r.given, empty: r.empty })), solutions: x.items.map(it => solText(x, it).replace('Richtig: ', '')) };
}

// ---- invented material
const fill = ['Ich [[trinke]] Tee.', '(kochen) Er [[kocht|kochte]] die Suppe und [[isst]] sie.', '{p:Tasse|x} Die [[^Tasse]] ist voll.', 'Das ist [[Pauls|Paul seine]] Lampe [ohne Klammer].', 'Kein Loch hier.', 'Zeile eins\nZeile [[zwei]].'];
const fillA = [['trinke'], ['Trinke'], [' trinke '], ['trinkt'], [''], ['trinke\u00a0'], ['\ufefftrinke']];
const choice = ['Wir ((gehen|geht|gehst)) nach Hause.', '{p:Hund|y} Der ((Hund|Hunde)) (klein) ((schläft|schlafen)).'];
const type = [{ q: 'Sag es [höflich].', pre: 'Bitte', end: '.', ok: ['geben Sie mir das Salz', 'reichen Sie mir das Salz'] }, { q: 'x', pre: '', end: '', ok: ['Hans\' Rad, das neu ist, steht hier'] }];
const typeA = ['geben Sie mir das Salz', 'Geben sie mir das salz!', 'geben  Sie mir,das Salz', '„geben Sie mir das Salz“', 'geben Sie mir Salz', '', ' ... ', 'reichen\u2003Sie mir das Salz', 'Hans’ Rad, das neu ist, steht hier.', 'Hans Rad das neu ist steht hier', 'Hans´ Rad , das neu ist ,steht hier', 'Hans\' Rad das neu ist, steht hier', 'hans` rad, das neu ist, steht hier', 'Hans\' Rad, das neu ist, steht hier'];
const cases = ['{n:Der Koch} gibt {d:dem Gast} {a:den Teller}.', 'Ohne Fall.'];
const order = [{ tiles: ['heute', 'regnet', 'es'], ok: ['heute regnet es', 'es regnet heute'], end: '.' }];
const match = [{ l: 'auf', r: 'dem Tisch' }, { l: 'in', r: 'der Tasse' }, { l: 'neben', r: 'der Tür' }];
const select = [{ q: 'Was ist rund?', options: ['Ball', 'Würfel', 'Ring'], ok: ['Ball', 'Ring'] }];

const out = [], add = (x, given) => out.push({ x, given, want: run(x, given) });
const flags = [{}, { perGap: true }, { strictCase: true }];
for (const f of flags) {
  for (const a of fillA) add({ type: 'fill', ...f, items: [fill[0]] }, [a]);
  for (const a of [['kocht', 'isst'], ['kochte', 'Isst'], ['kocht', 'esst'], ['', 'isst'], ['', '']]) add({ type: 'fill', ...f, items: [fill[1], fill[3]] }, [a, ['Paul seine']]);
  for (const a of ['Tasse', 'asse', 'tasse', 'ASSE', 'T', 'Tassen', '']) add({ type: 'fill', ...f, items: [fill[2], fill[4], fill[5]] }, [[a], [], ['Zwei']]);
  for (const a of [['gehen'], ['geht'], ['']]) for (const b of [['Hund', 'schläft'], ['Hund', ''], ['Hunde', 'schlafen'], ['', '']]) add({ type: 'choice', ...f, items: choice }, [a, b]);
  for (const g of [{}, { commas: true }, { apostrophe: true }, { commas: true, apostrophe: true }]) for (const a of typeA) add({ type: 'type', ...f, ...g, items: type }, [a, a]);
  for (const a of [['n', 'd', 'a'], ['n', 'a', 'd'], ['n', '', ''], ['', '', '']]) add({ type: 'cases', ...f, items: cases }, [a, []]);
  for (const a of [['heute', 'regnet', 'es'], ['es', 'regnet', 'heute'], ['regnet', 'es', 'heute'], ['heute', 'regnet'], []]) add({ type: 'order', ...f, items: order }, [a]);
  for (const a of [[0, 1, 2], [2, 1, 0], [null, 1, null], [null, null, null], [1, 1, 1]]) add({ type: 'match', ...f, items: match, _opts: ['der Tür', 'der Tasse', 'dem Tisch'] }, a);
  for (const a of [[0, 2], [0], [0, 1, 2], [], [1]]) add({ type: 'select', ...f, items: select }, [a]);
}
const norms = [...typeA, 'a – b', 'Größe', 'Gro\u0308ße', '»Ja!«', 'x\u200by', 'Tür;auf:zu'].flatMap(s => [[0, 0], [1, 0], [0, 1], [1, 1]].map(([c, a]) => [s, !!c, !!a, sentenceNorm(s, !!c, !!a)]));
const plains = ['{n:Der Hund} [[^bellt|bellte]] ((laut|leise)) [sehr].', '{p:Haus|z} Das {e:e} {v:ist} {t:gebaut}', ...fill, ...choice, ...cases].map(s => [s, plain(s)]);
const file = path.join(__dirname, '..', 'core', 'src', 'test', 'resources', 'grader-parity.json');
fs.writeFileSync(file, JSON.stringify({ cases: out, norms, plains }));
console.log(`${out.length} graded exercises, ${norms.length} normalised sentences, ${plains.length} plain texts`);
