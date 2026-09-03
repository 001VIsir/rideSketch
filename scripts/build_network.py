"""Optional graph build from OSM PBF and Skadi HGT files. See docs/data.md.
Requires osmium, numpy, scipy, shapely and contourpy. See docs/data.md for sources.
"""
import gzip
from pathlib import Path
import struct
import sys
from collections import defaultdict

import contourpy
import numpy as np
import osmium
from scipy.ndimage import gaussian_filter
from scipy.sparse import csr_matrix
from scipy.sparse.csgraph import connected_components
from shapely import from_wkb, box, LineString, Polygon

ROOT = Path(__file__).resolve().parents[1]
region = sys.argv[1]
# Bounds are WGS84, the final number is the local metres per degree of longitude.
REGIONS = {
    'westlake': (120.08, 30.19, 120.21, 30.305, 96300),
    'beijing': (116.23, 39.85, 116.49, 40.055, 85300),
    'shanghai': (121.34, 31.14, 121.59, 31.33, 95200),
    'nanning': (108.19, 22.71, 108.50, 22.93, 102600),
}
WEST, SOUTH, EAST, NORTH, LNG_SCALE = REGIONS[region]
bounds = box(WEST, SOUTH, EAST, NORTH)
wkb = osmium.geom.WKBFactory()
layers = defaultdict(list)
points, index, edges = [], {}, []
names = {'': 0}
# Elevations in metres. Smooth the DEM before sampling to reduce building noise.
def read_tile(filename):
    with gzip.open(filename, 'rb') as tile:
        return np.frombuffer(tile.read(), dtype=">i2").reshape((3601, 3601))


dem = read_tile(sys.argv[3])
if region == 'beijing':
    dem = np.vstack((read_tile(sys.argv[4])[:-1], dem))
left, top = round((WEST - int(WEST)) * 3600), round((int(NORTH)+1 - NORTH) * 3600)
rows, cols = round((NORTH-SOUTH)*3600)+1, round((EAST-WEST)*3600)+1
grid = gaussian_filter(dem[top:top+rows, left:left+cols].astype(float), 1.45)


def included(node):
    return node.location.valid() and WEST <= node.lon <= EAST and SOUTH <= node.lat <= NORTH


def vertex(node):
    if node.ref not in index:
        x = (node.lon - WEST) * 3600
        y = (NORTH - node.lat) * 3600
        i, j = min(int(y), rows-2), min(int(x), cols-2)
        h = np.array([1-y+i, y-i]) @ grid[i:i+2, j:j+2] @ np.array([1-x+j, x-j])
        index[node.ref] = len(points)
        points.append((round(node.lon*1e6), round(node.lat*1e6), round(h*10)))
    return index[node.ref]


def add_way(w, road):
    tags = w.tags
    if tags.get('access') in ('no', 'private') or road in ('trunk', 'trunk_link', 'motorway', 'motorway_link'):
        return
    walk = tags.get('foot') not in ('private', 'no') and road != 'cycleway'
    ride = tags.get('bicycle') not in ('no', 'private', 'dismount', 'use_sidepath')
    if road in ('path', 'footway', 'pedestrian', 'steps', 'track'):
        ride = tags.get('bicycle') in ('yes', 'designated', 'permissive') and road != 'steps'
    oneway = tags.get('oneway:bicycle', tags.get('oneway', 'no'))
    weight = {'cycleway': 1, 'service': 1.32, 'primary': 1.35, 'steps': 1.55}.get(road, 1.08)
    name = tags.get('name:zh', tags.get('name', ''))
    road_id = names.setdefault(name, len(names))
    prev = None
    for n in w.nodes:
        if not included(n):
            prev = None
            continue
        k = vertex(n)
        if prev is not None and prev != k:
            for a, b, bike in [(prev, k, ride and oneway != '-1'),
                               (k, prev, ride and oneway not in ('yes', 'true', '1'))]:
                if bike or walk:
                    edges.append((a, b, int(bike)+2*int(walk), round(100*weight), road_id))
        prev = k


def xy(coords):
    return ' '.join(f'{round((x-WEST)*LNG_SCALE)},{round((NORTH-y)*111320)}' for x, y in coords)


def draw(layer, geom):
    if geom.is_empty:
        return
    if isinstance(geom, LineString):
        if geom.length > .00008:
            layers[layer].append('M'+xy(geom.simplify(.000035).coords))
    elif isinstance(geom, Polygon):
        if geom.area > .00000012:
            g = geom.simplify(.000035)
            layers[layer].append('M'+xy(g.exterior.coords)+'Z'+''.join(
                'M'+xy(r.coords)+'Z' for r in g.interiors if Polygon(r).area > .0000001))
    elif hasattr(geom, 'geoms'):
        for part in geom.geoms:
            draw(layer, part)


