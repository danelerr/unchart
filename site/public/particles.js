// Unchart's field: the whole page sits on a grid of small squares, the brand's "data" before it becomes pigment.
// Each square carries a pigment, laid in soft regions like washes of watercolor, and the pigments follow the weather
// the demo's phone shows: warm on a sunny day, calm on a clear one, grey on a foggy one. A change spreads in a wave
// from the phone, like the color coming back from the sun in the app. The squares
// breathe in slow waves (each one a different size), and the cursor moves through them like a hand through water:
// they part, grow and show their pigment, tinted by today's weather, then spring back home. A click sends a ripple.
// It pauses when the tab is hidden and stays still for people who ask for reduced motion.
(function () {
  "use strict";

  var canvas = document.createElement("canvas");
  canvas.id = "field";
  canvas.setAttribute("aria-hidden", "true");
  document.body.insertBefore(canvas, document.body.firstChild);
  var ctx = canvas.getContext("2d");
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // Eight pigments per weather, taken from the app's palettes. Clear: Sea glass, Terracotta, Indigo dusk, Saffron,
  // Jungle, Rose dawn, Deep ocean, Lilac haze. Sunny: the warm ones, brighter. Foggy: the same washes drained to grey.
  var MOODS = {
    Clear: [[111, 176, 163], [200, 113, 75], [110, 112, 174], [217, 145, 58], [115, 157, 110], [196, 128, 149], [84, 143, 155], [168, 143, 198]],
    Bloom: [[236, 150, 72], [214, 104, 70], [226, 120, 128], [242, 178, 76], [200, 86, 92], [230, 140, 100], [210, 160, 70], [238, 120, 150]],
    Mist: [[150, 160, 172], [128, 136, 150], [170, 166, 176], [138, 152, 162], [116, 124, 140], [160, 168, 180], [146, 140, 156], [132, 146, 154]],
  };
  var PIGMENTS = MOODS.Clear.map(function (c) { return c.slice(); });
  var accent = [240, 138, 75];
  var pigment, byPigment;
  // A change of weather: from these colors to those, in a front that leaves (ox, oy) at time t0.
  var change = null;
  var FRONT = 1.1, FADE = 520; // px per ms of the front, ms each square takes to change
  var dpr = 1, W = 0, H = 0, GAP = 22, R = 170;
  var n = 0, hx, hy, x, y, vx, vy, boost;
  var pointer = { x: -9999, y: -9999, active: false };
  var ripples = [];

  function hexToRgb(hex) {
    var v = parseInt(hex.replace("#", ""), 16);
    return [(v >> 16) & 255, (v >> 8) & 255, v & 255];
  }

  // landing.js tells us the weather the phone shows, and where the phone is.
  window.addEventListener("unchart:weather", function (e) {
    var d = e.detail || {};
    if (d.accent) accent = hexToRgb(d.accent);
    var to = MOODS[d.mood];
    if (!to) return;
    var now = performance.now();
    var from = PIGMENTS.map(function (c, i) { return change ? mixed(i, now) : c.slice(); });
    change = { from: from, to: to, x: d.x || W / 2, y: d.y || H / 3, t0: now };
    PIGMENTS = to.map(function (c) { return c.slice(); });
    // The front pushes the squares a little as it passes, like the click's ripple.
    if (!reduce && n) ripples.push({ x: change.x, y: change.y, t0: now, slow: true });
    if (reduce) { change = null; draw(0); }
  });

  // The color of pigment p at time t during a change, for a square at the change's origin (the far ones wait).
  function mixed(p, t) {
    if (!change) return PIGMENTS[p];
    var f = Math.min(1, Math.max(0, (t - change.t0) / FADE));
    var a = change.from[p], b = change.to[p];
    return [a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f];
  }

  function build() {
    dpr = Math.min(2, window.devicePixelRatio || 1);
    W = window.innerWidth; H = window.innerHeight;
    canvas.width = Math.round(W * dpr); canvas.height = Math.round(H * dpr);
    GAP = W < 700 ? 26 : 24;
    R = W < 700 ? 130 : 190;
    var cols = Math.ceil(W / GAP) + 1, rows = Math.ceil(H / GAP) + 1;
    n = cols * rows;
    hx = new Float32Array(n); hy = new Float32Array(n);
    x = new Float32Array(n); y = new Float32Array(n);
    vx = new Float32Array(n); vy = new Float32Array(n);
    boost = new Float32Array(n);
    pigment = new Uint8Array(n);
    byPigment = PIGMENTS.map(function () { return []; });
    var i = 0;
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++, i++) {
        hx[i] = x[i] = c * GAP + (r % 2) * GAP * 0.5;
        hy[i] = y[i] = r * GAP;
        // Soft regions of one pigment, with a dithered edge where two washes meet.
        var wash = 0.5 + 0.27 * Math.sin(hx[i] * 0.0033 + 1.3) + 0.23 * Math.cos(hy[i] * 0.0041 + hx[i] * 0.0012);
        var grain = ((Math.sin(i * 12.9898) * 43758.5453) % 1 + 1) % 1;
        var p = Math.floor(Math.min(0.999, Math.max(0, wash + (grain - 0.5) * 0.14)) * PIGMENTS.length);
        pigment[i] = p;
        byPigment[p].push(i);
      }
    }
  }

  function step(t) {
    var R2 = R * R, px = pointer.x, py = pointer.y, active = pointer.active;
    for (var k = ripples.length - 1; k >= 0; k--) if (t - ripples[k].t0 > (ripples[k].slow ? 2200 : 1100)) ripples.splice(k, 1);
    for (var i = 0; i < n; i++) {
      var b = 0;
      if (active) {
        var dx = x[i] - px, dy = y[i] - py, d2 = dx * dx + dy * dy;
        if (d2 < R2 && d2 > 0.01) {
          var d = Math.sqrt(d2), f = 1 - d / R;
          var push = f * f * 2.8;
          vx[i] += dx / d * push; vy[i] += dy / d * push;
          b = f * f;
        }
      }
      for (var j = 0; j < ripples.length; j++) {
        var rp = ripples[j], life = rp.slow ? 2200 : 1100, age = (t - rp.t0) / life, rr = rp.slow ? (t - rp.t0) * FRONT : age * 640;
        var ex = x[i] - rp.x, ey = y[i] - rp.y, ed = Math.sqrt(ex * ex + ey * ey) || 1;
        var band = 1 - Math.min(1, Math.abs(ed - rr) / 46);
        if (band > 0) {
          var kick = band * (1 - age) * (rp.slow ? 1.4 : 3.2);
          vx[i] += ex / ed * kick; vy[i] += ey / ed * kick;
          b = Math.max(b, band * (1 - age));
        }
      }
      // Spring home, and home itself drifts in slow swells, so the whole field moves like water.
      var tx = hx[i] + 3.2 * Math.sin(hy[i] * 0.017 + t * 0.0007);
      var ty = hy[i] + 3.2 * Math.cos(hx[i] * 0.015 + t * 0.0006);
      vx[i] += (tx - x[i]) * 0.055; vy[i] += (ty - y[i]) * 0.055;
      vx[i] *= 0.84; vy[i] *= 0.84;
      x[i] += vx[i]; y[i] += vy[i];
      boost[i] += (b - boost[i]) * (b > boost[i] ? 0.35 : 0.06); // light up fast, fade slowly: a wake
    }
  }

  function draw(t) {
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, W, H);
    var slow = t * 0.00055;
    var changing = change && t - change.t0 < Math.hypot(W, H) / FRONT + FADE;
    if (change && !changing) change = null;
    // During a change of weather: each square takes its new color when the front reaches it.
    if (changing) {
      for (var q = 0; q < n; q++) {
        if (boost[q] > 0.04) continue;
        var dq = Math.hypot(hx[q] - change.x, hy[q] - change.y);
        var fq = Math.min(1, Math.max(0, (t - change.t0 - dq / FRONT) / FADE));
        var ca = change.from[pigment[q]], cb = change.to[pigment[q]];
        var wq = 0.55 + 0.45 * Math.sin(hx[q] * 0.012 + slow) * Math.cos(hy[q] * 0.0105 - slow * 0.8);
        var sq = (1.0 + 4.6 * wq * wq) * (1 + 0.8 * Math.sin(fq * Math.PI));
        ctx.fillStyle = "rgba(" + Math.round(ca[0] + (cb[0] - ca[0]) * fq) + "," + Math.round(ca[1] + (cb[1] - ca[1]) * fq) + "," + Math.round(ca[2] + (cb[2] - ca[2]) * fq) + ",0.46)";
        ctx.fillRect(x[q] - sq / 2, y[q] - sq / 2, sq, sq);
      }
    }
    // Pass 1: the calm field, one pigment at a time (one fill color per pass), sizes in slow waves so every square
    // is a little different.
    for (var p = 0; !changing && p < PIGMENTS.length; p++) {
      var c = PIGMENTS[p], list = byPigment[p];
      ctx.fillStyle = "rgba(" + c[0] + "," + c[1] + "," + c[2] + ",0.46)";
      for (var j = 0; j < list.length; j++) {
        var i = list[j];
        if (boost[i] > 0.04) continue;
        var wave = 0.55 + 0.45 * Math.sin(hx[i] * 0.012 + slow) * Math.cos(hy[i] * 0.0105 - slow * 0.8);
        var s = 1.0 + 4.6 * wave * wave;
        ctx.fillRect(x[i] - s / 2, y[i] - s / 2, s, s);
      }
    }
    // Pass 2: the squares the cursor or a ripple touches: bigger, in their own pigment at full strength, tinted by
    // today's weather.
    for (var k = 0; k < n; k++) {
      var bk = boost[k];
      if (bk <= 0.04) continue;
      var w2 = 0.55 + 0.45 * Math.sin(hx[k] * 0.012 + slow) * Math.cos(hy[k] * 0.0105 - slow * 0.8);
      var size = (1.4 + 4.2 * w2 * w2) * (1 + 2.6 * bk);
      var pc = PIGMENTS[pigment[k]], tint = 0.3 * bk;
      var r = Math.round(pc[0] + (accent[0] - pc[0]) * tint), g = Math.round(pc[1] + (accent[1] - pc[1]) * tint), bl = Math.round(pc[2] + (accent[2] - pc[2]) * tint);
      ctx.fillStyle = "rgba(" + r + "," + g + "," + bl + "," + (0.46 + 0.54 * bk).toFixed(3) + ")";
      ctx.fillRect(x[k] - size / 2, y[k] - size / 2, size, size);
    }
  }

  var running = false;
  function loop(t) {
    if (document.hidden) { running = false; return; }
    step(t);
    draw(t);
    requestAnimationFrame(loop);
  }
  function start() { if (!running && !reduce) { running = true; requestAnimationFrame(loop); } }

  // Only a mouse stirs the field. A finger is reading or scrolling the page, so on touch screens the squares just
  // breathe. https://developer.mozilla.org/docs/Web/API/PointerEvent/pointerType
  window.addEventListener("pointermove", function (e) {
    if (e.pointerType !== "mouse") return;
    pointer.x = e.clientX; pointer.y = e.clientY; pointer.active = true;
  }, { passive: true });
  window.addEventListener("pointerdown", function (e) {
    if (e.pointerType !== "mouse") return;
    if (!reduce) ripples.push({ x: e.clientX, y: e.clientY, t0: performance.now() });
  }, { passive: true });
  document.addEventListener("pointerleave", function () { pointer.active = false; });
  window.addEventListener("blur", function () { pointer.active = false; });
  window.addEventListener("resize", function () { build(); if (reduce) draw(0); });
  document.addEventListener("visibilitychange", function () { if (!document.hidden) start(); });

  build();
  if (reduce) draw(0); else start();
})();
