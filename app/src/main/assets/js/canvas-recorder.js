/* Lightweight Canvas 2D command recorder for running website JS drawing modules in QuickJS.
 * Supports all 28 methods & 11 properties used by a1/drawing.js, a2/drawing.js, dorf/village.js,
 * a2/opa-hands.js, buehne/detailbilder.js, and unbaked buehne/tiere.js / bilder.js helpers. */
(function () {
  const g = typeof globalThis !== 'undefined' ? globalThis : this;
  g.window = g;
  g.self = g;
  g.__DK_REDUCED = false;
  g.__DK_USE_BAKED_VILLAGE = false;

  g.matchMedia = function (q) {
    return { matches: String(q || '').includes('reduced-motion') ? !!g.__DK_REDUCED : false, addEventListener: function () {}, removeEventListener: function () {} };
  };
  g.performance = g.performance || { now: function () { return Date.now(); } };

  let nextCanvasId = 1;
  let nextGradId = 1;
  const canvases = Object.create(null);

  function fmt(n) {
    if (!Number.isFinite(n)) return '0';
    const r = Math.round(n * 1000) / 1000;
    return String(r);
  }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[\t\r\n]/g, ' ');
  }

  function makeGradient(kind, args) {
    const id = nextGradId++;
    return {
      __gradId: id,
      __kind: kind,
      __args: args,
      __stops: [],
      __emitted: false,
      addColorStop(off, col) { this.__stops.push(off, String(col)); }
    };
  }

  function makeContext(cv) {
    const buf = [];
    const stack = [];
    let state = {
      fillStyle: '#000000',
      strokeStyle: '#000000',
      lineWidth: 1,
      lineCap: 'butt',
      lineJoin: 'miter',
      font: '10px sans-serif',
      textAlign: 'start',
      textBaseline: 'alphabetic',
      globalAlpha: 1,
      mat: null
    };

    function emit(line) {
      buf.push(line);
      cv.__dirty = true;
    }

    function emitStyle(op, v) {
      if (v && typeof v === 'object' && v.__gradId) {
        if (!v.__emitted) {
          v.__emitted = true;
          const a = v.__args.map(fmt).join('\t');
          const st = v.__stops.map((x, i) => (i % 2 === 0 ? fmt(x) : esc(x))).join('\t');
          emit((v.__kind === 'L' ? 'LG' : 'RG') + '\t' + v.__gradId + '\t' + a + (st ? '\t' + st : ''));
        }
        emit(op + '\t@' + v.__gradId);
      } else {
        emit(op + '\t' + esc(v));
      }
    }

    const ctx = {
      canvas: cv,
      get fillStyle() { return state.fillStyle; },
      set fillStyle(v) { state.fillStyle = v; emitStyle('FS', v); },
      get strokeStyle() { return state.strokeStyle; },
      set strokeStyle(v) { state.strokeStyle = v; emitStyle('SS', v); },
      get lineWidth() { return state.lineWidth; },
      set lineWidth(v) { state.lineWidth = Number(v) || 1; emit('LW\t' + fmt(state.lineWidth)); },
      get lineCap() { return state.lineCap; },
      set lineCap(v) { state.lineCap = String(v); emit('LC\t' + state.lineCap); },
      get lineJoin() { return state.lineJoin; },
      set lineJoin(v) { state.lineJoin = String(v); emit('LJ\t' + state.lineJoin); },
      get font() { return state.font; },
      set font(v) { state.font = String(v); emit('FN\t' + esc(state.font)); },
      get textAlign() { return state.textAlign; },
      set textAlign(v) { state.textAlign = String(v); emit('TA\t' + state.textAlign); },
      get textBaseline() { return state.textBaseline; },
      set textBaseline(v) { state.textBaseline = String(v); emit('TB\t' + state.textBaseline); },
      get globalAlpha() { return state.globalAlpha; },
      set globalAlpha(v) { state.globalAlpha = Number(v); emit('GA\t' + fmt(state.globalAlpha)); },

      save() { stack.push(Object.assign({}, state)); emit('S'); },
      restore() { if (stack.length) state = stack.pop(); emit('R'); },
      translate(x, y) { emit('T\t' + fmt(x) + '\t' + fmt(y)); },
      scale(x, y) { emit('K\t' + fmt(x) + '\t' + fmt(y === undefined ? x : y)); },
      rotate(a) { emit('O\t' + fmt(a)); },
      setTransform(a, b, c, d, e, f) {
        const line = (a && typeof a === 'object')
          ? 'M\t' + fmt(a.a) + '\t' + fmt(a.b) + '\t' + fmt(a.c) + '\t' + fmt(a.d) + '\t' + fmt(a.e) + '\t' + fmt(a.f)
          : 'M\t' + fmt(a) + '\t' + fmt(b) + '\t' + fmt(c) + '\t' + fmt(d) + '\t' + fmt(e) + '\t' + fmt(f);
        state.mat = line;
        emit(line);
      },
      beginPath() { emit('BP'); },
      closePath() { emit('CP'); },
      moveTo(x, y) { emit('MV\t' + fmt(x) + '\t' + fmt(y)); },
      lineTo(x, y) { emit('LN\t' + fmt(x) + '\t' + fmt(y)); },
      quadraticCurveTo(cpx, cpy, x, y) { emit('QD\t' + fmt(cpx) + '\t' + fmt(cpy) + '\t' + fmt(x) + '\t' + fmt(y)); },
      bezierCurveTo(cp1x, cp1y, cp2x, cp2y, x, y) {
        emit('BZ\t' + fmt(cp1x) + '\t' + fmt(cp1y) + '\t' + fmt(cp2x) + '\t' + fmt(cp2y) + '\t' + fmt(x) + '\t' + fmt(y));
      },
      arc(x, y, r, sa, ea, ccw) {
        emit('AR\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(r) + '\t' + fmt(sa) + '\t' + fmt(ea) + '\t' + (ccw ? '1' : '0'));
      },
      ellipse(x, y, rx, ry, rot, sa, ea, ccw) {
        emit('EL\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(rx) + '\t' + fmt(ry) + '\t' + fmt(rot || 0) + '\t' + fmt(sa || 0) + '\t' + fmt(ea == null ? Math.PI * 2 : ea) + '\t' + (ccw ? '1' : '0'));
      },
      rect(x, y, w, h) { emit('RC\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(w) + '\t' + fmt(h)); },
      roundRect(x, y, w, h, r) {
        let rr = 0;
        if (Array.isArray(r)) rr = Number(r[0]) || 0;
        else if (r && typeof r === 'object') rr = Number(r.x) || 0;
        else rr = Number(r) || 0;
        emit('RR\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(w) + '\t' + fmt(h) + '\t' + fmt(rr));
      },
      fill(rule) { emit(rule === 'evenodd' ? 'FL\t1' : 'FL'); },
      stroke() { emit('ST'); },
      clip(rule) { emit(rule === 'evenodd' ? 'CL\t1' : 'CL'); },
      fillRect(x, y, w, h) { emit('FR\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(w) + '\t' + fmt(h)); },
      strokeRect(x, y, w, h) { emit('SR\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(w) + '\t' + fmt(h)); },
      clearRect(x, y, w, h) {
        const dpr = (g.__DK_STAGE && g.__DK_STAGE.V && g.__DK_STAGE.V.dpr) ? g.__DK_STAGE.V.dpr : 1;
        if (x <= 0 && y <= 0 && w * dpr >= cv.width - 2 && h * dpr >= cv.height - 2) {
          buf.length = 0;
          for (let i = 0; i < stack.length; i++) buf.push('S');
          if (state.mat) buf.push(state.mat);
        }
        emit('CR\t' + fmt(x) + '\t' + fmt(y) + '\t' + fmt(w) + '\t' + fmt(h));
      },
      fillText(text, x, y, maxW) {
        emit('FT\t' + fmt(x) + '\t' + fmt(y) + '\t' + (maxW == null ? '' : fmt(maxW)) + '\t' + esc(text));
      },
      strokeText(text, x, y, maxW) {
        emit('TX\t' + fmt(x) + '\t' + fmt(y) + '\t' + (maxW == null ? '' : fmt(maxW)) + '\t' + esc(text));
      },
      measureText(text) {
        const m = /([\d.]+)px/.exec(state.font);
        const px = m ? parseFloat(m[1]) : 12;
        return { width: String(text || '').length * px * 0.56 };
      },
      setLineDash(arr) {
        emit('LD' + (Array.isArray(arr) && arr.length ? '\t' + arr.map(fmt).join('\t') : ''));
      },
      createLinearGradient(x0, y0, x1, y1) { return makeGradient('L', [x0, y0, x1, y1]); },
      createRadialGradient(x0, y0, r0, x1, y1, r1) { return makeGradient('R', [x0, y0, r0, x1, y1, r1]); },
      drawImage(img, sx, sy, sw, sh, dx, dy, dw, dh) {
        if (img && img.__id) {
          if (arguments.length >= 9) {
            emit('DI\t' + img.__id + '\t' + img.__ver + '\t' + fmt(dx || 0) + '\t' + fmt(dy || 0) + '\t' + fmt(dw || img.width) + '\t' + fmt(dh || img.height));
          } else {
            const w = sw == null ? img.width : sw;
            const h = sh == null ? img.height : sh;
            emit('DI\t' + img.__id + '\t' + img.__ver + '\t' + fmt(sx || 0) + '\t' + fmt(sy || 0) + '\t' + fmt(w) + '\t' + fmt(h));
          }
        }
      },
      __bakedVillage(layer, camX, camZ, gy, t) {
        emit('BV\t' + layer + '\t' + fmt(camX) + '\t' + fmt(camZ) + '\t' + fmt(gy) + '\t' + fmt(t));
      },
      __flush() {
        const out = buf.join('\n');
        buf.length = 0;
        return out;
      },
      __reset() {
        buf.length = 0;
        stack.length = 0;
        state = { fillStyle: '#000000', strokeStyle: '#000000', lineWidth: 1, lineCap: 'butt', lineJoin: 'miter', font: '10px sans-serif', textAlign: 'start', textBaseline: 'alphabetic', globalAlpha: 1, mat: null };
      }
    };
    return ctx;
  }

  function createCanvas() {
    const id = nextCanvasId++;
    let _w = 300, _h = 150;
    const cv = {
      __id: id,
      __ver: 0,
      __dirty: false,
      __offscreen: true,
      get width() { return _w; },
      set width(v) { _w = Math.max(1, Math.round(Number(v) || 0)); cv.__ver++; cv.__ctx.__reset(); cv.__dirty = true; },
      get height() { return _h; },
      set height(v) { _h = Math.max(1, Math.round(Number(v) || 0)); cv.__ver++; cv.__ctx.__reset(); cv.__dirty = true; },
      getContext() { return cv.__ctx; }
    };
    cv.__ctx = makeContext(cv);
    canvases[id] = cv;
    return cv;
  }

  g.document = {
    createElement(tag) {
      if (String(tag).toLowerCase() === 'canvas') return createCanvas();
      return { style: {}, setAttribute: function () {}, appendChild: function () {} };
    }
  };

  /* Hybrid createVillage shim (exact V/size/setCam/foot/toWorld math from dorf/village.js,
   * delegating background/foreground rendering to Android's native baked dorf WebPs). */
  g.__DK_HYBRID_CREATE_VILLAGE = function (bg, fg) {
    const PLACES = { house: -5.4, bench: -3.4, pen: -7.4, bridge: 1.55, bakery: 7.2, school: 11 };
    const BRIDGE = { x: PLACES.bridge, half: 0.95, rise: 0.16 };
    const V = { W: 1, H: 1, dpr: 1, cam: { x: 0, z: 100 }, gy: 0, hz: 0, cacheKey: '', lambHop: 0 };
    const X = (wx, p = 1) => V.W / 2 + (wx - V.cam.x * p) * V.cam.z;
    const m = (v) => v * V.cam.z;
    const Yd = (d) => d >= 0 ? V.gy + m(d) * 0.55 : V.gy + (V.gy - V.hz) * Math.max(-1, d / 2.6);
    function size(W, H, dpr) {
      V.W = W; V.H = H; V.dpr = dpr; V.cacheKey = '';
      bg.width = Math.round(W * dpr); bg.height = Math.round(H * dpr);
      fg.width = Math.round(W * dpr); fg.height = Math.round(H * dpr);
    }
    function setCam(x, z, ty = 0) {
      V.cam.x = x; V.cam.z = z; V.gy = V.H * 0.8 + ty * z; V.hz = V.gy - m(1.05);
    }
    function draw(t, dt) {
      if (V.lambHop > 0) V.lambHop = Math.max(0, V.lambHop - dt * 2.2);
      const c = bg.getContext('2d'); c.setTransform(1, 0, 0, 1, 0, 0); c.__bakedVillage('back', V.cam.x, V.cam.z, V.gy, t);
      const f = fg.getContext('2d'); f.setTransform(1, 0, 0, 1, 0, 0); f.clearRect(0, 0, fg.width, fg.height); f.__bakedVillage('front', V.cam.x, V.cam.z, V.gy, t);
    }
    function foot(wx, d = 0) {
      let y = Yd(d); const k = d < 0 ? 1 + d * 0.06 : 1;
      if (Math.abs(wx - BRIDGE.x) < BRIDGE.half && d > -0.25 && d < 0.25) y -= m(BRIDGE.rise) * Math.sin(Math.PI * (wx - BRIDGE.x + BRIDGE.half) / (2 * BRIDGE.half));
      return { x: X(wx), y, k };
    }
    return {
      V, size, setCam, draw, foot,
      bleat() { V.lambHop = 1; },
      lambAt: () => ({ x: X(PLACES.pen + 0.1), y: Yd(-0.35) - m(0.5) }),
      toWorld: (sx) => (sx - V.W / 2) / V.cam.z + V.cam.x
    };
  };

  /* Stage driver helpers called from Kotlin JsCanvasEngine */
  const DK_CAST = {
    liv: { id: 'c01', m: 1.3026, g: 2016.6 },
    max: { id: 'c02', m: 1.4584, g: 2019.9 },
    mia: { id: 'c03', m: 1.2909, g: 2016.3 },
    finn: { id: 'c04', m: 1.4139, g: 2019.0 },
    opa: { id: 'a01', m: 1.7595, g: 2024.7 },
    anton: { id: 'a02', m: 2.1286, g: 2028.8 },
    lena: { id: 'a03', m: 1.9725, g: 2027.2 },
    huber: { id: 'a04', m: 1.7248, g: 2024.3 },
    berger: { id: 'a05', m: 2.204, g: 2029.4 },
    adler: { id: 'a06', m: 1.9531, g: 2027.0 }
  };
  g.__szene = { A: {} };
  g.__DK_BG = null;
  g.__DK_FG = null;
  g.__DK_STAGE = null;

  function parseInset(clip) {
    if (!clip || typeof clip !== 'string') return null;
    const m = /inset\(([^)]+)\)/.exec(clip);
    if (!m) return null;
    const nums = m[1].trim().split(/\s+/).map((x) => parseFloat(x) || 0);
    if (nums.length === 1) return [nums[0], nums[0], nums[0], nums[0]];
    if (nums.length === 2) return [nums[0], nums[1], nums[0], nums[1]];
    if (nums.length === 3) return [nums[0], nums[1], nums[2], nums[1]];
    return nums.slice(0, 4);
  }

  g.__DK_INIT_CANVASES = function (W, H, dpr) {
    g.__DK_BG = createCanvas(); g.__DK_BG.__offscreen = false;
    g.__DK_FG = createCanvas(); g.__DK_FG.__offscreen = false;
    g.__DK_BG.width = Math.round(W * dpr); g.__DK_BG.height = Math.round(H * dpr);
    g.__DK_FG.width = Math.round(W * dpr); g.__DK_FG.height = Math.round(H * dpr);
  };

  g.__DK_COLLECT_FRAME = function (layouts, holdOpa) {
    const offscreens = [];
    for (const k of Object.keys(canvases)) {
      const cv = canvases[k];
      if (cv.__offscreen && cv.__dirty) {
        offscreens.push({ id: cv.__id, ver: cv.__ver, w: cv.width, h: cv.height, ops: cv.__ctx.__flush() });
        cv.__dirty = false;
      }
    }
    const bg = g.__DK_BG ? g.__DK_BG.__ctx.__flush() : '';
    const fg = g.__DK_FG ? g.__DK_FG.__ctx.__flush() : '';
    const out = { bg, fg, offscreens };
    if (layouts) out.layouts = layouts;
    if (holdOpa) out.holdOpa = true;
    return JSON.stringify(out);
  };

  g.__DK_STEP_STAGE = function (camX, camZ, ty, t, dt, stateJson, actorsJson) {
    const st = g.__DK_STAGE;
    if (!st) return '{"bg":"","fg":"","offscreens":[]}';
    if (stateJson) {
      const patch = JSON.parse(stateJson);
      for (const k of Object.keys(patch)) st.V[k] = patch[k];
    }
    let actorList = null;
    if (actorsJson) {
      actorList = JSON.parse(actorsJson);
      const map = {};
      for (const a of actorList) {
        const c = DK_CAST[a.key] || { id: 'a01', m: 1.8, g: 2024 };
        map[a.key] = { key: a.key, x: a.x || 0, d: a.d || 0, left: !!a.left, show: !!a.show, clean: a.clean !== false, C: c };
      }
      g.__szene.A = map;
    }
    st.setCam(camX, camZ, ty);
    st.draw(t, dt);
    let layouts = null;
    if (actorList && (typeof st.actorLayout === 'function' || typeof st.showActor === 'function')) {
      layouts = {};
      for (const a of actorList) {
        const obj = g.__szene.A[a.key];
        const vis = typeof st.showActor === 'function' ? !!st.showActor(obj) : true;
        const lay = typeof st.actorLayout === 'function' ? st.actorLayout(obj) : null;
        if (lay || !vis) {
          layouts[a.key] = {
            visible: vis,
            x: lay ? lay.x : 0,
            y: lay ? lay.y : 0,
            w: lay ? lay.w : 0,
            h: lay ? lay.h : 0,
            hasBox: !!lay,
            clip: lay ? parseInset(lay.clip) : null,
            body: lay && lay.body ? [lay.body.x, lay.body.y, lay.body.w, lay.body.h] : null
          };
        }
      }
    }
    return g.__DK_COLLECT_FRAME(layouts, Boolean(st.V && st.V.holdOpa));
  };

  g.__DK_DRAW_DETAIL = function (kind, lineId, p, words, textsJson) {
    if (typeof paint !== 'function') return '';
    const cv = createCanvas(); cv.__offscreen = false; cv.width = 1080; cv.height = 324;
    const c = cv.getContext('2d');
    c.save(); c.setTransform(3, 0, 0, 3, 0, 0); c.clearRect(0, 0, 360, 108);
    const ok = paint(c, kind, lineId, p, words, textsJson ? JSON.parse(textsJson) : []);
    c.restore();
    delete canvases[cv.__id];
    return ok ? c.__flush() : '';
  };

  g.__DK_DRAW_BILD = function (name, t) {
    if (typeof BILDER === 'undefined' || !BILDER[name]) return '';
    const cv = createCanvas(); cv.__offscreen = false; cv.width = 320; cv.height = 200;
    const c = cv.getContext('2d');
    c.save(); c.setTransform(2, 0, 0, 2, 0, 0); c.clearRect(0, 0, 160, 100);
    BILDER[name](c, t || 0);
    c.restore();
    delete canvases[cv.__id];
    return c.__flush();
  };

  g.__DK_DRAW_ICON = function (name) {
    if (typeof ICONS === 'undefined' || !ICONS[name]) return '';
    const cv = createCanvas(); cv.__offscreen = false; cv.width = 56; cv.height = 56;
    const c = cv.getContext('2d');
    c.save(); c.setTransform(2, 0, 0, 2, 0, 0); c.clearRect(0, 0, 28, 28);
    ICONS[name](c);
    c.restore();
    delete canvases[cv.__id];
    return c.__flush();
  };

  g.__DK_DRAW_THING = function (kind, s) {
    if (typeof THINGS === 'undefined' || !THINGS[kind]) return '';
    const cv = createCanvas(); cv.__offscreen = false; cv.width = 512; cv.height = 512;
    const c = cv.getContext('2d');
    c.save(); c.scale(s || 100, s || 100);
    THINGS[kind](c);
    c.restore();
    delete canvases[cv.__id];
    return c.__flush();
  };

  g.__DK_DRAW_ANIMATED = function (propJson, z, age, reduced) {
    if (typeof drawAnimated !== 'function') return '';
    const cv = createCanvas(); cv.__offscreen = false; cv.width = 512; cv.height = 512;
    const c = cv.getContext('2d');
    const p = JSON.parse(propJson);
    const stock = (ctx, kind, sc) => {
      if (typeof THINGS !== 'undefined' && THINGS[kind]) {
        ctx.save(); ctx.scale(sc, sc); THINGS[kind](ctx); ctx.restore();
      }
    };
    drawAnimated(c, p, z || 100, age || 0, stock, !!reduced);
    delete canvases[cv.__id];
    return c.__flush();
  };
})();
