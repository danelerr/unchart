// Unchart landing. Squares are data; the world they draw is yours.
//
// Hero: a landscape rendered as a halftone of squares (size follows darkness), with drifting mist, breathing
// ridges, rain on hard falls, and one colored square cluster: the sun, placed by the market. The glass card
// reads live prices from CoinGecko through Unchart's Worker, and the slider lets you be the market.
(function () {
  "use strict";
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var INK = [22, 20, 26], MIST = [169, 173, 182], CLEAR = [124, 127, 174], BLOOM = [232, 183, 155];
  var TINTS = [[185, 166, 194], [163, 134, 158], [110, 88, 121]]; // lavender dusk, far to near

  function clamp(x, a, b) { return Math.min(b === undefined ? 1 : b, Math.max(a === undefined ? 0 : a, x)); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function mixc(a, b, t) { return [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)]; }
  function rgb(c, a) { return "rgba(" + (c[0] | 0) + "," + (c[1] | 0) + "," + (c[2] | 0) + "," + (a === undefined ? 1 : a) + ")"; }
  function smooth(a, b, x) { var t = clamp((x - a) / (b - a)); return t * t * (3 - 2 * t); }
  function hash2(x, y) { var s = Math.sin(x * 127.1 + y * 311.7) * 43758.5453; return s - Math.floor(s); }
  function noise(x, y) {
    var ix = Math.floor(x), iy = Math.floor(y), fx = x - ix, fy = y - iy;
    var ux = fx * fx * (3 - 2 * fx), uy = fy * fy * (3 - 2 * fy);
    return lerp(lerp(hash2(ix, iy), hash2(ix + 1, iy), ux), lerp(hash2(ix, iy + 1), hash2(ix + 1, iy + 1), ux), uy);
  }
  function fbm(x, y) { return 0.5 * noise(x, y) + 0.27 * noise(x * 2.1 + 5.2, y * 2.1) + 0.15 * noise(x * 4.3 + 1.7, y * 4.3) + 0.08 * noise(x * 8.7, y * 8.7); }
  function hex(c) { return "#" + c.map(function (v) { return ("0" + Math.round(v).toString(16)).slice(-2); }).join(""); }
  function onScreen(el, cb) {
    if (!("IntersectionObserver" in window)) { cb(true); return; }
    new IntersectionObserver(function (e) { cb(e[0].isIntersecting); }).observe(el);
  }
  function fit(canvas) {
    var dpr = Math.min(window.devicePixelRatio || 1, 2);
    var w = Math.round(canvas.clientWidth * dpr), h = Math.round(canvas.clientHeight * dpr);
    if (w && h && (canvas.width !== w || canvas.height !== h)) { canvas.width = w; canvas.height = h; }
    return dpr;
  }

  // ---- Weather: one number, the 24 h change, sets everything. --------------------------------------------------
  var target = { score: 0 }, shown = { score: 0 };
  function weatherOf(score) {
    var s = clamp(score, -1, 1);
    var color = s < 0 ? mixc(CLEAR, MIST, -s) : mixc(CLEAR, BLOOM, s);
    return {
      sunY: s < 0 ? lerp(0.32, 0.43, -s) : lerp(0.32, 0.17, s),
      sunR: s < 0 ? lerp(0.085, 0.075, -s) : lerp(0.085, 0.095, s),
      mist: s < 0 ? lerp(0.28, 0.85, -s) : lerp(0.28, 0.08, s),
      tint: s < 0 ? lerp(0.35, 0.0, -s) : lerp(0.35, 0.85, s),
      rain: clamp((-s - 0.55) * 2.2),
      color: color,
      mood: s <= -0.3 ? "Mist" : s >= 0.3 ? "Bloom" : "Clear",
    };
  }

  // ---- Hero: the world in squares. ------------------------------------------------------------------------------
  var world = document.getElementById("world");
  var wctx = world.getContext("2d");
  var heroVisible = true;
  onScreen(world, function (v) { heroVisible = v; });
  var LAYERS = [
    { base: 0.5, amp: 0.1, freq: 3.1, off: 11.3, drift: 0.006, dark: 0.32, sharp: 1 },
    { base: 0.62, amp: 0.07, freq: 2.3, off: 47.1, drift: 0.01, dark: 0.55, sharp: 0.5 },
    { base: 0.75, amp: 0.05, freq: 1.7, off: 83.9, drift: 0.015, dark: 0.7, sharp: 0 },
  ];
  function ridge(L, u, t) {
    var n = fbm(u * L.freq + L.off + t * L.drift, L.off * 0.37);
    var peaks = 1 - Math.abs(2 * n - 1);
    return L.base - L.amp * (lerp(n, peaks, L.sharp) - 0.5) * 2;
  }

  function drawWorld(t) {
    var dpr = fit(world), W = world.width, H = world.height;
    var cell = (window.innerWidth < 900 ? 6 : 7) * dpr;
    var cols = Math.ceil(W / cell), rows = Math.ceil(H / cell);
    var w = weatherOf(shown.score);
    var sunX = 0.6, sunY = w.sunY, sunR = w.sunR * (H / W);
    wctx.clearRect(0, 0, W, H);
    var paths = [new Path2D(), new Path2D(), new Path2D(), new Path2D()], sun = new Path2D(), halo = new Path2D(), rain = new Path2D();
    var heights = [];
    for (var c = 0; c < cols; c++) {
      var u = (c + 0.5) / cols;
      heights.push([ridge(LAYERS[0], u, t), ridge(LAYERS[1], u, t), ridge(LAYERS[2], u, t)]);
    }
    for (var cx = 0; cx < cols; cx++) {
      var u2 = (cx + 0.5) / cols, h = heights[cx];
      var edgeX = smooth(0.08, 0.5, u2) * (1 - smooth(0.9, 1.0, u2));
      for (var cy = 0; cy < rows; cy++) {
        var v = (cy + 0.5) / rows;
        var dx = (u2 - 0.58) / 0.62, dy = (v - 0.52) / 0.62;
        var edge = edgeX * (1 - smooth(0.55, 1.0, Math.sqrt(dx * dx + dy * dy)));
        var r0 = hash2(cx, cy);
        if (r0 > edge * 1.15) continue;
        var layer = -1, d = 0.05 + 0.05 * v;
        for (var k = 0; k < 3; k++) { if (v > h[k]) layer = k; } // nearest ridge wins
        if (layer >= 0) d = LAYERS[layer].dark + (hash2(cx * 3.1, cy * 1.7) - 0.5) * 0.08;
        // sun and halo, drawn only in the sky above the nearest ridge
        var ex = (u2 - sunX) * (W / H), ey = v - sunY, dist = Math.sqrt(ex * ex + ey * ey);
        var inSun = dist < w.sunR, inHalo = !inSun && dist < w.sunR * 1.7;
        if (layer < 0) { // the sun only shows in the sky: ridges hide it when it sets
          if (inSun) { sun.rect(cx * cell + cell * 0.04, cy * cell + cell * 0.04, cell * 0.92, cell * 0.92); continue; }
          if (inHalo && r0 < 0.55) { var hs = cell * 0.34; halo.rect(cx * cell + (cell - hs) / 2, cy * cell + (cell - hs) / 2, hs, hs); continue; }
        }
        // mist drifting between the ridges
        var band = smooth(h[0] - 0.12, h[0], v) * (1 - smooth(h[2], h[2] + 0.08, v));
        var mn = noise(u2 * 2.4 + t * 0.035, v * 9);
        d *= 1 - clamp(w.mist * band * (0.35 + 0.9 * mn), 0, 0.82);
        if (layer < 0 && hash2(cx * 7.3, cy * 3.9) > 0.18 + 0.3 * v) continue;
        var size = cell * clamp(0.1 + 0.92 * Math.sqrt(d), 0, 0.9);
        if (size < cell * 0.12) continue;
        paths[layer + 1].rect(cx * cell + (cell - size) / 2, cy * cell + (cell - size) / 2, size, size);
      }
      if (w.rain > 0.01 && edgeX > 0.25 && hash2(cx, 41) < 0.55) {
        // A few short drops per column, falling at their own speed.
        var drops = 1 + Math.floor(hash2(cx, 77) * 3 * w.rain);
        for (var q = 0; q < drops; q++) {
          var speed = 10 + hash2(cx, q * 13) * 8;
          var yDrop = (hash2(cx * 1.9, q * 5.3) * rows + t * speed) % rows;
          rain.rect(cx * cell + cell * 0.42, yDrop * cell, cell * 0.16, cell * 1.8);
        }
      }
    }
    var colors = [INK].concat(TINTS.map(function (tc, i) { return mixc(INK, tc, w.tint * (0.95 - i * 0.12)); }));
    for (var p = 0; p < 4; p++) { wctx.fillStyle = rgb(colors[p], p === 0 ? 0.55 : 1); wctx.fill(paths[p]); }
    wctx.fillStyle = rgb(w.color, 0.45); wctx.fill(halo);
    wctx.fillStyle = rgb(w.color); wctx.fill(sun);
    wctx.fillStyle = rgb(INK, 0.35); wctx.fill(rain);
  }

  // ---- Try it: live tokens and the market slider. -----------------------------------------------------------
  var TOKENS = [["solana", "SOL"], ["seeker", "SKR"], ["jupiter-exchange-solana", "JUP"], ["bonk", "BONK"], ["dogwifcoin", "WIF"], ["bitcoin", "BTC"]];
  var tokensEl = document.getElementById("tokens"), slider = document.getElementById("market");
  var marketValue = document.getElementById("market-value"), statusMood = document.getElementById("status-mood");
  var statusLine = document.getElementById("status-line");
  var buttons = {}, prices = {}, selected = "solana";
  function pct(x) { return (x >= 0 ? "+" : "−") + Math.abs(x).toFixed(1) + "%"; }
  TOKENS.forEach(function (tk) {
    var b = document.createElement("button");
    b.className = "token"; b.type = "button"; b.setAttribute("aria-pressed", tk[0] === selected ? "true" : "false");
    b.innerHTML = tk[1] + "<small>…</small>";
    b.addEventListener("click", function () { choose(tk[0]); });
    tokensEl.appendChild(b);
    buttons[tk[0]] = b;
  });
  function setChange(change, line) {
    target.score = change / 5;
    slider.value = clamp(change, -8, 8).toFixed(1);
    marketValue.textContent = pct(change);
    statusLine.textContent = line;
  }
  function choose(id) {
    selected = id;
    Object.keys(buttons).forEach(function (k) { buttons[k].setAttribute("aria-pressed", k === id ? "true" : "false"); });
    var sym = TOKENS.filter(function (t) { return t[0] === id; })[0][1];
    if (prices[id] !== undefined) setChange(prices[id], sym + " " + pct(prices[id]) + " · 24 h");
  }
  slider.addEventListener("input", function () {
    var v = parseFloat(slider.value);
    target.score = v / 5;
    marketValue.textContent = pct(v);
    statusLine.textContent = "You are the market";
    Object.keys(buttons).forEach(function (k) { buttons[k].setAttribute("aria-pressed", "false"); });
  });
  fetch("https://unchart-weather.parmelia.workers.dev/weather?ids=" + TOKENS.map(function (t) { return t[0]; }).join(","))
    .then(function (r) { return r.json(); })
    .then(function (body) {
      (body.coins || []).forEach(function (c) {
        prices[c.id] = c.change24h;
        if (buttons[c.id]) buttons[c.id].querySelector("small").textContent = pct(c.change24h);
      });
      choose(selected);
    })
    .catch(function () { statusLine.textContent = "Market data by CoinGecko"; });

  // ---- Headline: tabs and a typewriter. -------------------------------------------------------------------
  var LINES = [
    ["Know the market without a chart.", "A live wallpaper for Solana phones. Your wallet's signature paints a world no one else has; the market sets its weather. Mist when your token falls, bloom when it recovers."],
    ["Your signature paints the world.", "Sign one message. Its Ed25519 signature is the seed of a landscape no one else has, the same on every phone you own."],
    ["Freeze a moment. Proven on chain.", "Unchart's own Solana program checks your signature with the native Ed25519 verifier and keeps every moment you freeze. Unchart pays the fees."],
    ["A wallpaper that reads the market.", "A live wallpaper and two widgets. Every unlock shows what changed since you last looked; then it rests."],
    ["Every pixel is math.", "No generated images: a shader paints your world on the phone's GPU. Kotlin, AGSL, Rust and Cloudflare Workers, all open source."],
  ];
  var tabs = Array.prototype.slice.call(document.querySelectorAll(".tab"));
  var headline = document.getElementById("headline"), lede = document.getElementById("lede");
  var current = 0, typing = null, auto = !reduce;
  function show(i, typed) {
    current = i;
    tabs.forEach(function (t, k) { t.setAttribute("aria-selected", k === i ? "true" : "false"); });
    lede.textContent = LINES[i][1];
    clearInterval(typing);
    var text = LINES[i][0];
    if (!typed || reduce) { headline.textContent = text; return; }
    var n = 0;
    headline.textContent = "";
    typing = setInterval(function () { n++; headline.textContent = text.slice(0, n); if (n >= text.length) clearInterval(typing); }, 26);
  }
  tabs.forEach(function (t, i) { t.addEventListener("click", function () { auto = false; show(i, true); }); });
  setInterval(function () { if (auto && heroVisible && !document.hidden) show((current + 1) % LINES.length, true); }, 6500);

  // ---- Panels: small pixel films, white squares on ink. ----------------------------------------------------
  var PAPER = [237, 234, 228];
  function panel(id, draw) {
    var canvas = document.getElementById(id), ctx = canvas.getContext("2d"), visible = false;
    onScreen(canvas, function (v) { visible = v; });
    return function (t) { if (!visible) return; var dpr = fit(canvas); draw(ctx, canvas.width, canvas.height, dpr, t); };
  }
  function sq(ctx, x, y, s, color) { ctx.fillStyle = color; ctx.fillRect(x - s / 2, y - s / 2, s, s); }

  // 01 Sign: bits scramble like a signature being computed, then settle into a ridge and a sun.
  var sign = panel("p-sign", function (ctx, W, H, dpr, t) {
    ctx.clearRect(0, 0, W, H);
    var cols = 32, rows = 16, cw = W / cols, ch = H / rows, cyc = t % 7, settle = smooth(1.6, 3.4, cyc), fade = 1 - smooth(6.3, 7, cyc);
    var seed = Math.floor(t / 7);
    for (var x = 0; x < cols; x++) {
      var top = rows * (0.5 + 0.28 * (fbm(x * 0.12 + seed * 7.3, 3.1) - 0.5) * 2);
      for (var y = 0; y < rows; y++) {
        var bit = hash2(x + Math.floor(t * 9) * 0.37, y + seed) > 0.55 ? 1 : 0;
        var land = y > top ? 0.35 + 0.65 * smooth(top, rows, y) : 0;
        var d = lerp(bit * 0.7, land, settle) * fade;
        var sx = (x + 0.5) * cw, sy = (y + 0.5) * ch, dist = Math.hypot((x - 22) / cols * 2, (y - 4.5) / rows);
        if (settle > 0.5 && dist < 0.13) { sq(ctx, sx, sy, Math.min(cw, ch) * 0.82 * fade, rgb(BLOOM, smooth(0.5, 1, settle))); continue; }
        if (d < 0.05) continue;
        sq(ctx, sx, sy, Math.min(cw, ch) * (0.2 + 0.65 * Math.sqrt(d)), rgb(PAPER, 0.92));
      }
    }
  });

  // 02 Glance: a chart of squares falls to the horizon; its last point becomes a sun that rides the market.
  var glance = panel("p-glance", function (ctx, W, H, dpr, t) {
    ctx.clearRect(0, 0, W, H);
    var cyc = t % 8, cols = 20, cw = W / 26, base = H * 0.8;
    var fall = function (c) { return smooth(1.4 + c * 0.05, 2.6 + c * 0.05, cyc) * (1 - smooth(6.6 + (cols - c) * 0.03, 7.6 + (cols - c) * 0.03, cyc)); };
    for (var c = 0; c < cols; c++) {
      var x = W * 0.12 + c * cw, hgt = 3 + Math.round((Math.sin(c * 0.7) * 0.5 + 0.5) * 3 + c * 0.32);
      for (var r = 0; r < hgt; r++) {
        if (c === cols - 1 && r === hgt - 1) continue;
        var f = fall(c), y0 = base - r * cw * 0.9, y1 = H * 0.72 + (r % 3) * cw * 0.55;
        var s = cw * lerp(0.6, 0.72, f) * (r === hgt - 1 ? 1 : 0.82);
        sq(ctx, x + Math.sin(r * 1.7 + c) * f * cw * 0.25, lerp(y0, y1, f), s, rgb(mixc(PAPER, CLEAR, f * 0.8), lerp(0.95, 0.75, f)));
      }
    }
    var last = 3 + Math.round((Math.sin((cols - 1) * 0.7) * 0.5 + 0.5) * 3 + (cols - 1) * 0.32) - 1;
    var grow = smooth(2.2, 3.2, cyc) * (1 - smooth(6.8, 7.6, cyc));
    var bob = Math.sin((cyc - 3.2) * 1.4) * H * 0.12 * smooth(3.2, 3.8, cyc);
    var sx = W * 0.12 + (cols - 1) * cw, sy = lerp(base - last * cw * 0.9, H * 0.32 + bob, grow);
    var col = bob > 0 ? mixc(CLEAR, MIST, clamp(bob / (H * 0.12))) : mixc(CLEAR, BLOOM, clamp(-bob / (H * 0.12)));
    var r2 = lerp(cw * 0.36, H * 0.13, grow);
    ctx.fillStyle = rgb(mixc(PAPER, col, grow));
    ctx.beginPath(); ctx.arc(sx, sy, r2, 0, Math.PI * 2); ctx.fill();
  });

  // 03 Freeze: squares fly into a seal around the sun, the seal stamps, and a transaction line prints.
  var freeze = panel("p-freeze", function (ctx, W, H, dpr, t) {
    ctx.clearRect(0, 0, W, H);
    var cyc = t % 7, n = 40, cx = W * 0.5, cy = H * 0.44, R = H * 0.3, s = H * 0.045;
    var gather = smooth(0.4, 2.2, cyc), out = smooth(6.2, 7, cyc), stamp = smooth(2.2, 2.5, cyc) * (1 - smooth(2.5, 3.1, cyc));
    for (var i = 0; i < n; i++) {
      var a = i / n * Math.PI * 2, rx = hash2(i, 1) * W, ry = hash2(i, 2) * H;
      var x = lerp(rx, cx + Math.cos(a) * R * (1 + stamp * 0.08), gather), y = lerp(ry, cy + Math.sin(a) * R * (1 + stamp * 0.08), gather);
      sq(ctx, x, y, s * (1 - out), rgb(PAPER, 0.9 * (1 - out)));
    }
    var core = smooth(2.2, 2.8, cyc) * (1 - out);
    ctx.fillStyle = rgb(BLOOM, core);
    ctx.beginPath(); ctx.arc(cx, cy, R * 0.42 * core, 0, Math.PI * 2); ctx.fill();
    var printed = Math.floor(smooth(3, 5.2, cyc) * 22);
    for (var k = 0; k < printed; k++) sq(ctx, W * 0.2 + k * (W * 0.6 / 22), H * 0.9, s * (hash2(k, 5) > 0.5 ? 0.9 : 0.5), rgb(PAPER, 0.75 * (1 - out)));
  });

  // ---- Loop ------------------------------------------------------------------------------------------------
  var wordSun = document.getElementById("word-sun"), statusSun = document.getElementById("status-sun");
  var start = performance.now(), last = start;
  function frame(now) {
    var dt = Math.min(0.1, (now - last) / 1000); last = now;
    var t = (now - start) / 1000;
    shown.score = lerp(shown.score, target.score, reduce ? 1 : 1 - Math.exp(-dt * 3));
    var w = weatherOf(shown.score);
    var c = hex(w.color);
    document.documentElement.style.setProperty("--sun", c);
    statusMood.textContent = w.mood;
    if (heroVisible && !document.hidden) drawWorld(reduce ? 0 : t);
    if (!reduce) { sign(t); glance(t); freeze(t); } else { sign(5); glance(4.5); freeze(4); }
    requestAnimationFrame(frame);
  }
  window.addEventListener("resize", function () { fit(world); });
  requestAnimationFrame(frame);
})();