def land(t):
    if t.get('natural') == 'water' or t.get('waterway') == 'riverbank':
        return 'lake'
    if t.get('leisure') in ('garden', 'park', 'pitch', 'golf_course', 'nature_reserve') or t.get('landuse') in ('grass', 'farmland', 'meadow', 'orchard'):
        return 'park'
    if t.get('landuse') == 'forest' or t.get('natural') in ('wood', 'scrub', 'grassland'):
        return 'forest'
    if t.get('landuse') in ('residential', 'industrial', 'commercial') or t.get('amenity') in ('school', 'university'):
        return 'city'
    if t.get('building'):
        return 'building'


def extract(pbf):
    roads = {'main': 'primary trunk motorway secondary primary_link trunk_link motorway_link',
             'road': 'tertiary secondary_link tertiary_link residential unclassified living_street',
             'small': 'service cycleway', 'trail': 'path track steps pedestrian footway'}
    kinds = {k: layer for layer, keys in roads.items() for k in keys.split()}
    stream = osmium.FileProcessor(pbf).with_locations().with_areas()
    for ob in stream.with_filter(osmium.filter.KeyFilter('highway', 'waterway', 'natural', 'landuse', 'leisure', 'building', 'amenity')):
        t = ob.tags
        if ob.is_area():
            layer = land(t)
            if region != 'westlake' and layer == 'building':
                continue
            if layer and any(included(ring[0]) for ring in ob.outer_rings()):
                g = from_wkb(bytes.fromhex(wkb.create_multipolygon(ob)))
                draw(layer, g if g.within(bounds) else g.buffer(0).intersection(bounds))
        elif ob.is_way() and len(ob.nodes) > 1 and included(ob.nodes[0]):
            kind = t.get('highway')
            layer = kinds.get(kind)
            if layer and t.get('area') != 'yes':
                add_way(ob, kind)
                if t.get('tunnel') != 'yes' and (region == 'westlake' or layer != 'trail'):
                    draw(layer, LineString([(n.lon, n.lat) for n in ob.nodes]))
            elif t.get('waterway') in ('river', 'stream', 'canal'):
                draw('river', LineString([(n.lon, n.lat) for n in ob.nodes]))


def gate_locations(pbf):
    """Conservative extra exclusions for automatically placed leisure loops."""
    gates = set()
    barriers = {'gate', 'lift_gate', 'swing_gate', 'wicket_gate', 'yes', 'fence',
                'block', 'wall', 'turnstile', 'full-height_turnstile', 'kissing_gate'}
    stream = osmium.FileProcessor(pbf, osmium.osm.NODE).with_filter(osmium.filter.KeyFilter('barrier', 'access', 'bicycle'))
    for node in stream:
        t = node.tags
        if not included(node) or t.get('bicycle') in ('yes', 'designated'):
            continue
        if (t.get('barrier') in barriers and t.get('access') != 'yes') or \
                t.get('access') in ('no', 'private', 'customers') or t.get('bicycle') in ('no', 'private', 'dismount'):
            gates.add((round(node.lon*1e6), round(node.lat*1e6)))
    return gates


def mark_gates(flags, coordinates, gates):
    limited = np.array([(x, y) in gates for x, y, *_ in coordinates])
    flags[limited[flags[:, 0]] | limited[flags[:, 1]], 2] |= 4


def graph():
    # Keep only the largest strongly connected component per mode, so snapped
    # endpoints can be reached in both directions, including one-way streets.
    flags = np.array(edges, dtype=np.int32)
    for mode in [1, 2]:
        selected = flags[flags[:, 2] & mode > 0]
        mat = csr_matrix((np.ones(len(selected)), (selected[:, 0], selected[:, 1])), shape=(len(points),)*2)
        _, groups = connected_components(mat, connection='strong')
        mask = groups == np.bincount(groups).argmax()
        flags[~mask[flags[:, 0]] | ~mask[flags[:, 1]], 2] &= ~mode
    flags = flags[flags[:, 2] != 0]
    mark_gates(flags, points, gate_locations(sys.argv[2]))
    buf = bytearray(struct.pack('>ii', len(points), len(flags)))
    for p in points:
        buf.extend(struct.pack('>iih', *p))
    buf.extend(struct.pack('>i', len(names)))
    for name in names:
        b = name.encode()
        buf.extend(struct.pack('>H', len(b)) + b)
    for edge in flags:
        buf.extend(struct.pack('>iiBBH', *edge))
    (ROOT/f'backend/src/main/resources/{region}.bin.gz').write_bytes(gzip.compress(buf, mtime=0))
    print(len(points), 'vertices,', len(flags), 'directed edges')


