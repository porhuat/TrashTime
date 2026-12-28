// The map page. The Android app calls App.set, App.go, App.choose and App.live.
const DAY = {ground: '#e9e2cd', road: '#8f979b', path: '#d8cfb4', dash: '#ffffff', water: '#7fc4d8', park: '#bcd8a8', text: '#25301f', halo: '#fffdf6', walk: '#1f6fe0',
  pin: '#fffdf6', time: '#25301f', walls: ['#f4a58a', '#f7d58b', '#9ecbd8', '#f3ede0', '#c7b4dc', '#e98f7c']};
const NIGHT = {ground: '#303235', road: '#17181a', path: '#3f4246', dash: '#6d7178', water: '#1f6fa3', park: '#3c6b47', text: '#f5f5f3', halo: '#17181a', walk: '#8cc4ff',
  pin: '#ffffff', time: '#1f2022', walls: ['#585c62', '#666a71', '#4e5157', '#8f7d5a', '#60656d', '#53575d']};
const TEXT = {
  zh: {live: '即時', guess: '推算', soon: '快到了', offline: '地圖需要網路。時間表和提醒不受影響。'},
  en: {live: 'Live', guess: 'By timetable', soon: 'Arriving', offline: 'The map needs the internet. The timetable and reminders still work.'}
};
const ROADS = ['motorway', 'trunk', 'primary', 'secondary', 'tertiary', 'minor', 'service'];
const LIVE_MOVE = 45000;   // ms that a live truck takes to reach its new place
const MAX_TRUCKS = 12;
const EARLY = 10;          // minutes. A truck often waits at the first stop of its round before the time
const MAX_WALK = 5000;     // meters. Farther stops get no way on foot

let lang = 'zh', night = false, saved = [], chosen = -1;
let stops = [], indexOfId = new Map(), runs = new Map(), live = new Map(), roads = null, roadsAt = '';
const shown = new Map();   // the trucks on the screen, by name

// Taiwan is always 8 hours ahead of UTC.
function clock() {
  const t = new Date(Date.now() + 8 * 3600000);
  return {minutes: t.getUTCHours() * 60 + t.getUTCMinutes() + t.getUTCSeconds() / 60, bit: 1 << t.getUTCDay()};
}
const pad = n => String(n).padStart(2, '0');
const hhmm = m => pad(Math.floor(m / 60)) + ':' + pad(m % 60);

// The truck comes within an hour.
function soon() {
  const now = clock(), wait = ['-', ['get', 's'], now.minutes];
  const today = ['==', ['%', ['floor', ['/', ['get', 'm'], now.bit]], 2], 1];
  return ['all', today, ['<=', wait, 60], ['>', ['get', 'e'], Math.floor(now.minutes)]];
}

function paints(C) {
  const kind = ['%', ['floor', ['/', ['to-number', ['id'], 0], 10]], 6];
  return {
    ground: {'background-color': C.ground},
    park: {'fill-color': C.park}, green: {'fill-color': C.park}, water: {'fill-color': C.water}, stream: {'line-color': C.water},
    path: {'line-color': C.path}, road: {'line-color': C.road}, dash: {'line-color': C.dash},
    houses: {'fill-extrusion-color': ['match', kind, 0, C.walls[0], 1, C.walls[1], 2, C.walls[2], 3, C.walls[3], 4, C.walls[4], C.walls[5]]},
    walk: {'line-color': C.walk},
    dots: {'circle-color': C.text},
    names: {'text-color': C.text, 'text-halo-color': C.halo},
    pins: {'text-color': ['case', soon(), '#2a1006', C.time]}
  };
}

function nameField() {
  return lang === 'zh' ? ['get', 'name'] : ['coalesce', ['get', 'name_en'], ['get', 'name:latin'], ['get', 'name']];
}

