(function () {
  'use strict';

  var audioCtx = null;
  var lastSoundNonce = 0;
  var lastRollNonce = 0;
  var cpuTimerId = null;
  var arrowResizeObserver = null;

  function getAudioContext() {
    var AudioCtor = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtor) return null;
    if (!audioCtx) audioCtx = new AudioCtor();
    if (audioCtx.state === 'suspended') audioCtx.resume().catch(function () {});
    return audioCtx;
  }

  function playWoodClick(ctx, startTime, freq, volume, duration) {
    var osc = ctx.createOscillator();
    var gain = ctx.createGain();
    osc.type = 'triangle';
    osc.frequency.setValueAtTime(freq, startTime);
    osc.frequency.exponentialRampToValueAtTime(Math.max(60, freq * 0.45), startTime + duration);
    gain.gain.setValueAtTime(0.001, startTime);
    gain.gain.linearRampToValueAtTime(volume, startTime + 0.004);
    gain.gain.exponentialRampToValueAtTime(0.001, startTime + duration);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start(startTime);
    osc.stop(startTime + duration + 0.01);
  }

  function playNoiseBurst(ctx, startTime, duration, centerFreq, volume) {
    var count = Math.max(1, Math.floor(ctx.sampleRate * duration));
    var buffer = ctx.createBuffer(1, count, ctx.sampleRate);
    var data = buffer.getChannelData(0);
    for (var i = 0; i < count; i++) {
      data[i] = (Math.random() * 2 - 1) * Math.exp(-i / (count * 0.35));
    }
    var src = ctx.createBufferSource();
    src.buffer = buffer;
    var filter = ctx.createBiquadFilter();
    filter.type = 'bandpass';
    filter.frequency.setValueAtTime(centerFreq, startTime);
    filter.Q.setValueAtTime(1.8, startTime);
    var gain = ctx.createGain();
    gain.gain.setValueAtTime(volume, startTime);
    gain.gain.exponentialRampToValueAtTime(0.001, startTime + duration);
    src.connect(filter);
    filter.connect(gain);
    gain.connect(ctx.destination);
    src.start(startTime);
    src.stop(startTime + duration + 0.01);
  }

  function playSound(type) {
    var ctx = getAudioContext();
    if (!ctx) return;
    var now = ctx.currentTime;
    if (type === 'diceRoll') {
      [0, 0.055, 0.115, 0.17, 0.235].forEach(function (offset, idx) {
        var t = now + offset;
        playWoodClick(ctx, t, 520 + ((idx * 137) % 340), 0.16 - idx * 0.015, 0.04);
        playNoiseBurst(ctx, t, 0.045, 1600 + idx * 180, (0.16 - idx * 0.015) * 0.75);
      });
    } else if (type === 'move') {
      playWoodClick(ctx, now, 310, 0.22, 0.065);
      playNoiseBurst(ctx, now, 0.035, 950, 0.08);
    } else if (type === 'hit') {
      playWoodClick(ctx, now, 460, 0.28, 0.055);
      playNoiseBurst(ctx, now, 0.06, 1900, 0.2);
      playWoodClick(ctx, now + 0.045, 175, 0.24, 0.09);
    } else if (type === 'bearOff') {
      [523.25, 659.25].forEach(function (freq, idx) {
        var t = now + idx * 0.085;
        var osc = ctx.createOscillator();
        var gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(freq, t);
        gain.gain.setValueAtTime(0.001, t);
        gain.gain.linearRampToValueAtTime(0.18, t + 0.01);
        gain.gain.exponentialRampToValueAtTime(0.001, t + 0.22);
        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(t);
        osc.stop(t + 0.24);
      });
    }
  }

  function syncPlayState() {
    var marker = document.getElementById('jsfPlayState');
    if (!marker) return;

    var soundNonce = parseInt(marker.getAttribute('data-sound-nonce') || '0', 10);
    var soundType = marker.getAttribute('data-sound-type') || '';
    if (soundNonce > lastSoundNonce && soundType) {
      lastSoundNonce = soundNonce;
      playSound(soundType);
    }

    var rollNonce = parseInt(marker.getAttribute('data-roll-nonce') || '0', 10);
    if (rollNonce > lastRollNonce) {
      lastRollNonce = rollNonce;
      var dice = document.querySelectorAll('.board-dice-overlay .graphical-die');
      dice.forEach(function (el, idx) {
        el.classList.remove('die-rolling');
        void el.offsetWidth;
        el.style.animationDelay = (idx * 45) + 'ms';
        el.classList.add('die-rolling');
        window.setTimeout(function () {
          el.classList.remove('die-rolling');
        }, 520);
      });
    }

    if (cpuTimerId !== null) {
      window.clearTimeout(cpuTimerId);
      cpuTimerId = null;
    }
    var autoStep = marker.getAttribute('data-cpu-auto-step') === 'true';
    var delay = parseInt(marker.getAttribute('data-cpu-delay') || '600', 10);
    if (autoStep) {
      cpuTimerId = window.setTimeout(function () {
        cpuTimerId = null;
        var btn = document.querySelector('[data-cpu-step-trigger="true"]');
        if (btn) btn.click();
      }, delay);
    }
  }

  function mergeChainedMoves(moves, points, player) {
    if (!moves || moves.length === 0) return [];
    var raw = moves.map(function (m) {
      return { fromPoint: m.fromPoint, toPoint: m.toPoint };
    });
    if (!player) return raw;

    function isOpponentBlot(pt) {
      if (pt < 0 || pt > 23) return false;
      var val = points[pt] || 0;
      return player === 'WHITE' ? val === -1 : val === 1;
    }

    var cleared = {};
    var chains = [];
    for (var i = 0; i < raw.length; i++) {
      var leg = raw[i];
      var foundIdx = -1;
      for (var j = 0; j < chains.length; j++) {
        var seg = chains[j];
        if (seg.toPoint === leg.fromPoint && seg.toPoint >= 0 && seg.toPoint <= 23 &&
            (!isOpponentBlot(seg.toPoint) || cleared[seg.toPoint])) {
          foundIdx = j;
          break;
        }
      }
      if (foundIdx >= 0) {
        chains[foundIdx] = { fromPoint: chains[foundIdx].fromPoint, toPoint: leg.toPoint };
      } else {
        chains.push({ fromPoint: leg.fromPoint, toPoint: leg.toPoint });
      }
      if (isOpponentBlot(leg.toPoint)) {
        cleared[leg.toPoint] = true;
      }
    }
    return chains;
  }

  function renderAnalysisArrows() {
    var stage = document.querySelector('.analysis-board-stage[data-arrows-json]');
    if (!stage) return;

    var existing = stage.querySelector('.analysis-arrows-svg');
    if (existing) existing.remove();

    var rawMoves = [];
    var points = [];
    try { rawMoves = JSON.parse(stage.getAttribute('data-arrows-json') || '[]'); } catch (e) { rawMoves = []; }
    try { points = JSON.parse(stage.getAttribute('data-board-json') || '[]'); } catch (e) { points = []; }
    var player = stage.getAttribute('data-active-player') || '';
    var tone = stage.getAttribute('data-arrow-tone') || 'best';

    if (!rawMoves.length || !player) return;

    var rect = stage.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;

    var colors = { best: '#22c55e', mistake: '#f59e0b', blunder: '#ef4444' };
    var color = colors[tone] || '#22c55e';
    var markerId = 'jsf-ma-arrow-' + tone;

    function getAnchor(pt, isDest) {
      if (pt === -1) {
        var barEl = stage.querySelector('[data-bar-side="' + player + '"]');
        if (!barEl) return null;
        var br = barEl.getBoundingClientRect();
        return { x: br.left - rect.left + br.width / 2, y: br.top - rect.top + br.height / 2 };
      }
      if (pt === 24) {
        var offEl = stage.querySelector('[data-bearoff-side="' + player + '"]');
        if (!offEl) return null;
        var or = offEl.getBoundingClientRect();
        return { x: or.left - rect.left + or.width / 2, y: or.top - rect.top + or.height / 2 };
      }
      var ptEl = stage.querySelector('[data-point-idx="' + pt + '"]');
      if (!ptEl) return null;
      var pr = ptEl.getBoundingClientRect();
      var isTop = ptEl.getAttribute('data-is-top') === 'true';
      var count = Math.abs(points[pt] || 0);
      var stack = Math.min(Math.max(1, count), 4);
      var offset = Math.min(pr.height * 0.72, 18 + (stack - 1) * 20);
      return {
        x: pr.left - rect.left + pr.width / 2,
        y: isTop ? pr.top - rect.top + offset : pr.bottom - rect.top - offset
      };
    }

    var merged = mergeChainedMoves(rawMoves, points, player);
    var ns = 'http://www.w3.org/2000/svg';
    var svg = document.createElementNS(ns, 'svg');
    svg.setAttribute('class', 'analysis-arrows-svg');
    svg.setAttribute('viewBox', '0 0 ' + rect.width + ' ' + rect.height);
    svg.setAttribute('width', String(rect.width));
    svg.setAttribute('height', String(rect.height));
    svg.setAttribute('aria-hidden', 'true');

    var defs = document.createElementNS(ns, 'defs');
    var marker = document.createElementNS(ns, 'marker');
    marker.setAttribute('id', markerId);
    marker.setAttribute('markerWidth', '9');
    marker.setAttribute('markerHeight', '9');
    marker.setAttribute('refX', '7');
    marker.setAttribute('refY', '4.5');
    marker.setAttribute('orient', 'auto');
    marker.setAttribute('markerUnits', 'strokeWidth');
    var path = document.createElementNS(ns, 'path');
    path.setAttribute('d', 'M 0 0.8 L 8 4.5 L 0 8.2 z');
    path.setAttribute('fill', color);
    path.setAttribute('stroke', '#0f172a');
    path.setAttribute('stroke-width', '0.6');
    marker.appendChild(path);
    defs.appendChild(marker);
    svg.appendChild(defs);

    var counts = {};
    var seen = {};
    merged.forEach(function (s) {
      var k = s.fromPoint + '->' + s.toPoint;
      counts[k] = (counts[k] || 0) + 1;
    });

    merged.forEach(function (seg) {
      var start = getAnchor(seg.fromPoint, false);
      var end = getAnchor(seg.toPoint, true);
      if (!start || !end) return;
      var k = seg.fromPoint + '->' + seg.toPoint;
      var total = counts[k] || 1;
      var idx = seen[k] || 0;
      seen[k] = idx + 1;

      var dx = end.x - start.x;
      var dy = end.y - start.y;
      var len = Math.hypot(dx, dy) || 1;
      var trimEnd = Math.min(10, len * 0.15);
      var nx = -dy / len;
      var ny = dx / len;
      var pOffset = total > 1 ? (idx - (total - 1) / 2) * 11 : 0;

      var x1 = start.x + nx * pOffset;
      var y1 = start.y + ny * pOffset;
      var x2 = end.x - (dx / len) * trimEnd + nx * pOffset;
      var y2 = end.y - (dy / len) * trimEnd + ny * pOffset;

      var bgLine = document.createElementNS(ns, 'line');
      bgLine.setAttribute('x1', String(x1));
      bgLine.setAttribute('y1', String(y1));
      bgLine.setAttribute('x2', String(x2));
      bgLine.setAttribute('y2', String(y2));
      bgLine.setAttribute('stroke', '#0f172a');
      bgLine.setAttribute('stroke-opacity', '0.65');
      bgLine.setAttribute('stroke-width', '6.5');
      bgLine.setAttribute('stroke-linecap', 'round');
      svg.appendChild(bgLine);

      var fgLine = document.createElementNS(ns, 'line');
      fgLine.setAttribute('x1', String(x1));
      fgLine.setAttribute('y1', String(y1));
      fgLine.setAttribute('x2', String(x2));
      fgLine.setAttribute('y2', String(y2));
      fgLine.setAttribute('stroke', color);
      fgLine.setAttribute('stroke-width', '3.5');
      fgLine.setAttribute('stroke-linecap', 'round');
      fgLine.setAttribute('marker-end', 'url(#' + markerId + ')');
      svg.appendChild(fgLine);
    });

    stage.appendChild(svg);

    if (typeof ResizeObserver !== 'undefined') {
      if (arrowResizeObserver) arrowResizeObserver.disconnect();
      arrowResizeObserver = new ResizeObserver(function () {
        if (!document.body.contains(stage)) return;
        window.requestAnimationFrame(renderAnalysisArrows);
      });
      arrowResizeObserver.observe(stage);
    }
  }

  function refreshAll() {
    syncPlayState();
    renderAnalysisArrows();
  }

  document.addEventListener('DOMContentLoaded', refreshAll);

  if (window.faces && window.faces.ajax && window.faces.ajax.addOnEvent) {
    window.faces.ajax.addOnEvent(function (data) {
      if (data.status === 'success') {
        window.requestAnimationFrame(refreshAll);
      }
    });
  } else if (window.jsf && window.jsf.ajax && window.jsf.ajax.addOnEvent) {
    window.jsf.ajax.addOnEvent(function (data) {
      if (data.status === 'success') {
        window.requestAnimationFrame(refreshAll);
      }
    });
  }

  document.addEventListener('keydown', function (e) {
    var tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
    if (tag === 'input' || tag === 'select' || tag === 'textarea') return;
    if (e.key === 'ArrowDown') {
      var nextBtn = document.querySelector('[data-ma-next="true"]');
      if (nextBtn) { e.preventDefault(); nextBtn.click(); }
    } else if (e.key === 'ArrowUp') {
      var prevBtn = document.querySelector('[data-ma-prev="true"]');
      if (prevBtn) { e.preventDefault(); prevBtn.click(); }
    } else if (e.key === 'Escape') {
      var closeBtn = document.querySelector('[data-escape-close="true"]');
      if (closeBtn) closeBtn.click();
    }
  });
})();