def svg():
    w, h = round((EAST-WEST)*LNG_SCALE), round((NORTH-SOUTH)*111320)
    s = [f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" preserveAspectRatio="none" fill-rule="evenodd" stroke-linejoin="round" stroke-linecap="round">',
         '<title>RideSketch · © OpenStreetMap contributors, ODbL · Mapzen terrain</title>',
         '<rect width="100%" height="100%" fill="#f4f3ec"/>']

    def path(name, fill='none', stroke='none', width=0, extra=''):
        s.append(f'<g fill="{fill}" stroke="{stroke}" stroke-width="{width}" {extra}>')
        for idx in range(0, len(layers[name]), 100):
            d = ''.join(layers[name][idx:idx+100])
            s.append(f'<path d="{d}"/>')
        s.append('</g>')

    path('city', '#edeee9')
    path('forest', '#c8e5c4')
    path('park', '#c8e9c2')
    contour = contourpy.contour_generator(z=grid, fill_type='OuterOffset')
    for level in (range(40, 380, 20) if region == 'westlake' else []):
        rings, indexes = contour.filled(level, 1000)
        for coords, offsets in zip(rings, indexes):
            if len(coords) < 15:
                continue
            for a,b in zip(offsets, offsets[1:]):
                line = LineString(coords[a:b]).simplify(.48)
                layers[str(level)].append('M'+' '.join(f'{round(x*w/468)},{round(y*h/414)}' for x,y in line.coords)+'Z')
        path(str(level), '#63a97e', '#58956a', 4, 'fill-opacity=".066" stroke-opacity=".21"')
    path('building', '#e3e5df')
    path('river', 'none', '#a7d6f0', 12)
    path('lake', '#a8d8f6', '#99cde7', 4)
    path('trail', 'none', '#fffdf3', 5, 'stroke-opacity=".9"')
    path('small', 'none', 'white', 10)
    path('road', 'none', '#e5e4da', 26)
    path('road', 'none', '#fffefd', 19)
    path('main', 'none', '#e5dcc2', 35)
    path('main', 'none', '#fff8dc', 27)
    (ROOT/'frontend/public').mkdir(exist_ok=True)
    (ROOT/f'frontend/public/{region}.svg').write_text('\n'.join(s+['</svg>']), encoding='utf-8')


def city_labels(pbf):
    """Derive offline map labels from the same extract and packaged graph."""
    import json
    labels, used = [], set()

    def add(name, x, y, kind, zoom, rotation=0):
        if not name or len(name) > 10 or name in used or not (WEST < x < EAST and SOUTH < y < NORTH):
            return
        spacing = 600 if zoom <= 14 else 260
        if any(np.hypot((x-a)*LNG_SCALE, (y-b)*111320*1.3) < spacing for _, a, b, *_ in labels):
            return
        labels.append([name, round(x, 6), round(y, 6), kind, zoom, rotation])
        used.add(name)

    for keys in [('railway',), ('leisure', 'tourism', 'amenity')]:
        stream = osmium.FileProcessor(pbf, osmium.osm.NODE).with_filter(osmium.filter.KeyFilter(*keys))
        for node in stream:
            t = node.tags
            name = t.get('name:zh', t.get('name'))
            if t.get('railway') == 'station':
                add(name, node.lon, node.lat, 'station', 13.2)
            elif t.get('leisure') == 'park' or t.get('tourism') == 'attraction' or t.get('amenity') == 'university':
                add(name, node.lon, node.lat, 'park' if t.get('leisure') == 'park' else 'sight', 14)

    with gzip.open(ROOT/f'backend/src/main/resources/{region}.bin.gz', 'rb') as source:
        count, _ = struct.unpack('>ii', source.read(8))
        nodes = np.frombuffer(source.read(count*10), dtype='>i4,>i4,>i2')
        coords = np.column_stack((nodes['f0'], nodes['f1'])).astype(float)*1e-6
        xy = (coords-[WEST, SOUTH])*[LNG_SCALE, 111320]
        roads = [source.read(struct.unpack('>H', source.read(2))[0]).decode('utf8')
                 for _ in range(struct.unpack('>i', source.read(4))[0])]
        raw = np.frombuffer(source.read(), dtype='>i4,>i4,u1,u1,>u2')
    bike = raw[raw['f2'] & 1 > 0]
    start, end, ids = [bike['f'+str(i)].astype(int) for i in (0,1,4)]
    totals = np.bincount(ids, weights=np.linalg.norm(xy[start]-xy[end], axis=1))
    order = np.argsort(ids)
    offsets = np.searchsorted(ids[order], np.arange(len(roads)+1))
    for k in np.argsort(-totals):
        if totals[k] < 1300 or k == 0:
            continue
        points = start[order[offsets[k]:offsets[k+1]]]
        cloud = xy[points]
        p = points[np.linalg.norm(cloud-cloud.mean(axis=0), axis=1).argmin()]
        dx, dy = np.linalg.eigh(np.cov(cloud.T))[1][:, -1]
        angle = round((-np.degrees(np.arctan2(dy, dx))+90)%180-90)
        add(roads[k], *coords[p], 'street', 14.1 if totals[k]>2900 else 14.85, -89 if abs(angle)>70 else angle)
    data = json.dumps(labels, ensure_ascii=False, separators=(',', ':')).replace('],[', '],\n[')
    (ROOT/f'frontend/src/utils/{region}.json').write_text(data, encoding='utf-8')


if __name__ == '__main__':
    extract(sys.argv[2])
    if '--map-only' not in sys.argv:
        graph()
    svg()
    if region != 'westlake':
        city_labels(sys.argv[2])