function layers() {
  const width = (small, large) => ['interpolate', ['exponential', 1.6], ['zoom'], 11, .5, 14, small / 3, 16, small, 18, large];
  const byClass = pick => ['match', ['get', 'class'], ['motorway', 'trunk', 'primary'], pick(3), ['secondary', 'tertiary'], pick(2), pick(1)];
  const roadWidth = ['interpolate', ['exponential', 1.6], ['zoom'],
    11, byClass(n => n * .5), 14, byClass(n => [0, 1.5, 4, 6][n]), 16, byClass(n => [0, 7, 15, 22][n]), 18, byClass(n => [0, 24, 46, 66][n])];
  const real = ['coalesce', ['get', 'render_height'], 5];
  // Many houses in the map data have no real height. They get one of a few low heights.
  const height = ['case', ['<=', real, 5], ['+', 6, ['*', 2.5, ['%', ['floor', ['/', ['to-number', ['id'], 0], 60]], 4]]], ['min', real, 45]];
  const omt = (id, type, layer, more) => ({id, type, source: 'omt', 'source-layer': layer, ...more});
  const pinText = {'text-field': ['get', 't'], 'text-font': ['Noto Sans Bold'], 'icon-image': 'pin', 'icon-text-fit': 'both',
    'icon-text-fit-padding': [3, 7, 9, 7], 'text-anchor': 'bottom', 'text-offset': [0, -.7]};
  const list = [
    {id: 'ground', type: 'background'},
    omt('green', 'fill', 'landcover', {filter: ['match', ['get', 'class'], ['grass', 'wood'], true, false]}),
    omt('park', 'fill', 'park', {filter: ['==', ['geometry-type'], 'Polygon'], paint: {'fill-opacity': .8}}),
    omt('water', 'fill', 'water'),
    omt('stream', 'line', 'waterway', {minzoom: 13, paint: {'line-width': 3}}),
    omt('path', 'line', 'transportation', {minzoom: 15, filter: ['==', ['get', 'class'], 'path'], paint: {'line-width': width(2, 6)}}),
    omt('road', 'line', 'transportation', {filter: ['in', ['get', 'class'], ['literal', ROADS]],
      layout: {'line-cap': 'round', 'line-join': 'round'}, paint: {'line-width': roadWidth}}),
    omt('dash', 'line', 'transportation', {minzoom: 15.5, filter: ['in', ['get', 'class'], ['literal', ROADS.slice(0, 5)]],
      paint: {'line-width': 1.4, 'line-dasharray': [7, 9]}}),
    {id: 'route', type: 'line', source: 'route', layout: {'line-cap': 'round', 'line-join': 'round'},
      paint: {'line-color': '#ffc20e', 'line-width': ['interpolate', ['linear'], ['zoom'], 13, 3, 17, 8]}},
    omt('houses', 'fill-extrusion', 'building', {minzoom: 14.5, filter: ['!', ['has', 'hide_3d']],
      paint: {'fill-extrusion-height': height, 'fill-extrusion-base': ['min', ['coalesce', ['get', 'render_min_height'], 0], 40]}}),
    {id: 'walk', type: 'line', source: 'walk', layout: {'line-cap': 'round', 'line-join': 'round'},
      paint: {'line-width': 6, 'line-dasharray': [.1, 1.7]}},
    {id: 'dots', type: 'circle', source: 'stops', minzoom: 12, maxzoom: 14.5, paint: {'circle-radius': 2, 'circle-opacity': .5}},
    omt('names', 'symbol', 'transportation_name', {minzoom: 14, layout: {'symbol-placement': 'line', 'text-field': nameField(),
      'text-font': ['Noto Sans Regular'], 'text-size': 13}, paint: {'text-halo-width': 1.5}}),
    {id: 'pins', type: 'symbol', source: 'stops', minzoom: 14.5, layout: {...pinText, 'text-size': 14}},
    {id: 'mine', type: 'symbol', source: 'stops', minzoom: 12, filter: ['boolean', false], paint: {'text-color': '#2a2100'},
      layout: {...pinText, 'icon-image': 'pin-yellow', 'text-size': 17, 'text-allow-overlap': true, 'icon-allow-overlap': true}},
    {id: 'chosen', type: 'symbol', source: 'stops', filter: ['boolean', false], paint: {'text-color': '#2a2100'},
      layout: {...pinText, 'icon-image': 'pin-yellow', 'text-size': 21, 'text-allow-overlap': true, 'icon-allow-overlap': true}},
    {id: 'bins', type: 'circle', source: 'bins', layout: {visibility: 'none'}, paint: {'circle-color': '#d9621e',
      'circle-stroke-color': '#ffffff', 'circle-stroke-width': 3, 'circle-radius': ['interpolate', ['linear'], ['zoom'], 11, 3, 15, 9, 17, 12]}},
    {id: 'bin', type: 'circle', source: 'bins', filter: ['boolean', false], layout: {visibility: 'none'},
      paint: {'circle-color': '#d9621e', 'circle-stroke-color': '#ffc20e', 'circle-stroke-width': 6, 'circle-radius': 16}}
  ];
  const colors = paints(night ? NIGHT : DAY);
  return list.map(l => ({...l, paint: {...l.paint, ...colors[l.id]}}));
}

