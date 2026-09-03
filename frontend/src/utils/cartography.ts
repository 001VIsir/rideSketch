import L from 'leaflet'
import beijing from './beijing.json'
import nanning from './nanning.json'
import shanghai from './shanghai.json'
import type { Region } from './regions'
import { distances, loop, stopIndex } from './format'
import type { Book } from '../api/books'

export const coords = ([lng, lat]: number[]) => L.latLng(lat, lng)
export const extent = L.latLngBounds([30.19, 120.08], [30.305, 120.21])

// Fixed type sizes keep place names readable as the underlying SVG scales.
const labels: [string, number, number, string?, number?, number?][] = [
  ['西 湖', 120.1452, 30.246, 'water'],
  ['西 湖 区', 120.120, 30.276, 'city'],
  ['上 城 区', 120.180, 30.244, 'city'],
  ['西湖风景名胜区', 120.1115, 30.2375, 'area'],
  ['杭州植物园', 120.113, 30.253, 'park'],
  ['浙江大学', 120.113, 30.266, 'school'],
  ['灵隐寺', 120.098, 30.243, 'sight'],
  ['飞来峰', 120.1005, 30.238, 'park', 14.1],
  ['北高峰', 120.093, 30.2515, 'park'],
  ['龙井村', 120.102, 30.2205, 'park'],
  ['满觉陇', 120.1225, 30.2212, 'park'],
  ['杭州动物园', 120.1305, 30.2157, 'park'],
  ['太子湾公园', 120.1385, 30.2255, 'park'],
  ['三潭印月', 120.1408, 30.2394, 'sight'],
  ['孤山', 120.1378, 30.254, 'park'],
  ['宝石山', 120.14, 30.264, 'park'],
  ['岳王庙', 120.1295, 30.257, 'sight', 14.35],
  ['黄龙体育中心', 120.124, 30.271, 'sight'],
  ['武林广场', 120.159, 30.275, 'sight'],
  ['凤起路', 120.162, 30.266],
  ['龙翔桥', 120.160, 30.257, 'station', 14.35],
  ['杭州站', 120.1776, 30.2455, 'station'],
  ['吴山广场', 120.162, 30.239, 'sight'],
  ['河坊街', 120.17, 30.239, '', 14],
  ['胡雪岩故居', 120.169, 30.235, 'sight',14.3],
  ['柳浪闻莺', 120.151, 30.2416, 'park', 14.3],
  ['万松书院', 120.155, 30.225, 'sight'],
  ['复兴街道', 120.161, 30.216], ['望江街道', 120.183, 30.233],
  ['六和塔', 120.1297, 30.1994, 'sight'], ['钱 塘 江',120.158,30.197,'water'],
  ['苏  堤', 120.1343, 30.243, 'street', 13.4, -67],
  ['白  堤', 120.1438, 30.2574, 'street', 14, -49],
  ['北山街', 120.138, 30.2577, 'street', 14.55, -24],
  ['曙光路', 120.123, 30.261, 'street', 13.45, -57],
  ['灵隐路', 120.1102, 30.247, 'street', 13.5, -14],
  ['龙井路', 120.115, 30.232, 'street', 13.6, 57],
  ['虎跑路', 120.1315, 30.221, 'street', 13.5, 62],
  ['南山路', 120.1537, 30.2366, 'street', 14.1, -59],
  ['延安路', 120.1622, 30.248, 'street', 13.6, -86],
  ['中河中路', 120.168, 30.25, 'street', 13.6, -85],
  ['庆春路', 120.178, 30.2596, 'street', 13.6, 5],
  ['西湖大道', 120.171, 30.245, 'street', 13.8, 4],
  ['环城东路', 120.18, 30.254, 'street', 14, -76],
  ['文三路', 120.131, 30.2795, 'street', 14.1, 4],
  ['玉皇山', 120.143, 30.215, 'park'], ['九溪烟树', 120.1085, 30.205, 'park'],
  ['西泠印社', 120.1355, 30.2544, 'sight', 15.5],
  ['西湖文化广场',120.161,30.281,'sight'], ['城隍阁',120.16,30.235,'park',14.5],
  ['中国茶叶博物馆',120.112,30.24,'sight',15],
  ['钱江新城', 120.197,30.243, 'city'], ['三台山', 120.123,30.231,'park',14.3],
]

export function labelLayer(map: L.Map, key: Region['key'] = 'westlake') {
  const places = { westlake: labels, beijing, nanning, shanghai }[key] as typeof labels
  const layer = L.layerGroup().addTo(map)
  const draw = () => {
    layer.clearLayers()
    const bounds = map.getBounds().pad(.18)
    for (const [name, x, y, kind = '', min = 12.6, rotate = 0] of places) {
      if (map.getZoom() < min || !bounds.contains([y,x])) continue
      const span = document.createElement('span')
      span.style.transform = 'translate(-50%,-50%) rotate(' + rotate + 'deg)'
      span.textContent = name
      L.marker([y, x], {
        keyboard: false, interactive: false, pane: 'overlayPane', zIndexOffset: -1000,
        icon: L.divIcon({className: 'map-label ' + kind, iconSize: [0, 0],
          html: span}),
      }).addTo(layer)
    }
  }
  draw()
  map.on('moveend', draw)
  return layer
}

export function stopContent(book: Book, index: number) {
  const first = index === 0
  const last = index === book.stops.length - 1
  const kind = first ? 'start' : last ? 'end' : ''
  const symbol = first ? '起' : last ? '终' : String(index)
  const name = document.createElement('span')
  name.textContent = book.stops[index].name
  const side = book.stops[index].lng < 120.136 && book.provider === 'westlake' ? 'left' : 'right'
  const pos = book.art || /^[-+]?\d+\./.test(name.textContent) ? '' : '<b>' + name.innerHTML + '</b>'
  return '<div class="pin ' + kind + ' ' + side + '"><strong>' + symbol + '</strong>' + pos + '</div>'
}

export function drawLine(layer: L.LayerGroup, book: Book | null, path: number[][], focus: (i: number) => void) {
  layer.clearLayers()
  if (path.length < 2) return
  const points = path.map(coords)
  L.polyline(points, { weight: 10, color: '#fff', opacity: .98, interactive: false }).addTo(layer)
  L.polyline(points, { weight: 6, color: '#2462ff', opacity: 1, interactive: false,
    dashArray: book ? undefined : '10 7', className: 'trail-line' }).addTo(layer)
  if (!book) return
  const d = distances(path)
  const total = d[d.length - 1]
  for (let k = 1; k < 15; k++) {
    const i = d.findIndex(v => v >= k * total / 15)
    if (i <= 0 || book.stops.some((_, j) => Math.abs(d[i] - d[stopIndex(book, j)]) < total / 40)) continue
    const a = Math.atan2(points[i - 1].lat - points[i].lat, (points[i].lng - points[i - 1].lng) * .864)
    L.marker(points[i-1], {keyboard: false, interactive: false, zIndexOffset: -700,
      icon: L.divIcon({ className: 'chevron', iconSize: [8, 8],
        html: '<i style="transform:rotate(' + (a + Math.PI/4) + 'rad)"></i>' }) }).addTo(layer)
  }
  book.stops.forEach((stop, i) => {
    if (i === book.stops.length - 1 && loop(book)) return
    L.marker(points[stopIndex(book, i)], {title: stop.name, riseOnHover: true,
      icon: L.divIcon({className: 'waypoint', iconSize: [0,0], html: stopContent(book, i)})})
      .on('click', () => focus(i)).addTo(layer)
  })
}
