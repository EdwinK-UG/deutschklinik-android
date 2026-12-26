#!/usr/bin/env node
// Runs invented flashcards and words through the website's own functions and writes what they answer to
// core/src/test/resources/study-parity.json; CardsTest and TopicTest compare the Kotlin versions with it.
//   node tools/study-parity.cjs [path of the website checkout]
// Reads the website's last commit only; nothing is written there and no lesson text is used.
const { execFileSync } = require('node:child_process');
const fs = require('node:fs'), path = require('node:path');
const SITE = process.argv[2] || path.join(process.env.HOME, 'woerterbuch');
const show = f => execFileSync('git', ['-C', SITE, 'show', (process.argv[3] || 'origin/main') + ':' + f], { encoding: 'utf8', maxBuffer: 1 << 28 });
const between = (s, a, b) => { const i = s.indexOf(a), j = s.indexOf(b, i); if (i < 0 || j < 0) throw new Error('not found: ' + a); return s.slice(i, j); };

// flashcards: 40 cards, 12 answers each
let T = 1700000000000; const DAY = 864e5;
const card = new Function('now', 'DAY', between(show('index.html'), 'function newCard()', '/* ---------- DECKS') + ';return {newCard,grade,nextIvLabel}')(() => T, DAY);
let seed = 7; const rnd = () => (seed = (seed * 1103515245 + 12345) % 2147483648) / 2147483648;
const cards = Array.from({ length: 40 }, () => { const c = card.newCard(); return Array.from({ length: 12 }, () => {
  const g = Math.floor(rnd() * 4), label = card.nextIvLabel(c, g); card.grade(c, g);
  const step = [g, label, c.state, +c.ef.toFixed(9), c.iv, c.reps, c.lapses, c.step, c.due - T]; T += Math.floor(rnd() * 5 * DAY); return step; }); });

// words of a topic: the line under a card, the plural note, the marked words of a sentence
const gram = show('grammatik/grammatik.js');
const words = new Function('H', between(gram, 'const VPOS =', 'function vcard(') + between(gram, 'function plNote(', 'const VKKEY') + ';return {vsub,vforms,vmark,plNote}')(s => s);
const list = [
  { w: 'Lampe', ps: 'n', ar: 'die', pl: 'Lampen' }, { w: 'Korb', ps: 'n', ar: 'der', pl: 'Körbe' }, { w: 'Baum', ps: 'n', ar: 'der', pl: 'Bäume' }, { w: 'Dach', ps: 'n', ar: 'das', pl: 'Dächer' },
  { w: 'Ordner', ps: 'n', ar: 'der', pl: 'Ordner' }, { w: 'Obst', ps: 'n', ar: 'das', sg: true }, { w: 'Ferien', ps: 'n', pf: true, pl: 'Ferien' }, { w: 'Museum', ps: 'n', ar: 'das', pl: 'Museen' },
  { w: 'Apfel', ps: 'n', ar: 'der', pl: 'Äpfel' }, { w: 'Milch', ps: 'n', ar: 'die' }, { w: 'Ofen', ps: 'n', ar: 'der', pl: 'Öfen' }, { w: 'Haustür', ps: 'n', ar: 'die', pl: 'Haustüren' },
  { w: 'aufräumen', ps: 'v', pres: ['räume auf', 'räumst auf', 'räumt auf', 'räumen auf', 'räumt auf', 'räumen auf'], prt: 'räumte auf', pp: 'aufgeräumt', aux: 'haben' },
  { w: 'lachen', ps: 'v', pres: ['lache', 'lachst', 'lacht', 'lachen', 'lacht', 'lachen'], prt: 'lachte', pp: 'gelacht', aux: 'haben' }, { w: 'wandern', ps: 'v', pres: ['wandere', 'wanderst', 'wandert', 'wandern', 'wandert', 'wandern'], prt: 'wanderte', pp: 'gewandert', aux: 'sein' },
  { w: 'warm', ps: 'adj', comp: 'wärmer', sup: 'am wärmsten' }, { w: 'lila', ps: 'adj' }, { w: 'gestern', ps: 'adv' }, { w: 'wohin', ps: 'w' }, { w: 'Servus', ps: 'intj' }, { w: 'elf', ps: 'num' }, { w: 'neben', ps: 'prep' }, { w: 'jemand', ps: 'pron' }, { w: 'sobald', ps: 'conj' }, { w: 'soso', ps: '??' },
];
const said = ['Er räumt am Samstag die Garage auf.', 'Auf dem Tisch steht eine warme Lampe; die Lampen im Flur sind kalt.', 'Räumst du auf?', 'Die Körbe, die Äpfel – und elf Bäume!', 'Wir lachten, sie lachte, ihr lachtet. Gelacht wurde viel.', 'Am wärmsten ist es neben dem Ofen.', 'Sobald jemand Servus sagt, wandern wir los.', 'Obst, Obst und nochmals OBST'];
const topic = list.map(x => ({ word: x, line: words.vsub(x), plural: words.plNote(x), forms: [...words.vforms(x)].sort(), marked: said.map(s => words.vmark(x, s).replace(/<mark>/g, '[').replace(/<\/mark>/g, ']')) }));

// C1: normalising and checking an answer
const world = new Function(between(show('grammatik/vocabulary.js'), ' const norm=', ' const shuffle=') + between(show('grammatik/vocabulary.js'), ' function grade(', '\n') + ';return {norm,grade}')();
const answers = [['die Übergangslösung', 'Die Uebergangsloesung '], ['Großzügigkeit', 'grosszuegigkeit'], ['etwas in Kauf nehmen', 'etwas  in kauf nehmen!'], ['heikel', 'heickel'], ['„Na und?“', 'na und'], ["wie geht's", 'wie gehts'], ['sich äußern (zu)', 'sich aeussern zu'], ['maß', 'mass'], ['x', ''], ['x', '   '], ['STRASSE', 'straße'], ['e\u0301clair', '\u00e9clair']]
  .map(([a, given]) => ({ ans: a, given, norm: world.norm(a), right: world.grade({ t: 'text', ans: ['ganz anders', a] }, given) }));

const out = path.join(__dirname, '../core/src/test/resources/study-parity.json');
fs.writeFileSync(out, JSON.stringify({ cards, topic, said, answers }));
console.log(`${cards.length * 12} answers on cards, ${topic.length} words × ${said.length} sentences, ${answers.length} typed answers`);