// A speech bubble. The middle parts stretch to fit the time.
function pinImage(color) {
  const c = document.createElement('canvas');
  c.width = 60; c.height = 52;
  const g = c.getContext('2d');
  g.fillStyle = color;
  g.shadowColor = '#0005'; g.shadowBlur = 4; g.shadowOffsetY = 2;
  g.beginPath(); g.roundRect(4, 3, 52, 34, 10); g.moveTo(23, 36); g.lineTo(30, 47); g.lineTo(37, 36); g.fill();
  return g.getImageData(0, 0, 60, 52);
}
const pinShape = {pixelRatio: 2, stretchX: [[15, 22], [38, 45]], stretchY: [[14, 26]], content: [4, 3, 56, 47]};

const empty = {type: 'FeatureCollection', features: []};
let camera = {center: [121.5436, 25.0260], zoom: 16.5};
try { camera = JSON.parse(localStorage.getItem('camera')) || camera; } catch (e) {}

// One missing part of the font must not hide a whole piece of the map.
maplibregl.addProtocol('font', async request => {
  try {
    const answer = await fetch(request.url.replace('font:', 'https:'));
    if (answer.ok) return {data: await answer.arrayBuffer()};
  } catch (e) {}
  return {data: new ArrayBuffer(0)};
});

const map = new maplibregl.Map({
  container: 'map', ...camera, pitch: 52, bearing: -20, maxPitch: 60, minZoom: 10,
  attributionControl: false, localIdeographFontFamily: 'sans-serif',
  style: {
    version: 8, glyphs: 'font://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf',
    sources: {
      omt: {type: 'vector', url: 'https://tiles.openfreemap.org/planet'},
      stops: {type: 'geojson', data: empty}, route: {type: 'geojson', data: empty}, walk: {type: 'geojson', data: empty}, bins: {type: 'geojson', data: empty}
    },
    layers: layers()
  }
});
map.addControl(new maplibregl.AttributionControl({compact: true}), 'bottom-left');
map.on('moveend', () => {
  const c = map.getCenter();
  try { localStorage.setItem('camera', JSON.stringify({center: [c.lng, c.lat], zoom: map.getZoom()})); } catch (e) {}
});

function pinImages() {
  const image = pinImage((night ? NIGHT : DAY).pin);
  if (map.hasImage('pin')) map.updateImage('pin', image); else map.addImage('pin', image, pinShape);
  if (!map.hasImage('pin-soon')) map.addImage('pin-soon', pinImage('#ff7d4d'), pinShape);
  if (!map.hasImage('pin-yellow')) map.addImage('pin-yellow', pinImage('#ffc20e'), pinShape);
}

function repaint() {
  document.body.classList.toggle('night', night);
  if (!map.getLayer('pins')) return;
  pinImages();
  for (const [id, set] of Object.entries(paints(night ? NIGHT : DAY)))
    for (const [key, value] of Object.entries(set)) map.setPaintProperty(id, key, value);
  map.setLayoutProperty('names', 'text-field', nameField());
}

