<script setup lang="ts">
import { computed, nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { Search, Layers, Plus, Minus, Scan, X, ChevronDown, Check, MapPin, MapPinned, Map, Satellite, Settings2 } from 'lucide-vue-next'
import { type Book, type Place, type Provider } from '../api/books'
import { regionAt, regions } from '../utils/regions'
import { coords, drawLine, labelLayer } from '../utils/cartography'
import { stopIndex } from '../utils/format'
import { tileUrl, type TileStyle } from '../utils/tianditu'
import { geocode, type MapConfig } from '../api/map'
import MapSettings from './MapSettings.vue'
import HeightProfile from './HeightProfile.vue'

const props = defineProps<{ center: string; config: MapConfig; book: Book | null; pattern?: number[][]; provider: Provider; places: Place[]; picking: boolean }>()
const emit = defineEmits<{ city: [value: string]; provider: [value: Provider]; token: [value: string]; select: [value: string, action?: 'from'|'via'|'to']; edit: [index: number] }>()
const host = ref<HTMLElement>()
const chart = ref(true)
const search = ref('')
const menu = ref(false)
const suggestions = ref(false)
const picked = ref('')
const mapError = ref('')
const searching = ref(false)
const path = computed(() => props.pattern || props.book?.path || [])
const hasChart = computed(() => !!props.book?.elevations?.length)

let map: L.Map | undefined
const settings = ref(false)
const style = ref<TileStyle>('vec')
const online = computed(() => props.provider === 'tianditu')
const area = computed(() => {
  if (!online.value) return regions.find(r => r.key === 'westlake')
  if (props.config.webToken) return undefined
  const first = path.value[0] || props.center.split(',').map(Number)
  const r = regionAt(first)
  return r && path.value.every(xy => regionAt(xy) === r) ? r : undefined
})
const list = computed(() => online.value ? [] : props.places.filter(p => p.name.includes(search.value.trim())).slice(0, 6))
const styleName = computed(() => style.value === 'img' ? '天地图 · 影像' : '天地图 · 矢量')
const tileError = ref('')
let names: L.Layer | undefined
let routeLayer: L.LayerGroup
let hoverMarker: L.CircleMarker | undefined
let observer: ResizeObserver
let generation = 0
const labels = ref(true)

function fit() {
  if (!map || !path.value.length) return
  const mobile = host.value!.clientWidth < 650
  const bottom = hasChart.value && chart.value ? (mobile ? 109 : 178) : 44
  map.fitBounds(L.latLngBounds(path.value.map(coords)), {
    paddingTopLeft: [mobile ? 54 : 127, mobile ? 61 : 86],
    paddingBottomRight: [mobile ? 54 : 135, bottom + (mobile ? 14 : 26)],
    maxZoom: 16.5, animate: false,
  })
}
function zoom(n: number) {
  if (map) map.setZoom(map.getZoom() + n * .5)
}
function hover(i: number) {
  hoverMarker?.remove()
  if (!map || !path.value[i]) return
  hoverMarker = L.circleMarker(coords(path.value[i]), {
    color: 'white', weight: 3, fillColor: '#172964', fillOpacity: 1, radius: 7, interactive: false,
  }).addTo(map)
}
function focus(i: number) {
  if (!props.book) return
  const xy = path.value[stopIndex(props.book, i)]
  map?.panTo(coords(xy))
  hover(stopIndex(props.book, i))
}
defineExpose({ focus, fit })
function pick(xy: number[]) {
  const value = xy.map(n => n.toFixed(6)).join(',')
  if (props.picking) return emit('select', value)
  picked.value = value
  suggestions.value = menu.value = false
  if (map) {
    hoverMarker?.remove()
    hoverMarker = L.circleMarker(coords(xy), {color: '#235ff5', weight: 2, radius: 7, fillOpacity: .6}).addTo(map)
  }
}
function closePoint() {
  picked.value = ''
  hover(-1)
}
function choose(action: 'from'|'via'|'to') {
  emit('select', picked.value, action)
  closePoint()
}
async function locate(name: string) {
  if (!name.trim()) return
  const id = generation
  searching.value = true
  mapError.value = ''
  suggestions.value = false
  try {
    let xy = name.split(/[,，]/).map(Number)
    if (xy.length !== 2 || !xy.every(Number.isFinite)) {
      const place = props.places.find(p => p.name.includes(name))
      if (props.provider === 'westlake' || place) {
        if (!place) throw new Error('未收录此地点，可在图上选点或切换天地图')
        name = place.name
        xy = [place.lng, place.lat]
      } else {
        const [place] = await geocode(name)
        if (!place) throw new Error('未找到此地点')
        xy = place.location.split(',').map(Number)
      }
    }
    if (area.value && regionAt(xy) !== area.value) throw new Error('超出' + area.value.name + '离线地图范围')
    if (id !== generation) return
    if (Math.abs(xy[0]) > 180 || Math.abs(xy[1]) > 85) throw new Error('坐标超出地图范围')
    map?.setView(coords(xy), Math.max(map.getZoom(), 14))
    if (props.picking) emit('select', name)
    else {
      pick(xy)
      picked.value = name
    }
    search.value = ''
  } catch (e) {
    if (id === generation) mapError.value = (e as Error).message
  } finally { searching.value = false }
}
function draw() {
  closePoint()
  if (map) {
    drawLine(routeLayer, props.book, path.value, i => emit('edit', i))
    fit()
  }
}
function destroy() {
  generation++
  map?.remove()
  map = undefined
  names = undefined
}
function setLayer(next: TileStyle) {
  menu.value = false
  style.value = next
  if (!props.config.webToken) {
    settings.value = true
    return
  }
  emit('provider', 'tianditu')
}
function applyToken(token: string) {
  settings.value = false
  emit('token', token)
  const region = regionAt(path.value[0] || props.center.split(',').map(Number))
  emit('provider', token || region?.key !== 'westlake' ? 'tianditu' : 'westlake')
}
function mount() {
  destroy()
  const id = generation
  mapError.value = tileError.value = search.value = ''
  menu.value = false
  labels.value = true
  const el = document.createElement('div')
  el.className = 'map-canvas'
  host.value!.replaceChildren(el)
  const local = area.value
  const [west,south,east,north] = local?.bounds ?? [-180,-85,180,85]
  const bounds = L.latLngBounds([south,west],[north,east])
  const center = coords((local?.center || props.center).split(',').map(Number))
  const instance = L.map(el, {
    zoomControl: false, attributionControl: false, zoomSnap: .05, zoomDelta: .5, minZoom: local ? 11.6 : 3,
    maxZoom: local ? 17 : 18, maxBounds: local ? bounds.pad(.23) : undefined, maxBoundsViscosity: 1, zoomAnimation: false,
  }).setView(center, 14)
  map = instance
  if (local) {
    L.imageOverlay('/' + local.key + '.svg', bounds, {pane: 'tilePane'}).addTo(instance)
    names = labelLayer(instance, local.key)
  } else if (props.config.webToken) {
    const tiles = (layer: TileStyle | 'cva' | 'cia', zIndex: number) =>
      L.tileLayer(tileUrl(layer, props.config.webToken), {
        subdomains: '01234567', maxZoom: 18, noWrap: true, zIndex, updateWhenIdle: true,
      })
    const base = tiles(style.value, 1)
    const labelsLayer = tiles(style.value === 'vec' ? 'cva' : 'cia', 2)
    let failures = 0, loaded = 0
    base.on('tileload', () => { loaded++ })
    base.on('tileerror', () => {
      if (id !== generation || loaded || ++failures !== 4) return
      tileError.value = '天地图加载失败，请检查密钥、域名授权和网络'
      base.remove()
      labelsLayer.remove()
    })
    base.addTo(instance)
    names = labelsLayer.addTo(instance)
  } else {
    tileError.value = '尚未配置天地图浏览器端密钥'
  }
  routeLayer = L.layerGroup().addTo(instance)
  instance.on('click', e => { if (!tileError.value) pick([e.latlng.lng, e.latlng.lat]) })
  L.control.scale({position:'bottomleft', imperial: false, maxWidth: 78}).addTo(instance)
  draw()
}
function toggleNames() {
  if (!map || !names) return
  if (labels.value) names.remove()
  else names.addTo(map)
  labels.value = !labels.value
}
watch([() => props.provider, () => props.config.webToken, style, area], mount)
watch(path, draw)
watch(chart, () => nextTick(fit))
onMounted(() => {
  observer = new ResizeObserver(() => {
    map?.invalidateSize({animate:false})
    fit()
  })
  observer.observe(host.value!)
  mount()
})
onBeforeUnmount(() => { observer.disconnect(); destroy() })
</script>

<template>
  <section class="map-wrap" :class="{ picking, 'with-profile': hasChart && chart }" aria-label="路线地图">
    <div class="map-host" ref="host"></div>
    <form class="search-float float" @submit.prevent="locate(search)">
      <Search :size="19"/><input v-model="search" aria-label="搜索地点" :placeholder="searching ? '正在搜索…' : '搜索地点或坐标'" @focus="suggestions = true" @blur="suggestions = false" @keydown.esc="suggestions = false"/>
      <button type="button" v-if="search" aria-label="清除搜索" @click="search = ''"><X :size="16"/></button>
      <div v-if="suggestions && (!online || search.length > 0) && list.length" class="search-options float">
        <button v-for="p in list" type="button" :key="p.name" @mousedown.prevent @click="locate(p.name)"><MapPin :size="15"/>{{ p.name }}</button>
      </div>
    </form>
    <div class="layers">
      <button class="float map-switch" @click="menu = !menu"><Layers :size="18"/>{{ area ? area.name + '离线地图' : styleName }}<ChevronDown :size="14"/></button>
      <div v-if="menu" class="float search-options">
        <button @click="setLayer('vec')"><Map :size="16"/>天地图 · 矢量<Check v-if="online && !area && style === 'vec'" :size="14"/></button>
        <button @click="setLayer('img')"><Satellite :size="16"/>天地图 · 影像<Check v-if="online && !area && style === 'img'" :size="14"/></button>
        <template v-if="!config.webToken && !picking">
          <button v-for="r in regions" :key="r.key" @click="menu = false; area !== r && emit('city', r.name)">
            <MapPinned :size="16"/>{{ r.name }}离线地图<Check v-if="area === r" :size="14"/>
          </button>
        </template>
        <button v-else-if="config.webToken" @click="emit('provider', 'westlake'); menu = false"><MapPinned :size="16"/>杭州离线地图<Check v-if="!online" :size="14"/></button>
        <button v-if="!tileError" @click="toggleNames">{{ labels ? '隐藏' : '显示' }}地名</button>
        <button @click="menu = false; settings = true"><Settings2 :size="16"/>天地图设置</button>
      </div>
    </div>
    <aside class="map-tools">
      <button class="float" aria-label="查看全程" title="查看全程" @click="fit"><Scan :size="20"/></button>
      <div class="float">
        <button aria-label="放大" @click="zoom(1)"><Plus :size="21"/></button>
        <button aria-label="缩小" @click="zoom(-1)"><Minus :size="21"/></button>
      </div>
    </aside>
    <div v-if="tileError" class="map-notice float picked" role="alert">
      <div>{{ tileError }}</div>
      <button @click="settings = true">天地图设置</button>
      <button @click="emit('provider', 'westlake')">切回离线地图</button>
    </div>
    <div v-else-if="mapError" class="map-notice float" role="status">{{ mapError }}<button @click="mapError = ''"><X :size="16"/></button></div>
    <div v-else-if="picking" class="map-notice float">点击地图确定位置</div>
    <div v-else-if="picked" class="map-notice float picked">
      <div><MapPin :size="15"/>{{ picked }}<button aria-label="关闭" @click="closePoint"><X :size="16"/></button></div>
      <button v-if="!pattern && !book?.art" @click="choose('from')">设为起点</button>
      <button v-if="!book?.art" @click="choose('via')">{{ pattern ? '设为中心' : '加为途经点' }}</button>
      <button v-if="!pattern && !book?.art" @click="choose('to')">设为终点</button>
    </div>
    <HeightProfile v-if="hasChart && book" :book="book" v-model:open="chart" @hover="hover"/>
    <MapSettings v-if="settings" :config="config" @close="settings = false" @apply="applyToken"/>
    <div class="credit"><a v-if="online && !area && config.webToken" href="https://www.tianditu.gov.cn/" target="_blank" rel="noopener">© 天地图 · </a><a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">© OpenStreetMap contributors · ODbL</a> · <a href="https://registry.opendata.aws/terrain-tiles/" target="_blank" rel="noopener">Mapzen</a></div>
  </section>
</template>
