// Unchart landing. The phone shows real wallpapers rendered by the app's engine (art/), and replays the moment the
// app is known for: the world starts grey and the color comes back from the sun. The weather is the live 24-hour
// change of the selected token, from CoinGecko through Unchart's Worker. Same thresholds as the app.
(function () {
  "use strict";

  var WORKER = "https://unchart-weather.parmelia.workers.dev/weather?ids=";
  var TOKENS = [["solana", "SOL"], ["seeker", "SKR"], ["jupiter-exchange-solana", "JUP"], ["bonk", "BONK"], ["dogwifcoin", "WIF"], ["bitcoin", "BTC"]];
  var MOODS = { Mist: { label: "Foggy", sun: "#A9ADB6", ms: 2300 }, Clear: { label: "Clear", sun: "#7C7FAE", ms: 1700 }, Bloom: { label: "Sunny", sun: "#F08A4B", ms: 1300 } };
  var PAPER = [242, 236, 225];
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  var canvas = document.getElementById("screen");
  var ctx = canvas.getContext("2d");
  var W = canvas.width, H = canvas.height, DIAG = Math.hypot(W, H);
  var tokensEl = document.getElementById("tokens");
  var moodEl = document.getElementById("mood");
  var lineEl = document.getElementById("line");
  var wordSun = document.getElementById("word-sun");

  var state = { token: null, coins: {}, suns: {} };
  var images = {}, greys = {}, pixels = {}, frame = 0;
  // What the phone shows now, and the cursor's lens over it.
  var scene = null, animating = false, lens = { on: false, x: 0, y: 0 }, pending = 0;
  var sealNote = document.getElementById("seal-note");

  function smooth(a, b, x) { var t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t); }

  // The painting's colors, read once per weather, for the lens.
  function colors(key, img) {
    if (pixels[key]) return pixels[key];
    var c = document.createElement("canvas");
    c.width = W; c.height = H;
    var g = c.getContext("2d");
    g.drawImage(img, 0, 0, W, H);
    return (pixels[key] = g.getImageData(0, 0, W, H).data);
  }

  // Under the watercolor, the data: around the cursor the painting turns back into squares, bigger where it is
  // darker, the same "pixels to pigment" the app plays when a signature paints a world.
  function drawLens() {
    if (!lens.on || !scene) return;
    var data = colors(scene.key, scene.img), R = 210, cell = 28;
    var paper = ctx.createRadialGradient(lens.x, lens.y, R * 0.5, lens.x, lens.y, R);
    paper.addColorStop(0, "rgba(242, 236, 225, 0.96)");
    paper.addColorStop(1, "rgba(242, 236, 225, 0)");
    ctx.fillStyle = paper;
    ctx.beginPath(); ctx.arc(lens.x, lens.y, R, 0, Math.PI * 2); ctx.fill();
    var x0 = Math.floor((lens.x - R) / cell) * cell, y0 = Math.floor((lens.y - R) / cell) * cell;
    for (var y = y0; y < lens.y + R; y += cell) {
      for (var x = x0; x < lens.x + R; x += cell) {
        var cx = x + cell / 2, cy = y + cell / 2;
        var d = Math.hypot(cx - lens.x, cy - lens.y) / R;
        if (d >= 1) continue;
        var px = Math.max(0, Math.min(W - 1, cx | 0)), py = Math.max(0, Math.min(H - 1, cy | 0)), i = (py * W + px) * 4;
        var r = data[i], g = data[i + 1], b = data[i + 2];
        var dark = 1 - (0.299 * r + 0.587 * g + 0.114 * b) / 255;
        var near = 1 - smooth(0.45, 1, d);
        var side = cell * (0.22 + 0.7 * dark) * (0.3 + 0.7 * near) + cell * 0.1 * near;
        ctx.fillStyle = "rgb(" + r + "," + g + "," + b + ")";
        ctx.fillRect(cx - side / 2, cy - side / 2, side, side);
      }
    }
  }

  function redraw() {
    pending = 0;
    if (animating || !scene) return; // the animation draws the lens itself
    ctx.drawImage(scene.img, 0, 0, W, H);
    drawLens();
  }

  function requestRedraw() { if (!pending) pending = requestAnimationFrame(redraw); }

  canvas.addEventListener("pointermove", function (e) {
    var r = canvas.getBoundingClientRect();
    lens.x = (e.clientX - r.left) * W / r.width;
    lens.y = (e.clientY - r.top) * H / r.height;
    lens.on = true;
    requestRedraw();
  });
  canvas.addEventListener("pointerleave", function () { lens.on = false; requestRedraw(); });

  // A thin line to the seal, so the red mark on the painting means something.
  function placeSealNote() {
    if (!sealNote) return;
    // The note's line (26px) ends at the seal's left edge; the seal is 8.8% of the width, centered at 85.5%.
    sealNote.style.left = (canvas.offsetLeft + (0.855 - 0.046) * canvas.clientWidth - 28) + "px";
    sealNote.style.top = (canvas.offsetTop + 0.535 * canvas.clientHeight) + "px";
  }
  window.addEventListener("resize", placeSealNote);

  function moodOf(change) { return change >= 1 ? "Bloom" : change <= -1 ? "Mist" : "Clear"; }
  function pct(x) { return (x >= 0 ? "+" : "−") + Math.abs(x).toFixed(1) + "%"; }

  function load(mood) {
    var key = mood;
    if (!images[key]) {
      images[key] = new Promise(function (resolve, reject) {
        var img = new Image();
        img.onload = function () { resolve(img); };
        img.onerror = reject;
        img.src = "/art/hero-" + mood.toLowerCase() + ".webp";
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
    var mood = coin ? moodOf(coin.change24h) : "Clear";
    var key = mood;
    var m = MOODS[mood];
    moodEl.textContent = m.label;
    lineEl.textContent = coin ? coin.symbol + " " + pct(coin.change24h) + " · 24h" : "Sample · market offline";
    wordSun.style.background = m.sun;
    var warm = coin ? Math.max(-1, Math.min(1, Math.sign(coin.change24h) * Math.sqrt(Math.abs(coin.change24h) / 4))) : 0;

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
        drawLens();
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
    // Warm the cache for the other weathers.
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
    b.addEventListener("click", function () { state.token = t[0]; press(tokensEl, b); show(true); });
    tokensEl.appendChild(b);
  });
  document.getElementById("replay").addEventListener("click", function () { show(true); });

  var suns = fetch("/art/suns.json").then(function (r) { return r.json(); }).then(function (s) { state.suns = s; }).catch(function () {});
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
  load("Clear").then(function (img) { if (!shown) { scene = { img: img, key: "Clear" }; redraw(); } });
  Promise.all([suns, market]).then(function () { shown = true; show(true); });
})();