// A stop is pale when its truck has gone, or when no truck comes today.
function fadePins() {
  if (!map.getLayer('pins')) return;
  const now = clock(), today = ['==', ['%', ['floor', ['/', ['get', 'm'], now.bit]], 2], 1];
  const coming = ['all', today, ['>', ['get', 'e'], Math.floor(now.minutes)]];
  for (const id of ['pins', 'mine']) {
    map.setPaintProperty(id, 'text-opacity', ['case', coming, 1, .55]);
    map.setPaintProperty(id, 'icon-opacity', ['case', coming, 1, .5]);
  }
  map.setLayoutProperty('pins', 'icon-image', ['case', soon(), 'pin-soon', 'pin']);
  map.setPaintProperty('pins', 'text-color', paints(night ? NIGHT : DAY).pins['text-color']);
  map.setLayoutProperty('pins', 'symbol-sort-key', ['case', coming, ['get', 's'], ['+', 5000, ['get', 's']]]);
}

function markPins() {
  if (!map.getLayer('pins')) return;
  const mine = saved.filter(i => i !== chosen);
  map.setFilter('mine', ['in', ['get', 'i'], ['literal', mine]]);
  map.setFilter('chosen', ['==', ['get', 'i'], chosen]);
  map.setFilter('pins', ['!', ['in', ['get', 'i'], ['literal', [...mine, chosen]]]]);
}

// Each city has its own file. A city is loaded when the map shows it, or when one of its stops is needed.
let cities = [];             // [{code, south, west, north, east}]
const loading = new Map();   // code -> promise

async function readCities() {
  const lines = (await (await fetch('../cities.tsv')).text()).split('\n').filter(Boolean);
  cities = lines.map(line => {
    const f = line.split('\t');
    return {code: f[0], south: +f[1], west: +f[2], north: +f[3], east: +f[4]};
  });
}

function loadCity(code) {
  if (!loading.has(code)) loading.set(code, readCity(code));
  return loading.get(code);
}

async function readCity(code) {
  const lines = (await (await fetch('../stops/' + code + '.tsv')).text()).split('\n').filter(Boolean);
  for (const line of lines) {
    const f = line.split('\t'), i = stops.length;
    const id = [f[0], f[1], f[2], f[3], f[7]].join('|');
    stops.push({i, line, id, run: [f[0], f[1], f[2]].join('|'), city: f[0],
      at: [+f[6], +f[5]], car: f[13] || '', start: +f[7], end: +f[8], days: f[9] | f[10] | f[11]});
    indexOfId.set(id, i);
  }
  showStops();
}

function showStops() {
  map.getSource('stops').setData({type: 'FeatureCollection', features: stops.filter(s => s.at[1]).map(s => ({
    type: 'Feature', geometry: {type: 'Point', coordinates: s.at},
    properties: {i: s.i, t: hhmm(s.start), s: s.start, e: Math.max(s.end, s.start + 5), m: s.days}
  }))});
  runsDay = 0;
  findSaved();
  lookForNearest();
}

function findSaved() {
  saved = savedIds.map(id => indexOfId.get(id)).filter(i => i !== undefined);
  markPins();
}

function lookAround() {
  const b = map.getBounds(), zoom = map.getZoom();
  const seen = zoom < 11.5 ? [] : cities.filter(c =>
    c.south < b.getNorth() && c.north > b.getSouth() && c.west < b.getEast() && c.east > b.getWest());
  seen.forEach(c => loadCity(c.code));
  if (window.Android) Android.cities(seen.map(c => c.code).join(''));
  lookForNearest();
}

// Tells the app which stop is the nearest to the user, or to the middle of the map.
let nearestTimer = 0;
function lookForNearest() {
  clearTimeout(nearestTimer);
  nearestTimer = setTimeout(() => {
    const c = map.getCenter(), b = map.getBounds();
    const from = me && b.contains(me) ? me : [c.lng, c.lat];
    const flat = Math.cos(from[1] * Math.PI / 180);
    let best = null, least = .03;   // about 3 km
    for (const s of stops) if (s.at[1]) {
      const d = Math.hypot((s.at[0] - from[0]) * flat, s.at[1] - from[1]);
      if (d < least) { least = d; best = s; }
    }
    if (window.Android && Android.nearest) Android.nearest(best ? best.line : '');
  }, 400);
}

