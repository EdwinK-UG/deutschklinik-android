/* Saves the website's own small drawings (SiteDesign.art and welcomeArt) as SVG assets for the app.
   Reads the committed website files only: node tools/export-site-art.cjs <path to the website checkout> */
const { execFileSync } = require('node:child_process');
const fs = require('node:fs'), path = require('node:path'), vm = require('node:vm');
const site = process.argv[2];
if (!site) { console.error('usage: node tools/export-site-art.cjs <website checkout>'); process.exit(1); }
const show = f => execFileSync('git', ['-C', site, 'show', 'HEAD:' + f], { encoding: 'utf8', maxBuffer: 64e6 });
const out = path.join(__dirname, '..', 'app', 'src', 'main', 'assets', 'art');
fs.mkdirSync(out, { recursive: true });

const design = show('js/site-design.js');
const start = design.indexOf('let serial'), end = design.indexOf('globalThis.SiteDesign');
const kinds = [...design.slice(start, end).matchAll(/^ {6}([a-z]+):`/gm)].map(m => m[1]);
const ctx = vm.createContext({});
vm.runInContext(design.slice(start, end) + ';globalThis.art=art;', ctx);
for (const k of kinds) fs.writeFileSync(path.join(out, k + '.svg'), vm.runInContext(`art(${JSON.stringify(k)}, ${JSON.stringify(k)})`, ctx));

const konto = show('konto.js');
const a = konto.indexOf('function welcomeArt(scene)');
const b = konto.indexOf('\n}\n', a) + 3;
vm.runInContext(konto.slice(a, b) + ';globalThis.welcomeArt=welcomeArt;', ctx);
for (const k of ['learn', 'class']) fs.writeFileSync(path.join(out, 'welcome-' + k + '.svg'), vm.runInContext(`welcomeArt('${k}')`, ctx));
console.log(fs.readdirSync(out).map(f => f + ' ' + fs.statSync(path.join(out, f)).size).join('\n'));
