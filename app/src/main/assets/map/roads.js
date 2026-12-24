// Finds a way along the streets that the map has loaded, so that trucks do not drive through houses.
// Positions here are [x, y] in meters east and north of an origin.
class Roads {
  constructor(lines, origin) {
    this.origin = origin;
    this.kx = 111320 * Math.cos(origin[1] * Math.PI / 180);
    this.ky = 110574;
    this.nodes = [];
    this.links = [];
    this.byPlace = new Map();
    this.cells = new Map();
    const segments = new Map();
    for (const line of lines) {
      let before = -1;
      for (const point of line) {
        const node = this.node(this.meters(point));
        if (before >= 0 && before !== node) {
          const key = before < node ? before + ',' + node : node + ',' + before;
          if (!segments.has(key)) segments.set(key, {a: before, b: node, cuts: []});
        }
        before = node;
      }
    }
    this.connect([...segments.values()]);
  }

  meters(p) { return [(p[0] - this.origin[0]) * this.kx, (p[1] - this.origin[1]) * this.ky]; }
  degrees(p) { return [p[0] / this.kx + this.origin[0], p[1] / this.ky + this.origin[1]]; }

  node(p) {
    const key = Math.round(p[0]) + ',' + Math.round(p[1]);
    let id = this.byPlace.get(key);
    if (id === undefined) {
      id = this.nodes.push(p) - 1;
      this.links.push([]);
      this.byPlace.set(key, id);
    }
    return id;
  }

  // Calls visit for each 40 m square that the segment may touch.
  squares(p, q, margin, visit) {
    const x1 = Math.floor((Math.min(p[0], q[0]) - margin) / 40), x2 = Math.floor((Math.max(p[0], q[0]) + margin) / 40);
    const y1 = Math.floor((Math.min(p[1], q[1]) - margin) / 40), y2 = Math.floor((Math.max(p[1], q[1]) + margin) / 40);
    for (let x = x1; x <= x2; x++) for (let y = y1; y <= y2; y++) visit(x + ',' + y);
  }

  // Map tiles do not always keep a shared point where two streets meet, so cut the streets there.
  connect(segments) {
    const N = this.nodes, cells = new Map();
    segments.forEach((s, i) => this.squares(N[s.a], N[s.b], 2, key => {
      if (!cells.has(key)) cells.set(key, []);
      cells.get(key).push(i);
    }));
    const touch = (id, s) => {
      if (id === s.a || id === s.b) return;
      const hit = nearest(N[id], N[s.a], N[s.b]);
      if (hit.distance < 1.5) s.cuts.push([hit.k, id]);
    };
    for (const list of cells.values()) {
      for (let i = 0; i < list.length; i++) for (let j = i + 1; j < list.length; j++) {
        const s = segments[list[i]], t = segments[list[j]];
        if (s.a === t.a || s.a === t.b || s.b === t.a || s.b === t.b) continue;
        touch(s.a, t); touch(s.b, t); touch(t.a, s); touch(t.b, s);
        const k = crossing(N[s.a], N[s.b], N[t.a], N[t.b]);
        if (k) {
          const id = this.node(between(N[s.a], N[s.b], k[0]));
          s.cuts.push([k[0], id]);
          t.cuts.push([k[1], id]);
        }
      }
    }
    for (const s of segments) {
      const chain = [s.a, ...s.cuts.sort((p, q) => p[0] - q[0]).map(c => c[1]), s.b];
      for (let i = 1; i < chain.length; i++) if (chain[i] !== chain[i - 1]) this.link(chain[i - 1], chain[i]);
    }
  }

  link(a, b) {
    if (this.links[a].some(l => l[0] === b)) return;
    const length = distance(this.nodes[a], this.nodes[b]);
    this.links[a].push([b, length]);
    this.links[b].push([a, length]);
    this.squares(this.nodes[a], this.nodes[b], 0, key => {
      if (!this.cells.has(key)) this.cells.set(key, []);
      this.cells.get(key).push([a, b]);
    });
  }

  // The nearest place on a street, at most 60 m away.
  snap(p) {
    let best = null;
    this.squares(p, p, 60, key => {
      for (const [a, b] of this.cells.get(key) || []) {
        const hit = nearest(p, this.nodes[a], this.nodes[b]);
        if (hit.distance <= 60 && (!best || hit.distance < best.distance)) best = {a, b, ...hit};
      }
    });
    return best;
  }

  // The shortest way between two places as a list of [lon, lat], or null.
  route(from, to) {
    const start = this.snap(this.meters(from)), end = this.snap(this.meters(to));
    if (!start || !end) return null;
    if (start.a === end.a && start.b === end.b) return [start.point, end.point].map(p => this.degrees(p));
    const limit = distance(start.point, end.point) * 4 + 400;
    const cost = new Map(), back = new Map(), heap = new Heap();
    for (const id of [start.a, start.b]) {
      const d = distance(start.point, this.nodes[id]);
      cost.set(id, d);
      heap.push(d + distance(this.nodes[id], end.point), id);
    }
    const done = new Set();
    while (heap.size) {
      const id = heap.pop();
      if (done.has(id)) continue;
      done.add(id);
      if (id === end.a || id === end.b) {
        const path = [end.point];
        for (let n = id; n !== undefined; n = back.get(n)) path.push(this.nodes[n]);
        path.push(start.point);
        return path.reverse().map(p => this.degrees(p));
      }
      for (const [next, length] of this.links[id]) {
        const d = cost.get(id) + length;
        if (d > limit || d >= (cost.get(next) ?? Infinity)) continue;
        cost.set(next, d);
        back.set(next, id);
        heap.push(d + distance(this.nodes[next], end.point), next);
      }
    }
    return null;
  }
}

class Heap {
  constructor() { this.items = []; }
  get size() { return this.items.length; }
  push(cost, id) {
    const h = this.items;
    let i = h.push([cost, id]) - 1;
    while (i > 0) {
      const up = (i - 1) >> 1;
      if (h[up][0] <= h[i][0]) break;
      [h[up], h[i]] = [h[i], h[up]];
      i = up;
    }
  }
  pop() {
    const h = this.items, top = h[0], last = h.pop();
    if (h.length) {
      h[0] = last;
      for (let i = 0; ;) {
        let low = i;
        for (const c of [2 * i + 1, 2 * i + 2]) if (c < h.length && h[c][0] < h[low][0]) low = c;
        if (low === i) break;
        [h[low], h[i]] = [h[i], h[low]];
        i = low;
      }
    }
    return top[1];
  }
}

function distance(p, q) { return Math.hypot(p[0] - q[0], p[1] - q[1]); }
function between(p, q, k) { return [p[0] + (q[0] - p[0]) * k, p[1] + (q[1] - p[1]) * k]; }

function nearest(p, a, b) {
  const x = b[0] - a[0], y = b[1] - a[1], size = x * x + y * y;
  const k = size ? Math.max(0, Math.min(1, ((p[0] - a[0]) * x + (p[1] - a[1]) * y) / size)) : 0;
  const point = between(a, b, k);
  return {k, point, distance: distance(p, point)};
}

function crossing(a, b, c, d) {
  const x1 = b[0] - a[0], y1 = b[1] - a[1], x2 = d[0] - c[0], y2 = d[1] - c[1], size = x1 * y2 - y1 * x2;
  if (Math.abs(size) < 1e-6) return null;
  const k = ((c[0] - a[0]) * y2 - (c[1] - a[1]) * x2) / size, m = ((c[0] - a[0]) * y1 - (c[1] - a[1]) * x1) / size;
  return k > 0 && k < 1 && m > 0 && m < 1 ? [k, m] : null;
}
