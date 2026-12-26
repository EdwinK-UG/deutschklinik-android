/* Turns a loaded chapter into plain JSON for the app (same shapes as the iPhone app). */
    // Like grammatik.js, a picture that cannot be drawn (unknown kind, bad diagram) is an error of the
    // lesson: it is thrown, so the chapter fails to open with that message instead of a silent gap.
    window.__DK_DRAW_SCENE = function(scene) {
      if (!scene) return null;
      if (!window.GRAM_ART || !window.__DK_EXPORT || !window.__DK_EXPORT.K) throw new Error('Grammar illustrations are not loaded');
      return window.GRAM_ART.draw(window.__DK_EXPORT.K, scene);
    };
    // Explanation texts of a translated view (js/lesson-help.js) arrive wrapped in U+E000 … U+E001.
    // Rich fields keep the markers (GrammarRichText shows them without dictionary taps); plain fields drop them.
    window.__DK_P = function(s) { return String(s == null ? "" : s).replace(/[\uE000\uE001]/g, ""); };
    window.__DK_R = function(s) { return String(s == null ? "" : s); };
    window.__DK_UI = function(lang, s) { return window.LessonHelp ? window.LessonHelp.ui(lang, s) : s; };
    window.__DK_HELP_INFO = function() {
      const HL = window.LessonHelp;
      if (!HL) return "null";
      return JSON.stringify({ langs: HL.LANGS, names: HL.NAMES, ui: HL.UI });
    };
    // The notes of grammatik.js freeCheck() that need no network: full stop, the chapter's verbs (same RegExp),
    // and the lesson's own x.checks functions.
    window.__DK_FREE_NOTES = function(n, exId, t, lang) {
      const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
      const c = CH[n];
      const x = c && Array.isArray(c.exercises) ? c.exercises.find(e => e.id === exId) : null;
      if (!x) return "null";
      const notes = [], low = t.toLowerCase();
      if (!/[.!?]$/.test(t)) notes.push(['h', window.__DK_UI(lang, 'Am Satzende fehlt ein Punkt.')]);
      if (x.verbs && !x.verbs.some(v => new RegExp('\\b(?:\\w+)?' + v, 'i').test(low))) notes.push(['h', x.needMsg || window.__DK_UI(lang, 'Benutze ein passendes Verb aus diesem Kapitel.')]);
      for (const fn of x.checks || []) { const r = fn(t); if (r) notes.push([String(r[0]), String(r[1])]); }
      return JSON.stringify(notes);
    };
    window.__DK_HAS_CHAPTER = function(n) {
      const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
      return !!CH[n];
    };
    // Corrections from cue "k<n>-lesson|fix|-" (`fixLesson` in grammatik.js:1345-1353).
    window.__DK_APPLY_FIX = function(n, fixJson) {
      try {
        const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
        const c = CH[n];
        if (!c || !fixJson) return false;
        const fix = JSON.parse(fixJson);
        if (!fix || typeof fix !== 'object') return false;
        const ex = window.__DK_EXPORT || {};
        if (typeof ex.fixLesson === 'function') { ex.fixLesson(c, fix); return true; }
        const texts = new Map(fix.text || []), wrong = new Set(fix.wrong || []);
        (function walk(o) {
          for (const k of Object.keys(o)) {
            const v = o[k];
            if (typeof v === 'string') { if (texts.has(v)) o[k] = texts.get(v); }
            else if (v && typeof v === 'object') walk(v);
          }
          if (!Array.isArray(o.ok)) return;
          const out = o.ok.filter(a => wrong.has(a));
          if (!out.length || out.length === o.ok.length) return;
          o.ok = o.ok.filter(a => !wrong.has(a));
          if (Array.isArray(o.bad)) o.bad = [...out, ...o.bad.filter(a => !wrong.has(a))];
        })(c);
        return true;
      } catch (e) {
        return false;
      }
    };

    window.__DK_EXPORT_CATALOG = function() {
      const ex = window.__DK_EXPORT || {};
      const groups = (ex.GROUPS || []).map(g => ({
        title: g.t || "",
        icon: g.ic || "book-open",
        hue: Number(g.h || 210),
        vocab: !!g.vocab,
        ref: !!g.ref,
        soon: !!g.soon,
        open: !!g.open,
        lv: g.lv || null,
        chapters: (g.ch || []).map(c => {
          const n = Number(c[0]);
          const isVocab = !!g.vocab;
          const isRef = !!g.ref;
          const displayNo = isVocab ? String(ex.topicNo ? ex.topicNo(n) : n)
            : isRef ? "Liste"
            : String(ex.gNo ? ex.gNo(n) : n);
          return {
            n,
            displayNo,
            title: String(c[1] || ""),
            kicker: String(c[2] || ""),
            level: String(c[3] || ""),
            ready: !!(ex.READY && ex.READY[n]),
            vocab: isVocab,
            ref: isRef,
            groupTitle: String(g.t || ""),
            edition: String(typeof ex.englishFilm === 'function' ? ex.englishFilm({ n, level: String(c[3] || ""), vocab: isVocab }) : "")
          };
        })
      }));
      const rawEx = window.__DK_LESSON_EXERCISES || {};
      const exercisesByChapter = {};
      for (const key of Object.keys(rawEx)) {
        exercisesByChapter[key] = (rawEx[key] || []).map(row => ({
          id: String(row[0] || ""),
          title: String(row[1] || ""),
          isMore: !!(Number(row[2] || 0) & 1),
          isGraded: !(Number(row[2] || 0) & 2)
        }));
      }
      let coverSVG = null;
      let vcoverSVG = null;
      try { if (ex.ART && typeof ex.ART.cover === 'function') coverSVG = ex.ART.cover(); } catch (e) {}
      try { if (ex.ART && typeof ex.ART.vcover === 'function') vcoverSVG = ex.ART.vcover(); } catch (e) {}
      // WERKSTATT: which chapters open a film or another scene, and what their card says
      const meta = { inline: 1, audio: 1, hero: 1, btn: 1, card: 1, langs: 1, exercises: 1, vrm: 1, fix: 1, opening: 1, extra: 1 }, films = {};
      for (const n of Object.keys(ex.WERKSTATT || {})) {
        const w = ex.WERKSTATT[n] || {}, card = w.card || [], btn = w.btn || [];
        films[n] = {
          scenes: Object.keys(w).filter(k => !meta[k] && Array.isArray(w[k])).map(k => ({ id: k, url: String(w[k][0] || ""), title: String(w[k][1] || "") })),
          main: String(btn[0] || ""), icon: String(btn[1] || ""), button: String(btn[2] || ""),
          title: String(card[0] || ""), text: String(card[1] || ""),
          actions: (card[2] || []).map(a => ({ id: String(a[0] || ""), label: String(a[1] || ""), icon: String(a[2] || "") })),
          hero: !!w.hero, inline: !!w.inline, audio: !!w.audio, langs: Array.isArray(w.langs) ? w.langs.map(String) : null,
          fix: !!w.fix,
          opening: w.opening && typeof w.opening === 'object' ? {
            poster: String(w.opening.poster || ""),
            title: String(w.opening.title || ""),
            text: String(w.opening.text || ""),
            seconds: Number(w.opening.seconds || 0),
            next: w.opening.next ? String(w.opening.next) : null,
            nextText: w.opening.nextText ? String(w.opening.nextText) : null
          } : null,
          extra: Array.isArray(w.extra) ? { id: String(w.extra[0] || ""), icon: String(w.extra[1] || ""), label: String(w.extra[2] || "") } : null
        };
      }
      const speakChapters = Object.keys(ex.SPEAK || {}).map(Number);
      return JSON.stringify({ groups, exercisesByChapter, coverSVG, vcoverSVG, films, speakChapters });
    };

    window.__DK_SERIALIZE_BLOCK = function(b) {
      if (!b || typeof b !== 'object') return null;
      const K = window.__DK_EXPORT ? window.__DK_EXPORT.K : null;
      const out = { type: String(b.type || "") };
      if (b.scene) out.conceptSceneSVG = window.__DK_DRAW_SCENE(b.scene);
      const P = window.__DK_P, R = window.__DK_R;
      if (b.title != null) out.title = P(b.title);
      if (b.intro != null) out.intro = R(b.intro);
      if (b.foot != null) out.foot = R(b.foot);
      if (b.note != null) out.note = R(b.note);
      if (b.text != null) out.text = R(b.text);
      if (b.pattern != null) out.pattern = P(b.pattern);
      if (b.label === false) out.hasRowLabels = false;
      if (Array.isArray(b.head)) out.head = b.head.map(P);
      if (Array.isArray(b.hl)) out.hl = b.hl.map(Number);
      if (Array.isArray(b.rows)) {
        out.rows = b.rows.map(r => Array.isArray(r) ? r.map(cell => Array.isArray(cell) ? cell.map(P) : R(cell == null ? "" : cell)) : []);
      }
      if (Array.isArray(b.lines)) {
        out.lines = b.lines.map(l => [String(l[0] || ""), String(l[1] || "")]);
      }
      if (b.sets && typeof b.sets === 'object') {
        out.sets = Object.keys(b.sets).map(k => ({
          name: k,
          rows: (b.sets[k] || []).map(r => (r || []).map(String))
        }));
      }
      if (b.verbs && typeof b.verbs === 'object') {
        out.verbs = Object.keys(b.verbs).map(k => {
          const v = b.verbs[k];
          return {
            infinitive: k,
            forms: Array.isArray(v) ? v.map(String) : (v.f || []).map(String),
            note: Array.isArray(v) ? null : (v.n ? String(v.n) : null)
          };
        });
      }
      if (b.type === 'machine') {
        out.start = String(b.start || "");
        out.end = String(b.end || "");
        out.datForms = Array.isArray(b.d) ? b.d.map(String) : ["", ""];
        out.akkForms = Array.isArray(b.a) ? b.a.map(String) : ["", ""];
        out.rules = b.rules || {};
      }
      if (b.type === 'html') {
        out.rawHTML = typeof b.html === 'function' ? String(b.html(K) || "") : String(b.html || "");
      }
      if (Array.isArray(b.items)) {
        if (b.type === 'scenes') {
          out.sceneItems = b.items.map(it => ({
            title: P(it.title || ""),
            example: String(it.example || ""),
            explain: it.explain ? R(it.explain) : null,
            svg: window.__DK_DRAW_SCENE(it.scene) || ""
          }));
        } else if (b.type === 'verbs') {
          out.verbItems = b.items.map(it => [String(it[0] || ""), String(it[1] || "")]);
        } else if (b.type === 'q3') {
          out.q3Items = b.items.map(it => ({
            k: String(it.k || "n"),
            icon: it.icon ? String(it.icon) : null,
            q: P(it.q || ""),
            c: P(it.c || ""),
            t: P(it.t || ""),
            ex: String(it.ex || "")
          }));
        } else if (b.type === 'cards') {
          out.cardItems = b.items.map(it => ({
            k: String(it.k || "ac"),
            icon: it.icon ? String(it.icon) : null,
            t: P(it.t || ""),
            s: it.s ? P(it.s) : null,
            p: it.p ? R(it.p) : null,
            ex: it.ex ? String(it.ex) : null,
            ws: Array.isArray(it.ws) ? it.ws.map(String) : []
          }));
        }
      }
      return out;
    };

    // The picture of a word: a drawing, or an icon on the article's colour (`VKIT.tile`) as "icon:name:der".
    const picOf = (c, w) => {
      window.ic = n => '<i data-lucide="' + n + '"></i>';
      try {
        const p = String(c.pic(w) || ""); if (p.includes("<svg")) return p;
        const m = /vk-ico (\w+)"[^>]*><i data-lucide="([\w-]+)"/.exec(p); return m ? "icon:" + m[2] + ":" + m[1] : null;
      } catch (e) { return null; } finally { delete window.ic; }
    };

    // c: the chapter, for `{p:word}` item pictures (`cur.pic(word)` in itemHTML, grammatik.js).
    window.__DK_SERIALIZE_EX_ITEMS = function(type, items, c) {
      return (items || []).map(it => {
        if (typeof it === 'string') {
          const o = { str: it };
          if ((type === 'choice' || type === 'fill') && c && typeof c.pic === 'function') {
            const m = /^\{p:([^|}]+)[^}]*\}/.exec(it);
            if (m) { const pic = picOf(c, m[1]); if (pic) o.picSVG = pic; }
          }
          return o;
        }
        const obj = {};
        if (it && typeof it === 'object') {
          if (it.scene) obj.sceneSVG = window.__DK_DRAW_SCENE(it.scene);
          if (it.q != null) obj.q = String(it.q);
          if (it.pre != null) obj.pre = String(it.pre);
          if (it.end != null) obj.end = String(it.end);
          if (it.start != null) obj.start = String(it.start);
          if (it.long != null) obj.long = !!it.long;
          if (it.rows != null) obj.rows = Number(it.rows);
          if (it.l != null) obj.l = String(it.l);
          if (it.r != null) obj.r = String(it.r);
          if (it.ph != null) obj.ph = String(it.ph);
          if (Array.isArray(it.ok)) obj.ok = it.ok.map(String);
          if (Array.isArray(it.tiles)) obj.tiles = it.tiles.map(String);
          if (Array.isArray(it.options)) obj.options = it.options.map(String);
        }
        return obj;
      });
    };

    // grammatik.js render(): every rendering runs each exercise's gen() again (keepItems only for a German copy of
    // the chapter on screen). With a help map, v = LessonHelp.view(c, map) supplies the explanation texts and the
    // exercises' titles, instructions and context blocks; items, answers and grading always come from c.
    window.__DK_SERIALIZE_CHAPTER = function(n, map, keepItems) {
      const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
      const c = CH[n];
      if (!c) return "null";
      const ex = window.__DK_EXPORT || {};
      const K = ex.K;
      const P = window.__DK_P, R = window.__DK_R;
      const HL = window.LessonHelp;
      const eligible = !!(HL && HL.eligible(c));
      const v = eligible && map ? HL.view(c, map) : c;
      let heroSVG = null;
      if (typeof c.art === 'function') heroSVG = c.art(K);
      else if (c.scene) heroSVG = window.__DK_DRAW_SCENE(c.scene);
      else if (typeof c.art === 'string' && ex.ART && typeof ex.ART[c.art] === 'function') heroSVG = ex.ART[c.art]();

      if (!keepItems) for (const x of c.exercises || []) if (typeof x.gen === 'function') x.items = x.gen();
      if (!keepItems && c.speak && typeof c.speak.gen === 'function') c.speak.items = c.speak.gen();

      const vex = v.exercises || [];
      const exercises = (c.exercises || []).map((x, i) => {
        const t = vex[i] || x;
        const items = x.items || [];
        return {
          id: String(x.id || ""),
          type: String(x.type || "fill"),
          title: P(t.title || ""),
          instr: R(t.instr || ""),
          // `see: [n]`: lessons to look at first (grammatik.js seeHTML); label "71 · Relativsätze mit dessen und deren"
          see: (Array.isArray(x.see) ? x.see : []).map(Number).map(sn => {
            let t = "";
            for (const g of (ex.GROUPS || [])) for (const cc of (g.ch || [])) if (Number(cc[0]) === sn) t = String(cc[1] || "");
            return t ? { n: sn, label: String(ex.gNo ? ex.gNo(sn) : sn) + " · " + t } : null;
          }).filter(Boolean),
          isGraded: x.graded !== false,
          isMore: !!x.more,
          perGap: !!x.perGap,
          commas: !!x.commas,
          apostrophe: !!x.apostrophe,
          strictCase: !!x.strictCase,
          hasGenerator: typeof x.gen === 'function',
          flow: !!x.flow,
          cols: !!x.cols,
          grid: !!x.grid,
          bank: Array.isArray(x.bank) ? x.bank.map(String) : null,
          bankDone: !!x.bankDone,
          frame: x.frame ? String(x.frame) : null,
          subject: x.subject ? String(x.subject) : null,
          before: t.before ? window.__DK_SERIALIZE_BLOCK(t.before) : null,
          moreTip: x.moreTip ? String(x.moreTip) : null,
          freeVerbs: Array.isArray(x.verbs) ? x.verbs.map(String) : null,
          freeNeedMsg: x.needMsg ? String(x.needMsg) : null,
          noLT: !!x.noLT,
          items: window.__DK_SERIALIZE_EX_ITEMS(x.type, items, c)
        };
      });

      let speak = null;
      if (c.speak && typeof c.speak === 'object') {
        const vs = v.speak || c.speak;
        const sitems = c.speak.items || [];
        speak = {
          title: P(vs.title || "Sprechen"),
          intro: P(vs.intro || ""),
          altLabel: c.speak.altLabel ? String(c.speak.altLabel) : null,
          items: (sitems || []).map(it => {
            const rawCue = it.cue || [['n', 'user-round', it.who || ''], ['arr'], ['d', 'hand-heart', it.whom || ''], ['a', it.icon || '', it.what || '']];
            return {
              cues: rawCue.map(p => ({ kind: String(p[0] || ''), icon: p[1] ? String(p[1]) : null, text: p[2] != null ? String(p[2]) : null })),
              say: String(it.say || ""),
              alt: (it.pron || it.alt) ? String(it.pron || it.alt) : null,
              altLabel: it.altLabel ? String(it.altLabel) : null
            };
          })
        };
      }

      const lemmas = {};
      if (c.lemmas && typeof c.lemmas === 'object') {
        for (const k of Object.keys(c.lemmas)) {
          const lv = c.lemmas[k];
          lemmas[k] = Array.isArray(lv) ? lv.map(String) : [String(lv)];
        }
      }

      const displayNo = ex.gNo ? String(ex.gNo(c.n)) : String(c.n);
      return JSON.stringify({
        n: Number(c.n),
        displayNo,
        level: String(c.level || "A1"),
        group: P(v.group || ""),
        title: P(c.title || ""),
        helpTitle: v.title !== c.title ? P(v.title || "") : null,
        helpEligible: eligible,
        helpApplied: v !== c,
        kicker: String(c.kicker || ""),
        intro: R(v.intro || ""),
        hero: String(c.hero || ""),
        isVocab: !!c.vocab,
        isRef: String(c.level || "") === "Liste",
        exercisePaging: !!c.exercisePaging,
        lemmas,
        heroSVG,
        understand: (v.understand || []).map(window.__DK_SERIALIZE_BLOCK).filter(Boolean),
        examples: (c.examples || []).map(String),
        exercises,
        speak,
        hasWatch: !!(typeof ex.hasWatch === 'function' && ex.hasWatch(c)),
        watchIsFilm: !!c.film,
        hasEarlierWatch: !!(typeof ex.hasEarlierWatch === 'function' && ex.hasEarlierWatch(c))
      });
    };

    window.__DK_SERIALIZE_VOCAB_CHAPTER = function(n) {
      const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
      const c = CH[n];
      if (!c) return "null";
      const ex = window.__DK_EXPORT || {};
      const K = ex.K;
      const topicNo = ex.topicNo ? ex.topicNo(c.n) : (c.n > 260 ? c.n - 260 : c.n > 240 ? c.n - 240 : c.n > 220 ? c.n - 220 : c.n - 200);

      if (c.vocabularyVersion === 2) {
        let heroSVG = null;
        try { if (window.C1_ART && typeof window.C1_ART.hero === 'function') heroSVG = window.C1_ART.hero(c.n - 260); } catch (e) {}
        const source = q => q ? { title: String(q.title || ""), author: q.author ? String(q.author) : null, url: q.url ? String(q.url) : null, license: q.license ? String(q.license) : null,
          translationUrl: q.translationUrl ? String(q.translationUrl) : null, translationAuthor: q.translationAuthor ? String(q.translationAuthor) : null, original: q.original ? String(q.original) : null } : null;
        const label = e => window.C1_VOCAB ? window.C1_VOCAB.label(e) : e.display || ((e.article ? e.article + " " : "") + (e.term || e.w || ""));
        // Drawings are asked for one by one (`__DK_WORLD_ART`): 121 words at once would take seconds.
        const words = (c.words || []).map(e => ({
          id: String(e.id || e.term || ""),
          term: String(e.term || e.w || ""),
          article: e.article ? String(e.article) : null,
          label: String(label(e)),
          en: Array.isArray(e.en) ? e.en.map(String) : [],
          forms: Array.isArray(e.forms) ? e.forms.map(String) : [],
          note: e.note ? String(e.note) : null,
          contrast: e.contrast ? String(e.contrast) : null,
          pattern: e.pattern ? String(e.pattern) : null,
          group: String(e.group || ""),
          groups: Array.isArray(e.groups) ? e.groups.map(String) : (e.group ? [String(e.group)] : []),
          examples: (e.examples || []).map(x => ({ de: String(x.de || ""), en: x.en ? String(x.en) : null, fragment: !!x.fragment, source: source(x.source) })),
          sources: (e.sources || []).map(source).filter(Boolean),
          page: e.page != null ? String(e.page) : null,
          editorialNote: e.editorialNote ? String(e.editorialNote) : null,
          // `C1_VOCAB.wordPayload(e)`, the exact object the website saves on a card.
          payload: window.C1_VOCAB
            ? window.C1_VOCAB.wordPayload(e)
            : JSON.parse(JSON.stringify({version:2,id:e.id,term:e.term,article:e.article,display:e.display,variants:e.variants,en:e.en,forms:e.forms,note:e.note,pattern:e.pattern,examples:e.examples,visual:e.visual,pos:e.pos,sources:e.sources}))
        }));
        const rounds = (c.exercises || []).map(x => ({
          id: String(x.id || ""),
          title: String(x.title || ""),
          mode: String(x.mode || "meaning"),
          wordIds: Array.isArray(x.wordIds) ? x.wordIds.map(String) : []
        }));
        return JSON.stringify({
          version: 2,
          n: Number(c.n),
          topicNo,
          level: String(c.level || "C1"),
          title: String(c.title || ""),
          tagline: String(c.tagline || "Verstehen. Verbinden. Erinnern."),
          heroSVG,
          c1Words: words,
          c1Rounds: rounds
        });
      }

      // Classic A1/A2/B1 Vocabulary Topic
      let heroSVG = null;
      try { if (typeof c.art === 'function') heroSVG = c.art(K); } catch (e) {}
      const words = (c.words || []).map(w => {
        const picSVG = typeof c.pic === 'function' ? picOf(c, w.w) : null;
        return {
          w: String(w.w || ""),
          d: w.d ? String(w.d) : null,
          ar: w.ar ? String(w.ar) : null,
          ps: String(w.ps || ""),
          pl: w.pl ? String(w.pl) : null,
          pf: !!w.pf,
          sg: !!w.sg,
          refl: !!w.refl,
          pres: Array.isArray(w.pres) ? w.pres.map(String) : null,
          prt: w.prt ? String(w.prt) : null,
          pp: w.pp ? String(w.pp) : null,
          aux: w.aux ? String(w.aux) : null,
          comp: w.comp ? String(w.comp) : null,
          sup: w.sup ? String(w.sup) : null,
          ipa: w.ipa ? String(w.ipa) : null,
          en: Array.isArray(w.en) ? w.en.map(String) : [],
          g: String(w.g || ""),
          note: w.note ? String(w.note) : null,
          audioURL: w.au ? String(w.au) : null,
          audioFile: w.af ? String(w.af) : null,
          examples: Array.isArray(w.ex) ? w.ex.map(pair => Array.isArray(pair) ? pair.map(String) : [String(pair)]) : [],
          picSVG
        };
      });
      const wordlist = (c.wordlist || []).map((sec, idx) => ({
        id: "wl-" + idx,
        heading: String(sec.h || ""),
        rows: (sec.rows || []).map(r => Array.isArray(r) ? r.map(String) : [String(r)]),
        box: Array.isArray(sec.box) ? sec.box.map(String) : []
      }));
      const tips = (c.tips || []).map((tp, idx) => ({
        id: "tip-" + idx,
        text: String(tp.t || ""),
        note: tp.note ? String(tp.note) : null
      }));
      const exercises = (c.exercises || []).map(x => {
        let items = x.items || [];
        if (typeof x.gen === 'function') {
          try { items = x.gen() || []; x.items = items; } catch (e) {}
        }
        return {
          id: String(x.id || ""),
          type: String(x.type || "fill"),
          title: String(x.title || ""),
          instr: String(x.instr || ""),
          isGraded: x.graded !== false,
          isMore: !!x.more,
          perGap: !!x.perGap,
          commas: !!x.commas,
          apostrophe: !!x.apostrophe,
          strictCase: !!x.strictCase,
          hasGenerator: typeof x.gen === 'function',
          flow: !!x.flow,
          cols: !!x.cols,
          grid: !!x.grid,
          bank: Array.isArray(x.bank) ? x.bank.map(String) : null,
          bankDone: !!x.bankDone,
          frame: x.frame ? String(x.frame) : null,
          subject: x.subject ? String(x.subject) : null,
          before: x.before ? window.__DK_SERIALIZE_BLOCK(x.before) : null,
          moreTip: x.moreTip ? String(x.moreTip) : null,
          freeVerbs: Array.isArray(x.verbs) ? x.verbs.map(String) : null,
          freeNeedMsg: x.needMsg ? String(x.needMsg) : null,
          noLT: !!x.noLT,
          items: window.__DK_SERIALIZE_EX_ITEMS(x.type, items, c)
        };
      });
      const dialogs = (c.dialogs || []).map(window.__DK_SERIALIZE_BLOCK).filter(Boolean);
      let speak = null;
      if (c.speak && typeof c.speak === 'object') {
        let sitems = c.speak.items || [];
        if (typeof c.speak.gen === 'function') {
          try { sitems = c.speak.gen() || []; c.speak.items = sitems; } catch (e) {}
        }
        speak = {
          title: String(c.speak.title || "Sprechen"),
          intro: String(c.speak.intro || ""),
          altLabel: c.speak.altLabel ? String(c.speak.altLabel) : null,
          items: (sitems || []).map(it => {
            const rawCue = it.cue || [['n', 'user-round', it.who || ''], ['arr'], ['d', 'hand-heart', it.whom || ''], ['a', it.icon || '', it.what || '']];
            return {
              cues: rawCue.map(p => ({ kind: String(p[0] || ''), icon: p[1] ? String(p[1]) : null, text: p[2] != null ? String(p[2]) : null })),
              say: String(it.say || ""),
              alt: (it.pron || it.alt) ? String(it.pron || it.alt) : null,
              altLabel: it.altLabel ? String(it.altLabel) : null
            };
          })
        };
      }
      return JSON.stringify({
        version: 1,
        n: Number(c.n),
        topicNo,
        level: String(c.level || "A1"),
        title: String(c.title || ""),
        kicker: String(c.kicker || ""),
        intro: String(c.intro || ""),
        hero: String(c.hero || ""),
        heroSVG,
        info: c.info ? String(c.info) : null,
        words,
        wordlist,
        tips,
        exercises,
        dialogs,
        speak
      });
    };

    const world = n => { const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {}; return CH[n]; };
    window.__DK_WORLD_ART = function(n, id, hide) {
      const c = world(n), e = c && (c.words || []).find(x => x.id === id);
      return e && window.C1_ART ? String(window.C1_ART.draw(e, hide ? { hideMeaning: true } : {})) : "";
    };
    window.__DK_PAYLOAD_ART = function(json) { return window.C1_ART ? String(window.C1_ART.draw(JSON.parse(json))) : ""; };
    window.__DK_WORLD_QUESTIONS = function(n, ids, count, mode) { return JSON.stringify(window.C1_VOCAB.questions(world(n), ids, count, mode)); };

    window.__DK_REGEN_EXERCISE = function(n, exId) {
      const CH = window.GRAM && window.GRAM._test ? window.GRAM._test.CH : {};
      const c = CH[n];
      if (!c || !Array.isArray(c.exercises)) return "null";
      const x = c.exercises.find(e => e.id === exId);
      if (!x || typeof x.gen !== 'function') return "null";
      try {
        const items = x.gen() || [];
        x.items = items;
        return JSON.stringify({ type: String(x.type || "fill"), items: window.__DK_SERIALIZE_EX_ITEMS(x.type, items, c) });
      } catch (e) {
        return "null";
      }
    };
