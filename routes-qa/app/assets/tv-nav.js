/* Geometry, scope memory and remote dispatch. No DOM dependency. */
(function (g, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else g.LiteFlixTVNav = api;
})(typeof window === 'undefined' ? globalThis : window, function () {
  'use strict';
  const dirs = new Set(['left', 'right', 'up', 'down']);
  const valid = (r) => r && ['left', 'right', 'top', 'bottom'].every((k) => Number.isFinite(r[k]))
    && r.left < r.right && r.top < r.bottom;
  const center = (r, a, b) => (r[a] + r[b]) / 2;
  const gap = (al, ar, bl, br) => Math.max(0, al - br, bl - ar);
  function findNext(origin, candidates, dir) {
    if (!valid(origin) || !dirs.has(dir)) return null;
    const vertical = dir === 'up' || dir === 'down';
    const [a, b, c, d] = vertical ? ['top', 'bottom', 'left', 'right'] : ['left', 'right', 'top', 'bottom'];
    const positive = dir === 'right' || dir === 'down';
    let best = null;
    for (const item of candidates) {
      const r = item.rect;
      if (!valid(r)) continue;
      const advance = (center(r, a, b) - center(origin, a, b)) * (positive ? 1 : -1);
      if (advance < 1.5) continue;
      const cross = Math.abs(center(r, c, d) - center(origin, c, d));
      const lateralGap = gap(r[c], r[d], origin[c], origin[d]);
      const overlaps = Math.min(r[d], origin[d]) - Math.max(r[c], origin[c]) > 1;
      // Wide episode buttons must not lose focus to a diagonal action on larger TVs.
      if (!vertical && !overlaps) continue;
      const axialGap = Math.max(0, positive ? r[a] - origin[b] : origin[a] - r[b]);
      const score = axialGap + advance * .35 + lateralGap * 1.8 + cross * .22 + (overlaps ? 0 : 26);
      if (!best || score < best.score) best = { item, score };
    }
    return best ? best.item : null;
  }
  function createController(adapter) {
    const memory = new Map();
    const enabled = () => adapter.enabled === true;
    function state() { return adapter.state(); }
    function remember(scope, item) {
      if (!item || !item.key) return;
      memory.delete(scope);
      memory.set(scope, item.key);
      if (memory.size > 80) memory.delete(memory.keys().next().value);
    }
    function current(frame) {
      const focused = frame.items.find((x) => x.focused);
      if (focused) { remember(frame.scope, focused); return focused; }
      return null;
    }
    function focus(frame, item) {
      if (!item) return false;
      adapter.focus(item);
      remember(frame.scope, item);
      return true;
    }
    function recover(frame) {
      return focus(frame, frame.items.find((i) => i.key === memory.get(frame.scope)) ||
        frame.items.find((i) => i.entry) || frame.items[0]);
    }
    return {
      refresh() {
        if (!enabled()) return false;
        const frame = state();
        return !!current(frame) || recover(frame);
      },
      key(name) {
        if (!enabled()) return false;
        if (name === 'back') {
          if (!adapter.back()) return false;
          adapter.defer();
          return true;
        }
        if (name === 'media') return !!(adapter.media && adapter.media());
        if (!dirs.has(name) && name !== 'activate') return false;
        const frame = state();
        const active = current(frame);
        if (!active) { recover(frame); return true; }
        if (name === 'activate') {
          adapter.activate(active);
          adapter.defer();
          return true;
        }
        const next = findNext(active.rect, frame.items.filter((i) => i !== active), name);
        if (next) focus(frame, next);
        return true;
      }
    };
  }
  return { findNext, createController };
});
