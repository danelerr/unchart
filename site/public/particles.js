// Unchart's field: the whole page sits on a grid of small squares, the brand's "data" before it becomes pigment.
// The squares breathe in slow waves (each one a different size), and the cursor moves through them like a hand
// through water: they part, grow and take the color of today's weather, then spring back home. A click sends a
// ripple. It pauses when the tab is hidden and stays still for people who ask for reduced motion.
(function () {
  "use strict";

  var canvas = document.createElement("canvas");
  canvas.id = "field";
  canvas.setAttribute("aria-hidden", "true");
  document.body.insertBefore(canvas, document.body.firstChild);
  var ctx = canvas.getContext("2d");
  var reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  var INK = [22, 20, 26];
  var accent = [240, 138, 75];
  var dpr = 1, W = 0, H = 0, GAP = 22, R = 170;
  var n = 0, hx, hy, x, y, vx, vy, boost;
  var pointer = { x: -9999, y: -9999, active: false };
  var ripples = [];

  function hexToRgb(hex) {
    var v = parseInt(hex.replace("#", ""), 16);
    return [(v >> 16) & 255, (v >> 8) & 255, v & 255];
  }

  // landing.js tells us today's weather color.
  window.addEventListener("unchart:weather", function (e) { accent = hexToRgb(e.detail); });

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
    var i = 0;
    for (var r = 0; r < rows; r++) {
      for (var c = 0; c < cols; c++, i++) {
        hx[i] = x[i] = c * GAP + (r % 2) * GAP * 0.5;
        hy[i] = y[i] = r * GAP;
      }
    }
  }

  function step(t) {
    var R2 = R * R, px = pointer.x, py = pointer.y, active = pointer.active;
    for (var k = ripples.length - 1; k >= 0; k--) if (t - ripples[k].t0 > 1100) ripples.splice(k, 1);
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
        var rp = ripples[j], age = (t - rp.t0) / 1100, rr = age * 640;
        var ex = x[i] - rp.x, ey = y[i] - rp.y, ed = Math.sqrt(ex * ex + ey * ey) || 1;
        var band = 1 - Math.min(1, Math.abs(ed - rr) / 46);
        if (band > 0) {
          var kick = band * (1 - age) * 3.2;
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
    // Pass 1: the calm field, one color, sizes in slow waves so every square is a little different.
    ctx.fillStyle = "rgba(22, 20, 26, 0.15)";
    for (var i = 0; i < n; i++) {
      if (boost[i] > 0.04) continue;
      var wave = 0.55 + 0.45 * Math.sin(hx[i] * 0.012 + slow) * Math.cos(hy[i] * 0.0105 - slow * 0.8);
      var s = 0.8 + 4.2 * wave * wave;
      ctx.fillRect(x[i] - s / 2, y[i] - s / 2, s, s);
    }
    // Pass 2: the squares the cursor or a ripple touches, bigger and in today's weather color.
    for (var k = 0; k < n; k++) {
      var bk = boost[k];
      if (bk <= 0.04) continue;
      var w2 = 0.55 + 0.45 * Math.sin(hx[k] * 0.012 + slow) * Math.cos(hy[k] * 0.0105 - slow * 0.8);
      var size = (1.4 + 4.2 * w2 * w2) * (1 + 2.6 * bk);
      var r = Math.round(INK[0] + (accent[0] - INK[0]) * bk), g = Math.round(INK[1] + (accent[1] - INK[1]) * bk), bl = Math.round(INK[2] + (accent[2] - INK[2]) * bk);
      ctx.fillStyle = "rgba(" + r + "," + g + "," + bl + "," + (0.15 + 0.75 * bk).toFixed(3) + ")";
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

  window.addEventListener("pointermove", function (e) {
    pointer.x = e.clientX; pointer.y = e.clientY; pointer.active = true;
  }, { passive: true });
  window.addEventListener("pointerdown", function (e) {
    if (!reduce) ripples.push({ x: e.clientX, y: e.clientY, t0: performance.now() });
  }, { passive: true });
  document.addEventListener("pointerleave", function () { pointer.active = false; });
  window.addEventListener("blur", function () { pointer.active = false; });
  window.addEventListener("resize", function () { build(); if (reduce) draw(0); });
  document.addEventListener("visibilitychange", function () { if (!document.hidden) start(); });

  build();
  if (reduce) draw(0); else start();
})();
