// Unchart landing. The phone shows real wallpapers rendered by the app's engine (art/), and replays the moment the
// app is known for: the world starts grey and the color comes back from the sun. The weather is the live 24-hour
// change of the selected token, from CoinGecko through Unchart's Worker. Same thresholds as the app.
(function () {
  "use strict";

  var WORKER = "https://unchart-weather.parmelia.workers.dev/weather?ids=";
  var TOKENS = [["solana", "SOL"], ["seeker", "SKR"], ["jupiter-exchange-solana", "JUP"], ["bonk", "BONK"], ["dogwifcoin", "WIF"], ["bitcoin", "BTC"]];
  var MOODS = {
    Mist: { label: "Foggy", sun: "#A9ADB6", ms: 2300, w: ["#9aa3af", "#6f7886"] },
    Clear: { label: "Clear", sun: "#7C7FAE", ms: 1700, w: ["#5fa597", "#6e70ae"] },
    Bloom: { label: "Sunny", sun: "#F08A4B", ms: 1300, w: ["#f08a4b", "#d9566a"] },
  };
  var PAPER = [242, 236, 225];
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  var canvas = document.getElementById("screen");
  var ctx = canvas.getContext("2d");
  var W = canvas.width, H = canvas.height, DIAG = Math.hypot(W, H);
  var tokensEl = document.getElementById("tokens");
  var moodEl = document.getElementById("mood");
  var lineEl = document.getElementById("line");
  var wordSun = document.getElementById("word-sun");

  // sample: which of eight wallets' paintings (rendered by the app, art/weather/); whatIf: a previewed 24 h change.
  var state = { token: null, coins: {}, suns: {}, sample: 0, whatIf: null };
  var SAMPLES = 8;
  var images = {}, greys = {}, frame = 0;
  // What the phone shows now.
  var scene = null, animating = false, pending = 0;
  var sealNote = document.getElementById("seal-note");

  function redraw() {
    pending = 0;
    if (animating || !scene) return;
    ctx.drawImage(scene.img, 0, 0, W, H);
  }

  // A thin line to the seal, so the red mark on the painting means something.
  function placeSealNote() {
    if (!sealNote) return;
    // The note's line (26px) ends at the seal's left edge; the seal is 8.8% of the width, centered at 85.5%.
    sealNote.style.left = (canvas.offsetLeft + (0.855 - 0.046) * canvas.clientWidth - 28) + "px";
    sealNote.style.top = (canvas.offsetTop + 0.535 * canvas.clientHeight) + "px";
  }
  window.addEventListener("resize", placeSealNote);

  function moodOf(change) { return change >= 1 ? "Bloom" : change <= -1 ? "Mist" : "Clear"; }
  function pct(x) { return (Math.abs(x) < 0.05 ? "" : x > 0 ? "+" : "−") + Math.abs(x).toFixed(1) + "%"; }

  function load(mood) {
    var key = state.sample + "-" + mood;
    if (!images[key]) {
      images[key] = new Promise(function (resolve, reject) {
        var img = new Image();
        img.onload = function () { resolve(img); };
        img.onerror = reject;
        img.src = "/art/weather/" + key + ".webp";
      });
    }
    return images[key];
  }

  // The same painting drained to grey on paper, as the app's develop shader starts it.
  function grey(key, img) {
    if (greys[key]) return greys[key];
    var c = document.createElement("canvas");
    c.width = W; c.height = H;
    var g = c.getContext("2d");
    g.drawImage(img, 0, 0, W, H);
    var data = g.getImageData(0, 0, W, H), d = data.data;
    for (var i = 0; i < d.length; i += 4) {
      var l = (0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]) * 0.92 + 20;
      d[i] = l * 0.62 + PAPER[0] * 0.38;
      d[i + 1] = l * 0.62 + PAPER[1] * 0.38;
      d[i + 2] = l * 0.62 + PAPER[2] * 0.38;
    }
    g.putImageData(data, 0, 0);
    return (greys[key] = c);
  }

  // A ragged watercolor edge around the sun, from a few slow waves with random phases.
  function front(sun, radius, phases) {
    var path = new Path2D(), n = 160;
    for (var k = 0; k <= n; k++) {
      var a = (k / n) * Math.PI * 2;
      var wob = 0.5 * Math.sin(a * 3 + phases[0]) + 0.3 * Math.sin(a * 7 + phases[1]) + 0.2 * Math.sin(a * 13 + phases[2]);
      var r = Math.max(0, radius + wob * 0.06 * DIAG);
      var x = sun[0] + Math.cos(a) * r, y = sun[1] + Math.sin(a) * r;
      if (k === 0) path.moveTo(x, y); else path.lineTo(x, y);
    }
    path.closePath();
    return path;
  }

  function show(animate) {
    var coin = state.coins[state.token];
    // A "what if" preview replaces the real change, and says so.
    var change = state.whatIf !== null ? state.whatIf : coin ? coin.change24h : null;
    var mood = change !== null ? moodOf(change) : "Clear";
    var key = state.sample + "-" + mood;
    var m = MOODS[mood];
    moodEl.textContent = m.label;
    lineEl.textContent = state.whatIf !== null
      ? "What if " + (coin ? coin.symbol : "it") + " " + (state.whatIf < 0 ? "fell" : "rose") + " 2%"
      : coin ? coin.symbol + " " + pct(coin.change24h) + " · 24h" : "Sample · market offline";
    change = change === null ? 0 : change;
    // "Without" and the logo's square take the weather, like the page's field: warm, calm or grey.
    var root = document.documentElement.style;
    root.setProperty("--w1", m.w[0]);
    root.setProperty("--w2", m.w[1]);
    root.setProperty("--wsun", m.sun);
    // The page's field of squares takes this weather too, in a wave that starts at the phone.
    var box = canvas.getBoundingClientRect();
    window.dispatchEvent(new CustomEvent("unchart:weather", { detail: { accent: m.sun, mood: mood, x: box.left + box.width / 2, y: box.top + box.height * 0.3 } }));
    var warm = Math.max(-1, Math.min(1, Math.sign(change) * Math.sqrt(Math.abs(change) / 4)));

    load(mood).then(function (img) {
      cancelAnimationFrame(frame);
      scene = { img: img, key: key };
      var sun = state.suns[key] || [W / 2, H / 3];
      if (reduce || !animate) { animating = false; redraw(); placeSealNote(); if (sealNote) sealNote.classList.add("shown"); return; }
      animating = true;
      var g = grey(key, img);
      var phases = [Math.random() * 6.28, Math.random() * 6.28, Math.random() * 6.28];
      var start = performance.now();
      var rim = warm > 0 ? "rgba(156, 84, 40," : "rgba(78, 88, 106,";
      (function step(now) {
        var t = Math.min(1, (now - start) / m.ms);
        var e = t * t * (3 - 2 * t);
        var radius = (e * 1.3 - 0.1) * DIAG;
        ctx.drawImage(g, 0, 0);
        var path = front(sun, radius, phases);
        ctx.save();
        ctx.clip(path);
        ctx.drawImage(img, 0, 0, W, H);
        ctx.restore();
        // Pigment gathers on the spreading edge.
        ctx.save();
        ctx.filter = "blur(2px)";
        ctx.lineWidth = 7;
        ctx.strokeStyle = rim + ((1 - e) * (0.35 + 0.3 * Math.abs(warm))).toFixed(3) + ")";
        ctx.stroke(path);
        ctx.restore();
        if (t < 1) {
          frame = requestAnimationFrame(step);
        } else {
          animating = false;
          redraw();
          placeSealNote();
          if (sealNote) sealNote.classList.add("shown");
        }
      })(start);
    });
    // Warm the cache for the other weathers of this painting.
    Object.keys(MOODS).forEach(load);
  }

  function press(group, active) {
    Array.prototype.forEach.call(group.children, function (b) { b.setAttribute("aria-pressed", String(b === active)); });
  }

  TOKENS.forEach(function (t) {
    var b = document.createElement("button");
    b.type = "button"; b.className = "token"; b.dataset.id = t[0];
    b.innerHTML = t[1] + "<small>…</small>";
    b.setAttribute("aria-pressed", "false");
    b.addEventListener("click", function () { state.token = t[0]; state.whatIf = null; press(tokensEl, b); press(whatIfEl, whatIfEl.children[1]); show(true); });
    tokensEl.appendChild(b);
  });
  document.getElementById("replay").addEventListener("click", function () { show(true); });

  // What if the token fell or rose 2% today: the same painting on another day, like the app's preview.
  var whatIfEl = document.getElementById("whatif");
  Array.prototype.forEach.call(whatIfEl.children, function (b) {
    b.addEventListener("click", function () {
      state.whatIf = b.dataset.change === "" ? null : Number(b.dataset.change);
      press(whatIfEl, b);
      show(true);
    });
  });

  // Another wallet's painting under the same market: every signature paints its own world.
  document.getElementById("another").addEventListener("click", function () {
    state.sample = (state.sample + 1) % SAMPLES;
    show(true);
  });

  var suns = fetch("/art/weather/suns.json").then(function (r) { return r.json(); }).then(function (s) { state.suns = s; }).catch(function () {});
  var market = fetch(WORKER + TOKENS.map(function (t) { return t[0]; }).join(","))
    .then(function (r) { if (!r.ok) throw new Error(r.status); return r.json(); })
    .then(function (body) {
      body.coins.forEach(function (c) {
        if (typeof c.change24h !== "number") return;
        state.coins[c.id] = { symbol: c.symbol.toUpperCase(), change24h: c.change24h };
        var b = tokensEl.querySelector('[data-id="' + c.id + '"]');
        if (b) b.querySelector("small").textContent = pct(c.change24h);
      });
      // Start on the token with the most weather today.
      var best = null;
      Object.keys(state.coins).forEach(function (id) {
        if (!best || Math.abs(state.coins[id].change24h) > Math.abs(state.coins[best].change24h)) best = id;
      });
      state.token = best;
      if (best) press(tokensEl, tokensEl.querySelector('[data-id="' + best + '"]'));
    })
    .catch(function () {});
  // Never an empty phone: a calm day right away, then the live weather comes back from the sun.
  var shown = false;
  load("Clear").then(function (img) { if (!shown) { scene = { img: img, key: "0-Clear" }; redraw(); } });
  Promise.all([suns, market]).then(function () { shown = true; show(true); });
})();