// The stops of each truck today, in order of time.
let runsDay = 0;
function buildRuns(bit) {
  if (runsDay === bit) return;
  runsDay = bit;
  runs = new Map();
  for (const s of stops) if (s.days & bit && s.at[1]) {
    if (!runs.has(s.run)) runs.set(s.run, []);
    runs.get(s.run).push(s);
  }
  for (const list of runs.values()) list.sort((a, b) => a.start - b.start);
}

function readRoads() {
  if (map.getZoom() < 14 || !map.areTilesLoaded()) return;
  const c = map.getCenter(), key = c.lng.toFixed(2) + ',' + c.lat.toFixed(2);
  if (key === roadsAt && roads) return;
  const lines = [], paths = [];
  for (const f of map.querySourceFeatures('omt', {sourceLayer: 'transportation', filter: ['in', ['get', 'class'], ['literal', [...ROADS.slice(1), 'path']]]})) {
    const list = f.properties.class === 'path' ? paths : lines;
    if (f.geometry.type === 'LineString') list.push(f.geometry.coordinates);
    else if (f.geometry.type === 'MultiLineString') list.push(...f.geometry.coordinates);
  }
  if (!lines.length) return;
  roads = new Roads(lines, [c.lng, c.lat]);
  roadsAt = key;
  ways.clear();
  walks = null;
  walkLines = [...lines, ...paths];
  drawRoute();
  drawWalk();
}

const ways = new Map();
function way(from, to) {
  const key = from.join() + ' ' + to.join();
  if (!ways.has(key)) ways.set(key, roads && roads.route(from, to));
  return ways.get(key);
}

// Where something is after the share k of a path, and which way it faces.
function along(path, k) {
  const flat = Math.cos(path[0][1] * Math.PI / 180), lengths = [];
  let total = 0;
  for (let i = 1; i < path.length; i++) {
    const d = Math.hypot((path[i][0] - path[i - 1][0]) * flat, path[i][1] - path[i - 1][1]);
    lengths.push(d);
    total += d;
  }
  let left = total * Math.max(0, Math.min(1, k)), i = 0;
  while (i < lengths.length - 1 && left > lengths[i]) left -= lengths[i++];
  const p = path[i], q = path[i + 1] || p, part = lengths[i] ? left / lengths[i] : 0;
  return {lon: p[0] + (q[0] - p[0]) * part, lat: p[1] + (q[1] - p[1]) * part,
    turn: lengths[i] ? Math.atan2((q[0] - p[0]) * flat, -(q[1] - p[1])) : null};
}

// A truck that starts its round soon stands at the first stop.
const waiting = (name, stop) => ({name, car: stop.car, soon: true, from: stop.at, to: stop.at, k: 0});

// Trucks by the timetable: between two stops, a truck is as far along as the time is.
function guessedTrucks(now) {
  const list = [];
  for (const [name, run] of runs) {
    if (now < run[0].start - EARLY || now > run[run.length - 1].end + 1) continue;
    if (now < run[0].start) { list.push(waiting(name, run[0])); continue; }
    let i = run.length - 1;
    while (run[i].start > now) i--;
    const here = run[i], next = run[i + 1];
    if (!next || now <= here.end) { list.push({name, car: here.car, from: here.at, to: next ? next.at : here.at, k: 0}); continue; }
    if (next.start - here.end > 40) {
      if (now >= next.start - EARLY) list.push(waiting(name, next));
      continue;
    }
    list.push({name, car: here.car, from: here.at, to: next.at, k: (now - here.end) / Math.max(.5, next.start - here.end)});
  }
  return list;
}

function liveTrucks() {
  const list = [];
  for (const [city, feed] of live) {
    // Old places are no longer live.
    if (Date.now() - feed.at > 300000) { live.delete(city); continue; }
    for (const [car, t] of feed.trucks)
      list.push({name: city + ' ' + car, live: true, car, from: t.from, to: t.to, k: (Date.now() - t.since) / LIVE_MOVE});
  }
  return list;
}

