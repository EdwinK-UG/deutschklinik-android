#!/usr/bin/env node
// Expected results for the dictionary tests, computed by the website's own code (read with git, never changed).
//   node tools/dictionary-parity.cjs            invented entries -> core/src/test/resources/dictionary-parity.json
//   node tools/dictionary-parity.cjs real OUT   one short hash per real entry -> OUT (outside the repository)
const { execFileSync } = require('node:child_process'), fs = require('node:fs'), path = require('node:path'), zlib = require('node:zlib'), crypto = require('node:crypto');
const SITE = process.env.DK_SITE || '/Users/edwin/woerterbuch';
const git = f => execFileSync('git', ['-C', SITE, 'show', (process.env.DK_REF || 'origin/main') + ':' + f], { maxBuffer: 1 << 28 });
const html = git('index.html').toString();
eval(git('js/dictionary-english.js').toString());
const cut = (from, to) => { const a = html.indexOf(from), b = html.indexOf(to, a); if (a < 0 || b < 0) throw Error('missing ' + from); return html.slice(a, b); };
const site = new Function(cut('const fold=s=>', '\n') + '\n' + cut('function gloss(e){', '/* line icons') + '\n' + cut('const plainW=w=>', '\n') + '\nlet E=[];' + cut('function wordOfDay(){', '\n}\n') + '\n}' +
  '\nreturn {fold,gloss,plainW,day(pool,y,m,d){E=pool;const R=Date;globalThis.Date=class{getFullYear(){return y}getMonth(){return m}getDate(){return d}};try{return wordOfDay()}finally{globalThis.Date=R}}}')();
// The site's short gloss leaves entities undecoded and then shows "&amp;"; the app shows "&".
const NAMED = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ' };
const decode = t => t.replace(/&(#x[0-9a-f]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);/gi, (_, k) => k[0] !== '#' ? NAMED[k.toLowerCase()]
  : String.fromCodePoint(/^#x/i.test(k) ? parseInt(k.slice(2), 16) : +k.slice(1))).replace(/\s+/g, ' ').trim();
const of = async (w, df) => ({ source: DictionaryEnglish.source(w, df).map(({ key, text }) => [key, text]), gloss: decode(site.gloss({ df })), fold: site.fold(w), plain: site.plainW(w), print: await DictionaryEnglish.fingerprint(w, df) });
const CORE = '<span class="core" title="x">★</span> ', ex = (t, src) => `<small>|</small> <i class="g">${t}</i> ` + (src ? `<a class="exsrc" href="https://example.org/a?b=1&amp;c=2" target="_blank" rel="noopener">— ${src}</a> ` : '');
const INVENTED = [
  ['Blaubank¹', CORE + '<b>Blaubank</b> [ˈblaʊbaŋk] <i class="g">die</i>; <small>(-, Blaubänke)</small> <span class="sn">1</span> eine Bank &amp; ein Stuhl in Blau ' + ex('Wir sitzen auf der Blaubank.') + ex('Die Blaubank ist neu.', 'Erfundene Zeitung, 2031') + ex('Noch eine Blaubank!') + '<span class="kb">K</span> <b>Blaubank</b>kissen <span class="sn">2</span> <small>veraltet</small> ein Geschäft <span class="ib">i</span> Nur im Süden üblich. • hierzu <b>blaubankig</b> <i class="g">Adj</i> <span class="sq"></span> <small>ID</small> <b>auf der Blaubank sitzen</b> nichts tun; <b>die Blaubank drücken</b> warten'],
  ['quorfen', '<b>quorfen</b>; <i class="g">quorfte, hat gequorft</i> (jemanden (oder etwas) quorfen) ein erfundenes Wort sagen | <i class="g">Er quorft gern.</i> | <i class="g">Quorfst du?</i>'],
  ['Zimtel', '<b>Zimtel</b> abgeleitet von <a href="#/w/Zimt">Zimt</a>'],
  ['-lich²', '<b>-lich</b> <span class="sn">1</span>  <span class="sn">2</span> so ähnlich wie &quot;x&quot; &#228; &#x1F600; &nbsp; fertig'],
  ['Übergrößenträger', '<b>Übergrößenträger</b> [y] ' + 'Ein sehr langer erfundener Satz über Kleidung '.repeat(6) + '¶'],
  ['leer', ''], ['Anführung', '<b>Anführung</b> "gerade" \\ und\tTab\nZeile, siehe zu 3: • zu <b>(1)</b> weiter'],
];
(async () => {
  if (process.argv[2] === 'real') {
    const j = JSON.parse(zlib.gunzipSync(git('core.bin'))), rows = JSON.parse(zlib.gunzipSync(git('defs.bin'))), out = [];
    for (let i = 0; i < rows.length; i++) { const r = await of(j.e[i][0], rows[i][0]); out.push(crypto.createHash('md5').update([r.print, r.gloss, r.fold, r.plain, ...r.source.flat()].join('\u0001')).digest('hex').slice(0, 12)); }
    fs.writeFileSync(process.argv[3], out.join('\n')); console.log(out.length + ' entries');
    return;
  }
  const entries = []; for (const [w, df] of INVENTED) entries.push({ word: w, html: df, ...(await of(w, df)) });
  const pool = Array.from({ length: 997 }, (_, i) => ({ i, w: 'w' + i, st: 1, ps: 'n' }));
  const days = [[2026, 11, 24], [2026, 0, 1], [2027, 1, 28], [2030, 6, 15], [2024, 1, 29]].map(d => [...d, site.day(pool, ...d).i]);
  fs.writeFileSync(path.join(__dirname, '../core/src/test/resources/dictionary-parity.json'), JSON.stringify({ entries, pool: 997, days }, null, 1) + '\n');
  console.log(entries.length + ' invented entries, ' + days.length + ' days');
})();
