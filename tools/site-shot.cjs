#!/usr/bin/env node
// Pictures of the live website for the side-by-side comparison, in a temporary headless Chrome of its own.
//   node tools/site-shot.cjs OUTDIR WIDTHxHEIGHT [dark] 'name|#/route|js to run first|waitMs' …
// Signed out, reads only. JS runs after the page has loaded; "scroll:N" scrolls to N px instead.
const { spawn } = require('node:child_process'), fs = require('node:fs'), os = require('node:os'), path = require('node:path');
const [out, size, ...rest] = process.argv.slice(2), dark = rest[0] === 'dark' && rest.shift();
const [W, H] = size.split('x').map(Number), sleep = ms => new Promise(r => setTimeout(r, ms));
(async () => {
  fs.mkdirSync(out, { recursive: true });
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'dk-shot-'));
  const chrome = spawn('/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + dir, '--no-first-run', '--mute-audio', '--disable-extensions', 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
  try {
    const port = await new Promise((ok, no) => { let s = ''; chrome.stderr.on('data', d => { s += d; const m = /ws:\/\/127\.0\.0\.1:(\d+)/.exec(s); if (m) ok(m[1]); }); setTimeout(() => no(new Error('Chrome did not start')), 15000); });
    const page = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t => t.type === 'page');
    const ws = new WebSocket(page.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r);
    let id = 0; const wait = new Map(); ws.onmessage = e => { const m = JSON.parse(e.data); if (wait.has(m.id)) { wait.get(m.id)(m); wait.delete(m.id); } };
    const send = (method, params = {}) => new Promise(r => { wait.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
    const js = async t => { const r = await send('Runtime.evaluate', { expression: t, awaitPromise: true, returnByValue: true }); if (r.result?.exceptionDetails) console.error(r.result.exceptionDetails.exception?.description?.slice(0, 300)); return r.result?.result?.value; };
    await send('Page.enable');
    await send('Emulation.setDeviceMetricsOverride', { width: W, height: H, deviceScaleFactor: 2, mobile: W < 700 });
    await send('Emulation.setEmulatedMedia', { features: [{ name: 'prefers-color-scheme', value: dark ? 'dark' : 'light' }] });
    let first = true;
    for (const spec of rest) {
      const [name, route, code, ms] = spec.split('|');
      if (route) { if (first) { await send('Page.navigate', { url: 'https://deutschklinik.com/' + route }); await sleep(2500); first = false; } else { await js(`location.hash=${JSON.stringify(route)}`); await sleep(900); } }
      if (code) await (code.startsWith('scroll:') ? js(`scrollTo({top:${+code.slice(7)},behavior:'instant'})`) : js(`(async()=>{${code}})()`).then(v => v !== undefined && console.log(name, JSON.stringify(v).slice(0, 4000))));
      await sleep(+ms || 350);
      const s = await send('Page.captureScreenshot', { format: 'png' });
      fs.writeFileSync(path.join(out, name + '.png'), Buffer.from(s.result.data, 'base64'));
    }
    ws.close();
  } finally { chrome.kill(); await sleep(400); fs.rmSync(dir, { recursive: true, force: true, maxRetries: 3 }); }
})().then(() => process.exit(0), e => { console.error(e.message); process.exit(1); });