// Not every truck sends its place. One by the timetable stays, unless a live truck is near it.
const LIVE_NEAR = 800;   // meters
function allTrucks(now) {
  const real = liveTrucks();
  return [...guessedTrucks(now).filter(g => !live.has(g.name[0]) ||
    !real.some(t => t.name[0] === g.name[0] && metersAlong([g.from, t.to]) < LIVE_NEAR)), ...real];
}

function moveTrucks(step) {
  if (!stops.length || !map.getLayer('trucks')) return;
  const now = clock();
  buildRuns(now.bit);
  const wanted = new Map();
  if (map.getZoom() >= 13.5 && !binsOn) {
    const box = map.getBounds(), c = map.getCenter();
    const far = t => Math.hypot(t.from[0] - c.lng, t.from[1] - c.lat);
    allTrucks(now.minutes)
      .filter(t => box.contains(t.from) || box.contains(t.to))
      .sort((a, b) => far(a) - far(b)).slice(0, MAX_TRUCKS)
      .forEach(t => wanted.set(t.name, t));
  }
  for (const [name, t] of shown) if (!wanted.has(name)) { t.tag.remove(); shown.delete(name); }
  for (const [name, t] of wanted) {
    const same = t.from[0] === t.to[0] && t.from[1] === t.to[1];
    const place = along(way(t.from, t.to) || (same ? [t.from] : [t.from, t.to]), t.k);
    let s = shown.get(name);
    if (!s) {
      const label = document.createElement('div');
      s = {lon: place.lon, lat: place.lat, turn: place.turn ?? 0, tag: new maplibregl.Marker({element: label, offset: [0, -46]})};
      s.tag.setLngLat([s.lon, s.lat]).addTo(map);
      shown.set(name, s);
    }
    const jump = Math.hypot(place.lon - s.lon, place.lat - s.lat) > .005, ease = jump ? 1 : Math.min(1, step * 2);
    s.lon += (place.lon - s.lon) * ease;
    s.lat += (place.lat - s.lat) * ease;
    if (place.turn !== null) {
      const d = place.turn - s.turn;
      s.turn += Math.atan2(Math.sin(d), Math.cos(d)) * Math.min(1, step * 3);
    }
    const el = s.tag.getElement(), text = TEXT[lang][t.live ? 'live' : t.soon ? 'soon' : 'guess'] + (t.car ? ' ' + t.car : '');
    if (el.textContent !== text) el.textContent = text;
    el.classList.add('tag');
    el.classList.toggle('live', !!t.live);
    s.tag.setLngLat([s.lon, s.lat]);
  }
}

// The yellow line: today's way of the truck that serves the chosen stop.
function drawRoute() {
  const source = map.getSource('route');
  if (!source) return;
  const parts = [], run = chosen >= 0 && runs.get(stops[chosen].run);
  if (run && roads) for (let i = 1; i < run.length; i++) {
    const path = way(run[i - 1].at, run[i].at);
    if (path) parts.push(path);
  }
  source.setData({type: 'Feature', properties: {}, geometry: {type: 'MultiLineString', coordinates: parts}});
}

// The blue dots: the way on foot from the user to the chosen stop.
// People can also use small paths, so this has its own set of streets.
let me = null, walks = null, walkLines = [];

function metersAlong(path) {
  const flat = Math.cos(path[0][1] * Math.PI / 180);
  let total = 0;
  for (let i = 1; i < path.length; i++)
    total += Math.hypot((path[i][0] - path[i - 1][0]) * flat * 111320, (path[i][1] - path[i - 1][1]) * 110574);
  return total;
}

function chosenPlace() {
  if (binsOn) return bins[bin] ? bins[bin].at : null;
  const stop = stops[chosen];
  return stop && stop.at[1] ? stop.at : null;
}

function drawWalk() {
  const source = map.getSource('walk'), to = chosenPlace();
  if (!source) return;
  let path = [], meters = -1, streets = false;
  if (me && to) {
    path = [me, to];
    meters = metersAlong(path);
    if (meters < 20) streets = true;
    else if (meters < MAX_WALK) {
      if (!walks && walkLines.length) walks = new Roads(walkLines, me);
      const found = walks && walks.route(me, to);
      if (found) {
        path = [me, ...found, to];
        meters = metersAlong(path);
        streets = true;
      }
    } else path = [];
  }
  source.setData({type: 'Feature', properties: {}, geometry: {type: 'LineString', coordinates: path}});
  if (window.Android && Android.walk) Android.walk(Math.round(meters), streets);
}

