// Unchart hero: pixels to pigment.
//
// The squares are data; the watercolor is your world. A price chart drawn in small ink squares loses its grid:
// in a wave from left to right the squares fall toward the horizon, grow, round off, take the colors of the brush
// and are absorbed by the paint. The chart's last point does not fall: it grows into the sun, which then moves
// through the three moods of the market. At the end the paint breaks back into squares that rebuild the chart,
// so the loop closes without a cut.
(function () {
  "use strict";
  var canvas = document.getElementById("pixels");
  var paint = document.getElementById("paint");
  var caption = document.getElementById("caption");
  var toggle = document.getElementById("toggle");
  if (!canvas || !canvas.getContext) return;
  var ctx = canvas.getContext("2d");
  var W = 240, H = 160;

  var INK = [43, 38, 48], VIOLET = [124, 127, 174], LILAC = [183, 158, 194], PEACH = [232, 183, 155], MIST = [169, 173, 182];

  function clamp(x) { return Math.min(1, Math.max(0, x)); }
  function ease(x) { x = clamp(x); return x * x * (3 - 2 * x); }
  function lerp(a, b, t) { return a + (b - a) * t; }
  function mixc(a, b, t) { return [lerp(a[0], b[0], t), lerp(a[1], b[1], t), lerp(a[2], b[2], t)]; }
  function rgb(c, a) { return "rgba(" + Math.round(c[0]) + "," + Math.round(c[1]) + "," + Math.round(c[2]) + "," + a.toFixed(3) + ")"; }
  function hash(n) { var s = Math.sin(n * 127.1 + 311.7) * 43758.5453; return s - Math.floor(s); }

  // The chart of the logo, and the band of the brushstroke it melts into.
  var chart = [[26, 112], [44, 98], [60, 106], [78, 82], [96, 94], [114, 72], [132, 88], [150, 64], [164, 76], [178, 52]];
  function chartY(x) {
    for (var i = 0; i < chart.length - 1; i++) {
      var a = chart[i], b = chart[i + 1];
      if (x <= b[0]) return lerp(a[1], b[1], (x - a[0]) / (b[0] - a[0]));
    }
    return chart[chart.length - 1][1];
  }
  function bandTop(x) { return 95 + (x - 26) / 190; }
  function bandBottom(x) { return 128 - 6 * (x - 26) / 190; }
  function brushColor(x) {
    var t = clamp((x - 20) / 206);
    return t < 0.55 ? mixc(VIOLET, LILAC, t / 0.55) : mixc(LILAC, PEACH, (t - 0.55) / 0.45);
  }

  var STEP = 6, BASE = 117, COLS = 26;
  var squares = [], sunSquare = null;
  for (var c = 0; c < COLS; c++) {
    var x = 26 + c * (152 / (COLS - 1));
    var rows = Math.max(1, Math.round((BASE - chartY(x)) / STEP) + 1);
    for (var r = 0; r < rows; r++) {
      var depth = rows - 1 - r;
      var t0 = bandTop(x) + 5, t1 = bandBottom(x) - 5;
      var sq = {
        x: x, y: BASE - r * STEP, col: c, row: r,
        size: depth === 0 ? 4.4 : Math.max(2.2, 4.0 - depth * 0.16),
        alpha: depth === 0 ? 1 : Math.max(0.26, 0.9 - depth * 0.075),
        tx: x + (hash(c * 31 + r) - 0.5) * 3.2,
        ty: rows === 1 ? (t0 + t1) / 2 : t1 - (t1 - t0) * (r / (rows - 1)),
        tsize: 4.4 + hash(c * 7 + r * 3) * 1.8,
        delay: c * 0.045 + hash(c * 5 + r) * 0.12,
        rdelay: (COLS - 1 - c) * 0.034 + r * 0.012,
        dip: 2 + hash(c * 13 + r * 17) * 5,
        tail: false,
      };
      if (c === COLS - 1 && depth === 0) sunSquare = sq; else squares.push(sq);
    }
  }
  // The brush's tail, past the end of the chart: squares that only live while the paint forms.
  for (var k = 0; k < 6; k++) {
    var xt = 184 + k * 6;
    for (var q = 0; q < 4; q++) {
      var a0 = bandTop(xt) + 5, a1 = bandBottom(xt) - 6;
      var yt = a1 - (a1 - a0) * (q / 3);
      squares.push({
        x: xt, y: yt, col: COLS + k, row: q, size: 0, alpha: 0.8, tx: xt, ty: yt,
        tsize: 4 + hash(k * 5 + q) * 1.4, delay: (COLS + k) * 0.045, rdelay: (5 - k) * 0.03, dip: 0, tail: true,
      });
    }
  }

  // Timeline, in seconds. The first run builds the chart; then it loops from LOOP_START to LOOP_END.
  var FALL = 2.6, FALL_DUR = 1.2, PAINT_IN = [3.6, 4.9], ABSORB = 3.9, ABSORB_DUR = 0.9, SUN = [3.3, 4.7];
  var RETURN = 10.5, RISE = 10.9, RISE_DUR = 1.1, SUN_BACK = [11.0, 12.1];
  var LOOP_START = 2.0, LOOP_END = 13.0;
  var moods = [
    [0, 0, 0, 1, VIOLET], [6.3, 0, 0, 1, VIOLET], [6.7, 4, -7, 1.04, LILAC], [7.1, 8, -14, 1.08, PEACH], [8.5, 8, -14, 1.08, PEACH],
    [9.3, -12, 36, 0.92, MIST], [10.5, -12, 36, 0.92, MIST], [11.6, 0, 0, 1, VIOLET], [99, 0, 0, 1, VIOLET],
  ];
  function mood(t) {
    var i = 0;
    while (i < moods.length - 2 && t > moods[i + 1][0]) i++;
    var a = moods[i], b = moods[i + 1], m = ease((t - a[0]) / (b[0] - a[0]));
    return { dx: lerp(a[1], b[1], m), dy: lerp(a[2], b[2], m), scale: lerp(a[3], b[3], m), color: mixc(a[4], b[4], m) };
  }
  function label(t) {
    if (t < 3.4) return "THE CHART";
    if (t < 4.7) return "PIXELS TO PIGMENT";
    if (t < 6.7) return "CLEAR · steady market";
    if (t < 8.9) return "BLOOM · market up";
    if (t < 10.7) return "MIST · market down";
    return "THE CHART";
  }

  function square(cx, cy, size, round, color, alpha) {
    if (alpha <= 0.002 || size <= 0.05) return;
    var h = size / 2;
    ctx.fillStyle = rgb(color, alpha);
    ctx.beginPath();
    if (ctx.roundRect) ctx.roundRect(cx - h, cy - h, size, size, Math.min(h, size * round));
    else ctx.rect(cx - h, cy - h, size, size);
    ctx.fill();
  }

  function frame(t) {
    var scale = canvas.width / W;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    ctx.setTransform(scale, 0, 0, scale, 0, 0);

    var paintIn = ease((t - PAINT_IN[0]) / (PAINT_IN[1] - PAINT_IN[0]));
    var paintOut = ease((t - RETURN) / 0.8);
    paint.setAttribute("opacity", (paintIn * (1 - paintOut)).toFixed(3));

    for (var i = 0; i < squares.length; i++) {
      var s = squares[i];
      var appear = s.tail ? 1 : ease((t - (0.3 + s.col * 0.055 + s.row * 0.012)) / 0.35);
      var fall = ease((t - FALL - s.delay) / FALL_DUR);
      var rise = ease((t - RISE - s.rdelay) / RISE_DUR);
      var m = fall * (1 - rise);
      var absorbed = ease((t - ABSORB - s.delay * 0.8) / ABSORB_DUR);
      var released = ease((t - RETURN - s.rdelay * 0.5) / 0.6);
      var visible = 1 - absorbed + absorbed * released;
      var x = lerp(s.x, s.tx, m);
      var y = lerp(s.y, s.ty, m) + Math.sin(m * Math.PI) * s.dip;
      var size = lerp(s.size, s.tsize, m) * (0.4 + 0.6 * appear);
      var color = mixc(INK, brushColor(x), ease(m * 1.15));
      var alpha = s.tail ? clamp(m * 1.6) * 0.85 * visible : lerp(s.alpha, 0.9, m) * appear * visible;
      square(x, y, s.tail ? s.tsize * clamp(m * 1.4) : size, 0.32 * m, color, alpha);
    }

    // The chart's last point becomes the sun.
    var grow = ease((t - SUN[0]) / (SUN[1] - SUN[0])) * (1 - ease((t - SUN_BACK[0]) / (SUN_BACK[1] - SUN_BACK[0])));
    var appearLast = ease((t - (0.3 + sunSquare.col * 0.055 + sunSquare.row * 0.012)) / 0.35);
    var md = mood(t);
    var diameter = lerp(sunSquare.size, 40 * md.scale, grow) * (0.4 + 0.6 * appearLast);
    var color = mixc(INK, md.color, grow);
    ctx.save();
    ctx.shadowColor = rgb(color, 0.55 * grow);
    ctx.shadowBlur = 3 * grow * scale;
    square(sunSquare.x + md.dx * grow, sunSquare.y + 1 + md.dy * grow, diameter, ease(grow / 0.7) * 0.5, color, appearLast);
    ctx.restore();

    caption.textContent = label(t);
  }

  function resize() {
    var dpr = Math.min(window.devicePixelRatio || 1, 2.5);
    var w = Math.round(canvas.clientWidth * dpr), h = Math.round(canvas.clientHeight * dpr);
    if (w && h && (canvas.width !== w || canvas.height !== h)) { canvas.width = w; canvas.height = h; }
  }

  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var playing = !reduce, onScreen = true;
  var start = performance.now(), pausedAt = start, last = reduce ? 5.5 : 0;
  function timeAt(now) {
    var t = (now - start) / 1000;
    return t < LOOP_END ? t : LOOP_START + ((t - LOOP_START) % (LOOP_END - LOOP_START));
  }
  function loop(now) {
    if (playing && onScreen && !document.hidden) { last = timeAt(now); frame(last); }
    requestAnimationFrame(loop);
  }

  window.addEventListener("resize", function () { resize(); frame(last); });
  if ("IntersectionObserver" in window) {
    new IntersectionObserver(function (entries) { onScreen = entries[0].isIntersecting; }).observe(canvas);
  }
  toggle.textContent = playing ? "Pause" : "Play";
  toggle.addEventListener("click", function () {
    var now = performance.now();
    if (playing) { pausedAt = now; } else { start += now - pausedAt; if (reduce && last === 5.5) start = now - 5500; }
    playing = !playing;
    toggle.textContent = playing ? "Pause" : "Play";
  });

  // ?frame=4.4 freezes the hero at that second: handy for stills and for checking each phase.
  var still = parseFloat(new URLSearchParams(location.search).get("frame"));
  if (!isNaN(still)) { playing = false; last = still; toggle.textContent = "Play"; start = performance.now() - still * 1000; pausedAt = performance.now(); }

  resize();
  frame(last);
  requestAnimationFrame(loop);
})();
