/* The page environment the website's lesson scripts expect. They run in QuickJS as a data interpreter only:
   no network, no files, no timers. */
    var window = this;
    var globalThis = this;
    window.addEventListener = function() {};
    window.removeEventListener = function() {};
    window.matchMedia = function() { return { matches: false, addEventListener: function() {} }; };
    var document = {
      addEventListener: function() {},
      removeEventListener: function() {},
      getElementById: function() { return null; },
      querySelector: function() { return null; },
      querySelectorAll: function() { return []; },
      head: { appendChild: function() {} },
      documentElement: { style: {} },
      currentScript: null
    };
    var location = { hash: "", origin: "https://deutschklinik.com", hostname: "deutschklinik.com", protocol: "https:" };
    var navigator = { userAgent: "Deutschklinik-Android" };
    var localStorage = { getItem: function() { return null; }, setItem: function() {}, removeItem: function() {} };
    var crypto = { randomUUID: function() { return "00000000-0000-4000-8000-" + Math.random().toString(16).slice(2, 14).padEnd(12, "0"); } };
    var setTimeout = function() { return 0; };
    var clearTimeout = function() {};