// The bins for old clothes. While they are on the map, the garbage stops are not.
let bins = [], bin = -1, binsOn = false;

async function showBins(on) {
  if (on && !bins.length) {
    const lines = (await (await fetch('../clothes.tsv')).text()).split('\n').filter(Boolean);
    bins = lines.map(line => { const f = line.split('\t'); return {line, at: [+f[5], +f[4]]}; });
    map.getSource('bins').setData({type: 'FeatureCollection', features: bins.map((b, i) => ({
      type: 'Feature', geometry: {type: 'Point', coordinates: b.at}, properties: {i}}))});
  }
  binsOn = on;
  for (const id of ['bins', 'bin']) map.setLayoutProperty(id, 'visibility', on ? 'visible' : 'none');
  for (const id of ['dots', 'pins', 'mine', 'chosen', 'route']) map.setLayoutProperty(id, 'visibility', on ? 'none' : 'visible');
  if (!on) { chooseBin(-1); return; }
  const c = map.getCenter(), from = me || [c.lng, c.lat];
  let best = -1, least = Infinity;
  bins.forEach((b, i) => { const d = metersAlong([from, b.at]); if (d < least) { least = d; best = i; } });
  chooseBin(best);
  // Show the user and the bin together, or only the bin when it is far.
  if (me && least < 1500) App.showMe(); else App.go(bins[best].at[1], bins[best].at[0]);
}

function chooseBin(i) {
  bin = i;
  map.setFilter('bin', ['==', ['get', 'i'], i]);
  drawWalk();
  if (binsOn && window.Android && Android.bin) Android.bin(bins[i] ? bins[i].line : '');
}

// While guiding, the map keeps the user in the middle and turns so that ahead is up.
let guiding = false, lastCenter = null;

function follow() {
  if (!guiding || !me) return;
  let bearing = App.turn;
  if (bearing === undefined) bearing = map.getBearing();   // a phone without a compass
  const off = Math.abs(((bearing - map.getBearing()) % 360 + 540) % 360 - 180);
  if (lastCenter === me && off < 2) return;
  lastCenter = me;
  map.easeTo({center: me, bearing, zoom: 17.6, pitch: 55, offset: [0, 90], duration: 300, easing: t => t});
}
setInterval(follow, 260);

function stopGuide() {
  if (!guiding) return;
  guiding = false;
  if (window.Android && Android.stopGuide) Android.stopGuide();
}

function choose(i) {
  chosen = i;
  if (i < 0) stopGuide();
  markPins();
  drawRoute();
  drawWalk();
}

map.getCanvas().addEventListener('webglcontextrestored', () => {
  if (window.Android && Android.lost) Android.lost();
});

let before = 0;
function frame(time) {
  requestAnimationFrame(frame);
  if (time - before < 33) return;
  const step = Math.min(.1, (time - before) / 1000);
  before = time;
  moveTrucks(step);
  if (shown.size) map.triggerRepaint();
}

// The stops show up even if the streets are slow or missing.
map.once('style.load', async () => {
  repaint();
  map.addLayer(truckLayer(() => [...shown.values()]), 'dots');
  await readCities();
  lookAround();
  map.on('moveend', lookAround);
  savedIds.forEach(id => loadCity(id[0]));
  if (waitingFor) App.choose(waitingFor);
  fadePins();
  setInterval(fadePins, 60000);
  setInterval(readRoads, 1500);
  requestAnimationFrame(frame);
});
map.on('dragstart', stopGuide);
for (const kind of ['dragstart', 'zoomstart'])
  map.on(kind, e => { if (e.originalEvent && window.Android && Android.touched) Android.touched(); });
