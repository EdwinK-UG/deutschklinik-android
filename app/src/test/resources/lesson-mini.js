/* A tiny stand-in for grammatik.js, for tests with invented chapters. */
    (function() {
      const CH = {};
      const K = {
        svg: (inner, label) => `<svg viewBox="0 0 520 360" role="img" aria-label="${String(label || '').replace(/"/g, '&quot;')}">${inner}</svg>`,
        grad: () => '<rect width="520" height="360" fill="var(--sky1)"/>',
        sky: () => '<rect width="520" height="360" fill="var(--sky1)"/>',
        room: () => '<rect width="520" height="360" fill="var(--wall)"/>',
        street: () => '<rect width="520" height="360" fill="var(--sky1)"/>',
        clouds: () => '', sun: () => '', shadow: () => '',
        person: () => '', bubble: (x, y, t) => `<text x="${x}" y="${y}">${t}</text>`,
        tag: () => '', notes: () => '', table: () => '', cup: () => '', plate: () => '',
        boxes: () => '', cart: () => '', guitar: () => '', car: () => '', bus: () => '',
        bike: () => '', sign: () => '', stop: () => '', icon: () => '', arrow: () => '',
        dog: () => '', cat: () => '', bird: () => '', tree: () => '', gift: () => '',
        jacket: () => '', apples: () => '', bananas: () => '', oranges: () => ''
      };
      window.__DK_EXPORT = {
        GROUPS: [], READY: {}, A1B1_NO: {}, SOURCE_NO: {}, K, ART: {},
        gNo: n => n, topicNo: n => n
      };
      window.__DK_LESSON_EXERCISES = {};
      window.GRAM = {
        add(c) { CH[c.n] = c; },
        filmVisual() {},
        kit: {
          pick: (arr, n) => arr.slice(0, n),
          figs: () => ({ svg: (inner, l) => K.svg(inner, l) }),
          tile: () => '',
          lab: x => (x.ar ? x.ar + ' ' : '') + x.w,
          extras: () => []
        },
        _test: { CH }
      };
    })();
