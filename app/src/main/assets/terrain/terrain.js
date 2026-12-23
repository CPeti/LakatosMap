// The 3D map. Driven by map/TerrainMap.kt: it calls N.call(name, argument), and hears back
// through the App object. Every tile, icon and data file comes from the app, never the network.
import { Map as GlMap, setWorkerUrl } from './maplibre-gl.mjs';

const EXAGGERATION = 2;
const PITCH = 60;
const EARTH = 2 * Math.PI * 6378137;
const EMPTY = { type: 'FeatureCollection', features: [] };
const url = path => location.origin + path;

// The 2D map and this one count zoom differently, so they exchange metres per screen pixel
// at the equator instead.
const toZoom = mpp => Math.log2(EARTH / (512 * devicePixelRatio * mpp));
const toMpp = zoom => EARTH / (512 * devicePixelRatio * 2 ** zoom);

setWorkerUrl(url('/maplibre-gl-worker.mjs'));

let map;
let loaded = false;
let shown = false;
let opening;
let rasters = [];
const waiting = [];

const icon = (extra = {}) => ({ 'icon-allow-overlap': true, 'icon-ignore-placement': true, ...extra });
const name = {
  'text-field': ['get', 'name'], 'text-size': 12, 'text-anchor': 'left', 'text-offset': [1.3, 0],
  'text-optional': true, 'text-max-width': 12,
};
const namePaint = { 'text-color': '#1B2A20', 'text-halo-color': '#fff', 'text-halo-width': 1.5 };
const line = { 'line-cap': 'round', 'line-join': 'round' };

function addContent() {
  const geojson = (id, more = {}) => map.addSource(id, { type: 'geojson', data: EMPTY, ...more });
  geojson('caves', { cluster: true, clusterRadius: 50, clusterMaxZoom: 12 });
  geojson('points');
  geojson('selected');
  geojson('route');
  geojson('pins');
  geojson('me');

  const symbol = (id, source, layout, more = {}) => map.addLayer({ id, type: 'symbol', source, layout, ...more });
  map.addLayer({ id: 'route-edge', type: 'line', source: 'route', layout: line, paint: { 'line-color': '#000', 'line-opacity': 0.5, 'line-width': 9 } });
  map.addLayer({ id: 'route-line', type: 'line', source: 'route', layout: line, paint: { 'line-color': '#2D7DD2', 'line-width': 5 } });
  symbol('caves', 'caves', icon({ 'icon-image': ['get', 'icon'], ...name }), { filter: ['!', ['has', 'point_count']], paint: namePaint });
  symbol('clusters', 'caves', icon({ 'icon-image': ['concat', 'cluster|', ['get', 'point_count']] }), { filter: ['has', 'point_count'] });
  symbol('points', 'points', icon({ 'icon-image': ['get', 'icon'], ...name }), { paint: namePaint });
  symbol('selected', 'selected', icon({ 'icon-image': ['get', 'icon'], ...name }), { paint: { ...namePaint, 'text-color': '#B3261E' } });
  symbol('pins', 'pins', icon({ 'icon-image': ['get', 'icon'] }));
  symbol('beam', 'me', icon({
    'icon-image': 'beam', 'icon-rotate': ['get', 'heading'],
    'icon-rotation-alignment': 'map', 'icon-pitch-alignment': 'map',
  }), { filter: ['has', 'heading'] });
  symbol('dot', 'me', icon({ 'icon-image': 'dot' }));
}

async function loadIcon(id) {
  const response = await fetch(url('/icon/' + encodeURIComponent(id)));
  if (!response.ok) return;
  const image = await createImageBitmap(await response.blob());
  if (!map.hasImage(id)) map.addImage(id, image, { pixelRatio: devicePixelRatio });
}

async function onTap(e) {
  const reach = 14;
  const hits = map.queryRenderedFeatures(
    [[e.point.x - reach, e.point.y - reach], [e.point.x + reach, e.point.y + reach]],
    { layers: ['points', 'caves', 'clusters'] },
  );
  // Nearest to the finger, not whichever happens to be drawn last.
  const far = f => { const p = map.project(f.geometry.coordinates); return Math.hypot(p.x - e.point.x, p.y - e.point.y); };
  const hit = hits.sort((a, b) => far(a) - far(b))[0];
  if (!hit) return;
  if (hit.properties.point_count) {
    const zoom = await map.getSource('caves').getClusterExpansionZoom(hit.properties.cluster_id);
    map.easeTo({ center: hit.geometry.coordinates, zoom: zoom + 0.3 });
  } else {
    App.tapped(hit.properties.id);
  }
}

