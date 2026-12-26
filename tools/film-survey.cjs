#!/usr/bin/env node
// Which films the live site has, per level, and which player features and drawings they use. Prints counts and names only;
// scene texts are read into memory and never saved.
//   node tools/film-survey.cjs [path of the website checkout] [git ref, default origin/main]
const vm = require('node:vm'), fs = require('node:fs'), path = require('node:path'), { execFileSync } = require('node:child_process');
const SITE = process.argv[2] || '/Users/edwin/woerterbuch', REF = process.argv[3] || 'origin/main', JS = path.join(__dirname, '../app/src/main/assets/js/');
const git = (...a) => execFileSync('git', ['-C', SITE, ...a], { maxBuffer: 1 << 28 }).toString(), show = f => git('show', REF + ':' + f);
const ctx = vm.createContext({}), run = (c, n) => vm.runInContext(c, ctx, { filename: n }), own = f => fs.readFileSync(JS + f, 'utf8');
run(own('lesson-env.js'), 'env'); run(show('grammatik/catalog.js') + '\nwindow.__DK_LESSON_EXERCISES=LESSON_EXERCISES;', 'catalog');
run(show('grammatik/illustrations.js'), 'ill'); run(show('grammatik/vocabulary-art.js'), 'va'); run(show('js/lesson-help.js'), 'help');
const g = show('grammatik/grammatik.js'), at = g.lastIndexOf('})();');
run(g.slice(0, at) + ";window.__X={WERKSTATT,englishFilm,isRef};window.__DK_EXPORT={GROUPS,READY,A1B1_NO,SOURCE_NO,K,ART,gNo,topicNo,WERKSTATT,SPEAK,hasWatch};})();" + g.slice(at + 5), 'grammatik');
run(own('lesson-bridge.js'), 'bridge');
const groups = JSON.parse(run('window.__DK_EXPORT_CATALOG()', 'x')).groups, W = JSON.parse(run('JSON.stringify(window.__X.WERKSTATT)', 'w'));
const films = [], levels = {};
for (const grp of groups) for (const c of grp.chapters) {
  const l = c.level || grp.level, k = levels[l] = levels[l] || { chapters: 0, topics: 0, lists: 0, films: 0, withoutFilm: [] };
  if (c.vocab) { k.topics++; continue } if (run(`window.__X.isRef(${c.n})`, 'r')) { k.lists++; continue } k.chapters++;
  const ed = run(`window.__X.englishFilm({n:${+c.n},level:${JSON.stringify(l)}})`, 'e'), w = W[c.n];
  if (ed || w?.hero) { k.films++; films.push({ n: c.n, l, ed, langs: ed ? ['en'] : w.langs || ['de', 'en', 'fr', 'sw'] }) } else k.withoutFilm.push(c.n);
}
for (const [l, k] of Object.entries(levels)) console.log(l, JSON.stringify(k));
console.log('films with German:', films.filter(f => f.langs.includes('de')).map(f => f.n).join(' '));
console.log('older films kept beside A1/A2:', films.filter(f => f.ed && W[f.n]).map(f => f.n).join(' '), '| opening film:', Object.keys(W).filter(n => W[n].opening).join(' '), '| lesson corrections:', Object.keys(W).filter(n => W[n].fix).join(' '));
const baked = { thing: new Set(Object.keys(JSON.parse(show('assets/scene/tiere.json')).things)), pic: new Set(Object.keys(JSON.parse(show('assets/scene/bilder.json')).pictures)) };
const sets = new Set(git('ls-tree', '--name-only', REF, 'assets/scene/sets/').split('\n').filter(f => f.endsWith('.json')).map(f => path.basename(f, '.json')));
for (const f of git('ls-tree', '-r', '--name-only', REF, 'assets/film/').split('\n').filter(f => f.endsWith('art.json'))) { const a = JSON.parse(show(f)); Object.keys(a.things || {}).forEach(x => baked.thing.add(x)); Object.keys(a.pictures || {}).forEach(x => baked.pic.add(x)); Object.keys(a.sets || {}).forEach(x => sets.add(x)) }
const worker = /workerUrl[^"']*["']([^"']+)/.exec(show('config.js'))[1], use = { step: {}, set: {}, thing: {}, pic: {}, board: {} }, add = (m, k, f) => (use[m][k] = use[m][k] || new Set()).add(f.l + f.n), failed = [];
(async () => {
  const q = [...films];
  await Promise.all(Array.from({ length: 4 }, async () => { while (q.length) {
    const f = q.shift(); let j; for (let i = 0; i < 4 && !j; i++) try { const r = await fetch(`${worker}/film-audio?chapter=${f.n}${f.ed ? '&edition=' + f.ed : ''}`, { headers: { 'X-Deutschklinik-Client': 'android/dev' } }); if (r.ok) j = await r.json(); else throw 0 } catch { await new Promise(r => setTimeout(r, 1500)) }
    const data = (j?.cues || []).filter(c => c.id.endsWith('|data|-') && !c.id.includes('-opening|')); if (!data.length) failed.push(f.n);
    for (const d of data) { const x = JSON.parse(d.say), mine = new Set(Object.keys(x.things || {})); [x.set, ...(x.sets || []), ...x.acts.map(a => a.set)].filter(Boolean).forEach(s => add('set', s, f));
      for (const a of x.acts) for (const b of a.beats) for (const s of [].concat(b)) if (s && typeof s === 'object') Object.keys(s).forEach(k => add('step', k, f));
      for (const b of Object.values(x.boards || {})) for (const it of b?.items || []) if (it && typeof it === 'object') Object.keys(it).forEach(k => add('board', k, f));
      (function walk(o) { if (Array.isArray(o)) return o.forEach(walk); if (!o || typeof o !== 'object') return; if (typeof o.thing === 'string' && !mine.has(o.thing)) add('thing', o.thing, f); if (typeof o.pic === 'string' && o.pic) add('pic', o.pic, f); Object.values(o).forEach(walk) })([x.acts, x.practiceStage, x.practice, x.filmStart]) }
  } }));
  const list = (m, only = () => true) => Object.entries(use[m]).filter(([k]) => only(k)).sort((a, b) => b[1].size - a[1].size).map(([k, s]) => k + '×' + s.size).join(' ') || '–';
  console.log('films', films.length, 'not delivered:', failed.join(' ') || 'none'); console.log('steps:', list('step')); console.log('board items:', list('board')); console.log('sets:', list('set'));
  console.log('sets drawn only by website code:', list('set', k => !sets.has(k))); console.log('things drawn only by website code:', list('thing', k => !baked.thing.has(k))); console.log('pictures drawn only by website code:', list('pic', k => !baked.pic.has(k)));
})();
