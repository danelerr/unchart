// Unchart landing: the artwork stays on screen and the scroll tells the story.
//
// Squares are data; watercolor is your world. Fig. 1 builds a price chart in ink squares. Fig. 2 melts it into
// a brushstroke, and the chart's last point becomes the sun. Fig. 3 cycles the paint through other palettes:
// every signature paints a different world. Fig. 4 moves the sun through the moods of the market. The last
// frame places the sun where today's real market puts it, with data from CoinGecko through Unchart's Worker.
(function () {
  "use strict";
  var canvas = document.getElementById("pixels");
  var paint = document.getElementById("paint");
  var story = document.getElementById("story");
  if (!canvas || !canvas.getContext) return;
  var ctx = canvas.getContext("2d");
  var stops = [document.getElementById("stop0"), document.getElementById("stop1"), document.getElementById("stop2")];
  var chapters = Array.prototype.slice.call(document.querySelectorAll(".chapter"));
  var seedEl = document.getElementById("seed"), moodEl = document.getElementById("mood-label");
  var nowLabel = document.getElementById("now-label"), nowLine = document.getElementById("now-line"), liveText = document.getElementById("live-text"), liveDot = document.getElementById("live-dot");
  var W = 240;

  var INK = [43, 38, 48], VIOLET = [124, 127, 174], LILAC = [183, 158, 194], PEACH = [232, 183, 155], MIST = [169, 173, 182];
  var PALETTES = [
    { seed: "7324ff51", c: [[124, 127, 174], [183, 158, 194], [232, 183, 155]] }, // lavender dusk
    { seed: "d94c7e21", c: [[201, 124, 77], [226, 174, 120], [243, 211, 174]] },  // desert ochre
    { seed: "3ba72f9c", c: [[45, 99, 115], [84, 143, 155], [148, 188, 194]] },    // deep ocean
    { seed: "62d9b7a0", c: [[65, 112, 79], [115, 157, 110], [173, 197, 158]] },   // jungle
    { seed: "a19e3c77", c: [[142, 88, 112], [196, 128, 149], [227, 171, 181]] },  // rose dawn
  ];

  function clamp(x) { return Math.min(1, Math.max(0, x)); }
  function ease(x) { x = clamp(x); return x * x * (3 - 2 * x); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function mixc(a, b, t) { return [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)]; }
  function rgb(c, a) { return "rgba(" + Math.round(c[0]) + "," + Math.round(c[1]) + "," + Math.round(c[2]) + "," + (a === undefined ? 1 : a).toFixed(3) + ")"; }
  function hex(c) { return "#" + c.map(function (v) { return ("0" + Math.round(v).toString(16)).slice(-2); }).join(""); }
  function hash(n) { var s = Math.sin(n * 127.1 + 311.7) * 43758.5453; return s - Math.floor(s); }
  function window01(p, a, b) { return ease((p - a + 0.04) / 0.04) * (1 - ease((p - b) / 0.04)); }

  // ---- The artwork: a chart of squares, a brushstroke, a sun. -------------------------------------------------
  var chart = [[26, 112], [44, 98], [60, 106], [78, 82], [96, 94], [114, 72], [132, 88], [150, 64], [164, 76], [178, 52]];
  function chartY(x) {
    for (var i = 0; i < chart.length - 1; i++) {
      var a = chart[i], b = chart[i + 1];
      if (x <= b[0]) return lerp(a[1], b[1], (x - a[0]) / (b[0] - a[0]));
    }
    return 52;
  }
  function bandTop(x) { return 95 + (x - 26) / 190; }
  function bandBottom(x) { return 128 - 6 * (x - 26) / 190; }
  var brush = PALETTES[0].c;
  function brushColor(x) {
    var t = clamp((x - 20) / 206);
    return t < 0.55 ? mixc(brush[0], brush[1], t / 0.55) : mixc(brush[1], brush[2], (t - 0.55) / 0.45);
  }

  var STEP = 6, BASE = 117, COLS = 26, squares = [], sunSquare = null;
  for (var c = 0; c < COLS; c++) {
    var x = 26 + c * (152 / (COLS - 1));
    var rows = Math.max(1, Math.round((BASE - chartY(x)) / STEP) + 1);
    for (var r = 0; r < rows; r++) {
      var depth = rows - 1 - r, t0 = bandTop(x) + 5, t1 = bandBottom(x) - 5;
      var sq = {
        x: x, y: BASE - r * STEP, col: c, row: r,
        size: depth === 0 ? 4.4 : Math.max(2.2, 4.0 - depth * 0.16),
        alpha: depth === 0 ? 1 : Math.max(0.26, 0.9 - depth * 0.075),
        tx: x + (hash(c * 31 + r) - 0.5) * 3.2, ty: rows === 1 ? (t0 + t1) / 2 : t1 - (t1 - t0) * (r / (rows - 1)),
        tsize: 4.4 + hash(c * 7 + r * 3) * 1.8, delay: c * 0.045 + hash(c * 5 + r) * 0.12, dip: 2 + hash(c * 13 + r * 17) * 5, tail: false,
      };
      if (c === COLS - 1 && depth === 0) sunSquare = sq; else squares.push(sq);
    }
  }
  for (var k = 0; k < 6; k++) {
    var xt = 184 + k * 6;
    for (var q = 0; q < 4; q++) {
      var a0 = bandTop(xt) + 5, a1 = bandBottom(xt) - 6, yt = a1 - (a1 - a0) * (q / 3);
      squares.push({ x: xt, y: yt, col: COLS + k, row: q, size: 0, alpha: 0.8, tx: xt, ty: yt, tsize: 4 + hash(k * 5 + q) * 1.4, delay: (COLS + k) * 0.045, dip: 0, tail: true });
    }
  }

  // Engine time (s): build 0.3–2.5, unchart 2.6–5, moods 5.2–10.2. Same choreography as the app's mark.
  var MOODS = [
    [0, 0, 0, 1, VIOLET], [6.0, 0, 0, 1, VIOLET], [6.6, 4, -7, 1.04, LILAC], [7.2, 8, -14, 1.08, PEACH], [8.2, 8, -14, 1.08, PEACH],
    [9.4, -12, 36, 0.92, MIST], [99, -12, 36, 0.92, MIST],
  ];
  function moodAt(t) {
    var i = 0;
    while (i < MOODS.length - 2 && t > MOODS[i + 1][0]) i++;
    var a = MOODS[i], b = MOODS[i + 1], m = ease((t - a[0]) / (b[0] - a[0]));
    return { dx: lerp(a[1], b[1], m), dy: lerp(a[2], b[2], m), scale: lerp(a[3], b[3], m), color: mixc(a[4], b[4], m) };
  }
  function blendMood(a, b, t) { return { dx: lerp(a.dx, b.dx, t), dy: lerp(a.dy, b.dy, t), scale: lerp(a.scale, b.scale, t), color: mixc(a.color, b.color, t) }; }

  function square(cx, cy, size, round, color, alpha) {
    if (alpha <= 0.002 || size <= 0.05) return;
    var h = size / 2;
    ctx.fillStyle = rgb(color, alpha);
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(cx - h, cy - h, size, size, Math.min(h, size * round)); else ctx.rect(cx - h, cy - h, size, size);
    ctx.fill();
  }

  function draw(t, sun) {
    var scale = canvas.width / W;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.setTransform(scale, 0, 0, scale, 0, 0);
    paint.setAttribute("opacity", ease((t - 3.6) / 1.3).toFixed(3));
    for (var i = 0; i < squares.length; i++) {
      var s = squares[i];
      var appear = s.tail ? 1 : ease((t - (0.3 + s.col * 0.07 + s.row * 0.014)) / 0.35);
      var m = ease((t - 2.6 - s.delay) / 1.2);
      var visible = 1 - ease((t - 3.9 - s.delay * 0.8) / 0.9);
      var px = lerp(s.x, s.tx, m), py = lerp(s.y, s.ty, m) + Math.sin(m * Math.PI) * s.dip;
      var color = mixc(INK, brushColor(px), ease(m * 1.15));
      if (s.tail) square(px, py, s.tsize * clamp(m * 1.4), 0.32 * m, color, clamp(m * 1.6) * 0.85 * visible);
      else square(px, py, lerp(s.size, s.tsize, m) * (0.4 + 0.6 * appear), 0.32 * m, color, lerp(s.alpha, 0.9, m) * appear * visible);
    }
    var grow = ease((t - 3.3) / 1.4);
    var appearLast = ease((t - (0.3 + sunSquare.col * 0.07 + sunSquare.row * 0.014)) / 0.35);
    var color = mixc(INK, sun.color, grow);
    ctx.save();
    ctx.shadowColor = rgb(color, 0.55 * grow);
    ctx.shadowBlur = 3 * grow * scale;
    square(sunSquare.x + sun.dx * grow, sunSquare.y + 1 + sun.dy * grow, lerp(sunSquare.size, 40 * sun.scale, grow) * (0.4 + 0.6 * appearLast), ease(grow / 0.7) * 0.5, color, appearLast);
    ctx.restore();
  }

  function setBrush(colors) {
    brush = colors;
    for (var i = 0; i < 3; i++) stops[i].setAttribute("stop-color", hex(colors[i]));
  }
  function paletteAt(f) {
    var n = PALETTES.length, x = clamp(f) * (n - 1), i = Math.min(n - 2, Math.floor(x)), m = ease(x - i);
    return { colors: [0, 1, 2].map(function (j) { return mixc(PALETTES[i].c[j], PALETTES[i + 1].c[j], m); }), seed: PALETTES[m < 0.5 ? i : i + 1].seed };
  }

  // ---- Live market: the sun in the last frame sits where today's market puts it. ------------------------------
  var live = null;
  function liveMood() {
    if (!live) return moodAt(5.5);
    var s = Math.max(-1, Math.min(1, live.change24h / 5));
    var clear = { dx: 0, dy: 0, scale: 1, color: VIOLET };
    return s < 0 ? blendMood(clear, { dx: -12, dy: 36, scale: 0.92, color: MIST }, -s) : blendMood(clear, { dx: 8, dy: -14, scale: 1.08, color: PEACH }, s);
  }
  function moodName(change) { return change <= -1.5 ? "Mist" : change >= 1.5 ? "Bloom" : "Clear"; }
  function readMarket() {
    fetch("https://unchart-weather.parmelia.workers.dev/weather?ids=solana")
      .then(function (r) { return r.json(); })
      .then(function (body) {
        var coin = body.coins && body.coins[0];
        if (!coin) return;
        live = { change24h: coin.change24h };
        var sign = coin.change24h >= 0 ? "+" : "−";
        var pct = sign + Math.abs(coin.change24h).toFixed(1) + "%";
        var name = moodName(coin.change24h);
        liveText.textContent = "SOL " + pct + " · " + name;
        liveDot.style.background = hex(name === "Mist" ? MIST : name === "Bloom" ? PEACH : VIOLET);
        nowLabel.textContent = "Now · SOL " + pct + " in 24 h · market data by CoinGecko";
        nowLine.textContent = "Today, your world is " + (name === "Clear" ? "clear." : "in " + name.toLowerCase() + ".");
      })
      .catch(function () { liveText.textContent = "Market data by CoinGecko"; });
  }

  // ---- Scroll → story. ---------------------------------------------------------------------------------------
  var params = new URLSearchParams(location.search);
  var fixedP = parseFloat(params.get("p")), fixedT = parseFloat(params.get("frame"));
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  function progress() {
    if (!isNaN(fixedP)) return clamp(fixedP);
    var rect = story.getBoundingClientRect();
    return clamp(-rect.top / (rect.height - window.innerHeight));
  }
  var started = performance.now();
  function targets(p) {
    var t, pal = 0;
    if (p < 0.16) {
      t = lerp(0.3, 2.5, p / 0.16);
      if (!reduce && isNaN(fixedP)) t = Math.max(t, Math.min(2.5, 0.3 + (performance.now() - started) / 1000));
    } else if (p < 0.36) t = lerp(2.5, 5.0, (p - 0.16) / 0.2);
    else if (p < 0.58) { t = 5.2; pal = (p - 0.38) / 0.18; }
    else t = lerp(5.2, 10.2, clamp((p - 0.6) / 0.18));
    return { t: t, pal: clamp(pal), live: ease((p - 0.8) / 0.05) };
  }

  var shown = { t: 0.3, pal: 0, live: 0 }, last = performance.now();
  function frame(now) {
    var dt = Math.min(0.1, (now - last) / 1000); last = now;
    var p = progress(), goal = targets(p);
    if (!isNaN(fixedT)) goal = { t: fixedT, pal: 0, live: 0 };
    var k = reduce ? 1 : 1 - Math.exp(-dt * 7);
    shown.t = lerp(shown.t, goal.t, k); shown.pal = lerp(shown.pal, goal.pal, k); shown.live = lerp(shown.live, goal.live, k);

    var palette = paletteAt(shown.pal);
    setBrush(palette.colors);
    seedEl.textContent = "seed " + palette.seed;
    var sun = blendMood(moodAt(shown.t), liveMood(), shown.live);
    var tint = mixc(sun.color, palette.colors[2], 0.25 * clamp(shown.pal * 4));
    draw(shown.t, { dx: sun.dx, dy: sun.dy, scale: sun.scale, color: tint });
    var tm = shown.t;
    moodEl.textContent = tm < 6.6 ? "Clear · a quiet day" : tm < 8.6 ? "Bloom · the token rose" : "Mist · the token fell";

    var ranges = [[-1, 0.14], [0.18, 0.34], [0.38, 0.56], [0.6, 0.78], [0.82, 2]];
    chapters.forEach(function (el, i) {
      var o = window01(p, ranges[i][0], ranges[i][1]);
      el.style.opacity = o.toFixed(3);
      el.style.transform = "translateY(" + ((1 - o) * 14).toFixed(1) + "px)";
      el.style.pointerEvents = o > 0.5 ? "auto" : "none";
      el.setAttribute("aria-hidden", o > 0.5 ? "false" : "true");
    });
    requestAnimationFrame(frame);
  }

  function resize() {
    var dpr = Math.min(window.devicePixelRatio || 1, 2.5);
    var w = Math.round(canvas.clientWidth * dpr), h = Math.round(canvas.clientHeight * dpr);
    if (w && h && (canvas.width !== w || canvas.height !== h)) { canvas.width = w; canvas.height = h; }
  }
  window.addEventListener("resize", resize);
  resize();
  readMarket();
  setInterval(readMarket, 60000);
  requestAnimationFrame(frame);
})();