map.on('rotatestart', e => { if (e.originalEvent) stopGuide(); });
map.on('click', e => {
  const near = 8, box = [[e.point.x - near, e.point.y - near], [e.point.x + near, e.point.y + near]];
  if (binsOn) {
    const tapped = map.queryRenderedFeatures(box, {layers: ['bin', 'bins']})[0];
    if (tapped) chooseBin(tapped.properties.i);
    return;
  }
  const hit = map.queryRenderedFeatures(box, {layers: ['chosen', 'mine', 'pins']})[0];
  choose(hit ? hit.properties.i : -1);
  if (window.Android) Android.pick(hit ? stops[hit.properties.i].line : '');
});
// Once some streets are here, an error in one piece of the map is not worth a message.
let streets = false;
map.on('sourcedata', e => {
  if (streets || e.sourceId !== 'omt' || !e.tile) return;
  streets = true;
  document.getElementById('offline').hidden = true;
});
map.on('error', e => {
  console.warn(e.error && e.error.message);
  if (streets) return;
  problem(navigator.onLine ? 'Map error: ' + (e.error && e.error.message) : TEXT[lang].offline);
});
addEventListener('online', () => location.reload());

let savedIds = [], waitingFor = '';
const App = {
  set(s) {
    const look = s.lang !== lang || s.night !== night;
    ({lang, night} = s);
    savedIds = s.saved;
    if (cities.length) savedIds.forEach(id => loadCity(id[0]));
    document.body.style.setProperty('--bottom', s.bottom + 'px');
    map.setPadding({top: s.top, bottom: s.bottom, left: 0, right: 0});
    if (look) repaint();
    findSaved();
  },
  go(lat, lon) { map.jumpTo({center: [lon, lat], zoom: Math.max(16.5, map.getZoom())}); },
  here(lat, lon) {
    if (!App.dot) {
      const el = document.createElement('div');
      el.className = 'me';
      el.append(document.createElement('i'));
      App.dot = new maplibregl.Marker({element: el, rotationAlignment: 'map', pitchAlignment: 'map'});
      if (App.turn !== undefined) App.facing(App.turn);
    }
    App.dot.setLngLat([lon, lat]).addTo(map);
    const moved = !me || metersAlong([me, [lon, lat]]) > 4;
    if (!moved) return;
    me = [lon, lat];
    drawWalk();
    lookForNearest();
  },
  // Which way the phone faces, in degrees from north.
  facing(degrees) {
    App.turn = degrees;
    if (!App.dot) return;
    App.dot.setRotation(degrees);
    App.dot.getElement().classList.add('faces');
  },
  bins(on) { if (map.getLayer('bins')) showBins(on); else map.once('load', () => showBins(on)); },
  guide(on) {
    guiding = on;
    lastCenter = null;
    follow();
  },
  showMe() {
    if (!me) return;
    const to = chosenPlace();
    if (to && metersAlong([me, to]) < 1500) {
      const bounds = new maplibregl.LngLatBounds(me, me).extend(to);
      map.fitBounds(bounds, {padding: 70, maxZoom: 17.5, bearing: map.getBearing(), animate: false});
    } else App.go(me[1], me[0]);
  },
  async choose(id) {
    waitingFor = id;
    if (!cities.length) return;
    if (id) await loadCity(id[0]);
    if (waitingFor === id) choose(indexOfId.get(id) ?? -1);
  },
  // A position that the phone looked up from the address.
  async place(id, lat, lon) {
    if (!cities.length) return;
    await loadCity(id[0]);
    const stop = stops[indexOfId.get(id)];
    if (!stop) return;
    stop.at = [lon, lat];
    showStops();
    drawWalk();
  },
  // list: [[car, lat, lon]], the newest places of the trucks of one city.
  live(city, list, at) {
    const old = live.get(city)?.trucks || new Map();
    live.set(city, {at: at || Date.now(), trucks: new Map(list.map(([car, lat, lon]) => {
      const to = [lon, lat], was = old.get(car);
      if (was && was.to[0] === lon && was.to[1] === lat) return [car, was];
      return [car, {from: was ? was.to : to, to, since: Date.now()}];
    }))});
  }
};
window.App = App;