const calls = {
  layers({ list, version }) {
    rasters.forEach(id => { map.removeLayer(id); map.removeSource(id); });
    rasters = list.map((layer, i) => {
      const id = 'raster-' + i;
      map.addSource(id, {
        type: 'raster', tileSize: 256, minzoom: layer.min, maxzoom: layer.max,
        tiles: [url(`/tiles/${layer.id}/{z}/{x}/{y}?v=${version}`)],
      });
      map.addLayer({ id, type: 'raster', source: id, paint: { 'raster-fade-duration': 150 } }, 'route-edge');
      return id;
    });
  },
  // The app keeps the data; the version only makes the address new.
  data({ id, version }) { map.getSource(id).setData(url(`/data/${id}?v=${version}`)); },
  me({ lat, lon, heading }) {
    const properties = heading == null ? {} : { heading };
    map.getSource('me').setData({ type: 'Feature', properties, geometry: { type: 'Point', coordinates: [lon, lat] } });
  },
  move({ lat, lon, minMpp }) {
    opening = null;
    const zoom = minMpp ? Math.max(map.getZoom(), toZoom(minMpp)) : map.getZoom();
    map.easeTo({ center: [lon, lat], zoom, duration: 1000 });
  },
  frame({ west, south, east, north }) {
    opening = null;
    map.fitBounds([[west, south], [east, north]], { pitch: map.getPitch(), bearing: map.getBearing(), duration: 1000, maxZoom: 17 });
  },
  follow({ lat, lon, bearing }) {
    opening = null;
    map.easeTo({ center: [lon, lat], bearing: bearing ?? map.getBearing(), duration: 400 });
  },
  bearing(bearing) { map.easeTo({ bearing, duration: 350 }); },
  flatten() { map.easeTo({ pitch: 0, duration: 450 }); },
};

function start({ lat, lon, mpp, bearing }) {
  opening = { center: [lon, lat], zoom: toZoom(mpp) };
  map = new GlMap({
    container: 'map',
    ...opening,
    bearing,
    maxPitch: 75,
    maxZoom: 18.5,
    attributionControl: false,
    // Full resolution would be 2.6 pixels per point; the difference doesn't show in motion.
    pixelRatio: Math.min(devicePixelRatio, 2),
    style: {
      version: 8,
      sources: {
        dem: { type: 'raster-dem', encoding: 'terrarium', tileSize: 256, maxzoom: 13, tiles: [url('/tiles/terrain/{z}/{x}/{y}')] },
      },
      terrain: { source: 'dem', exaggeration: EXAGGERATION },
      sky: { 'sky-color': '#8fb8d8', 'horizon-color': '#e6eee8', 'fog-color': '#e6eee8', 'sky-horizon-blend': 0.6, 'horizon-fog-blend': 0.6, 'fog-ground-blend': 0.8 },
      layers: [{ id: 'ground', type: 'background', paint: { 'background-color': '#dfe8df' } }],
    },
  });
  map.setMissingStyleImageResolver(loadIcon);
  // Tiles that are missing or can't be fetched are ordinary here: no signal, or outside a layer's area.
  map.on('error', e => console.debug('map: ' + (e.error?.message ?? e)));
  map.on('load', () => {
    addContent();
    loaded = true;
    waiting.splice(0).forEach(([fn, arg]) => calls[fn](arg));
    const show = () => {
      if (shown) return;
      shown = true;
      App.shown();
      // Arriving heights lift the ground towards the camera, which MapLibre counts as zooming in.
      // Unless the map has been sent elsewhere since, go back to the view it was opened with.
      map.easeTo({ pitch: PITCH, duration: 900, ...(opening && { center: opening.center, zoom: opening.zoom }) });
    };
    map.once('idle', show);
    setTimeout(show, 4000);
  });
  map.on('click', onTap);
  map.on('dragstart', () => App.dragged());
  map.on('rotate', e => App.rotated(map.getBearing(), !!e.originalEvent));
  map.on('moveend', () => {
    if (!shown) return;
    const c = map.getCenter();
    App.moved(c.lat, c.lng, toMpp(map.getZoom()));
  });
  map.on('webglcontextlost', () => App.failed('graphics context lost'));
}

window.N = {
  call(fn, arg) {
    if (fn === 'start') {
      try { start(arg); } catch (e) { App.failed(String(e?.message ?? e)); }
    } else if (loaded) calls[fn](arg);
    else waiting.push([fn, arg]);
  },
};
App.ready();
