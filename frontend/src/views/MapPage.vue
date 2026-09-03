<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElDialog, ElMessage } from 'element-plus'
import { Bike, Footprints, ChevronDown, Bookmark, Download, UserRound, Route, Shapes, BookOpen, LogOut,
  PencilLine, ArrowUpDown, Plus, MapPin, ArrowRight, Clock3, Mountain, Milestone, GripVertical, ChevronRight,
  ListOrdered, X, Trash2, Check, LoaderCircle, RefreshCw, CirclePlus } from 'lucide-vue-next'
import RouteMap from '../components/RouteMap.vue'
import LibraryPanel from '../components/LibraryPanel.vue'
import AssistantBox from '../components/AssistantBox.vue'
import AccountDialog from '../components/AccountDialog.vue'
import PatternPanel from '../components/PatternPanel.vue'
import { type Provider, type Mode, type Book, type Place, artBook, plan, places, exportBook, saveBook } from '../api/books'
import { clearAuth, nickname, getToken } from '../api/http'
import { geocode, mapConfig } from '../api/map'
import { inWestLake } from '../utils/tianditu'
import { regions, cityForTour } from '../utils/regions'
import { me } from '../api/auth'
import { distanceAt, errorMessage, km, loop, minutes } from '../utils/format'

const route = useRoute(), router = useRouter()
const pane = computed(() => route.params.pane)
const map = ref<InstanceType<typeof RouteMap>>()
const sidebar = ref<HTMLElement>()
const book = ref<Book | null>(null)
const landmarks = ref<Place[]>([])
const provider = ref<Provider>('westlake')
const config = ref({ webToken: sessionStorage.getItem('rs_tianditu') || '', geocoding: false, regionalRouting: false })
const mode = ref<Mode>('riding')
const pattern = ref<number[][]>([])
const center = ref('116.424,39.936')
function setCity(city: string) {
  const selected = regions.find(r => r.name === city)
  if (!selected) return
  center.value = selected.center
  provider.value = selected.key === 'westlake' && !config.value.webToken ? 'westlake' : 'tianditu'
}
const isPattern = computed(() => pane.value === 'patterns')
const busy = ref(false), streaming = ref(false)
const locked = computed(() => busy.value || streaming.value)
const error = ref('')
const edit = ref<number | null>(null)
const inserting = ref(false)
const newPlan = ref(false)
const form = ref(['', ''])
const activeField = ref(0)
const value = ref('')
const details = ref(false)
const rename = ref(false)
const title = ref('')
const modeMenu = ref(false)
const saved = ref(false)
const stops = computed(() => book.value?.stops.map(p => p.name) || [])
const suggestions = computed(() => provider.value === 'westlake'
  ? landmarks.value.filter(p => p.name.includes(value.value.trim())).slice(0, 6) : [])
const dragged = ref<number | null>(null)
const nav = [
  { id: 'map', name: '路线规划', icon: Route },
  { id: 'patterns', name: '图案骑行', icon: Shapes },
  { id: 'library', name: '我的路书', icon: BookOpen },
]

function artViewBox(points: number[][]) {
  const xs = points.map(p => p[0]), ys = points.map(p => -p[1])
  const w = Math.max(...xs)-Math.min(...xs), h = Math.max(...ys)-Math.min(...ys)
  const pad = Math.max(w,h) * .08
  return [Math.min(...xs)-pad, Math.min(...ys)-pad, w+2*pad, h+2*pad].join(' ')
}
function resetForm() {
  edit.value = null
  newPlan.value = inserting.value = modeMenu.value = false
  error.value = ''
}
function show(data: Book) {
  resetForm()
  if (!['westlake','tianditu'].includes(data.provider)) {
    ElMessage.warning('旧版路书的坐标系不兼容，请重新规划')
    return
  }
  book.value = data
  provider.value = config.value.webToken ? 'tianditu' : data.provider
  mode.value = data.mode
  saved.value = false
  if (pane.value !== 'map') router.push('/map')
  nextTick(() => sidebar.value?.scrollTo({ top: 0, behavior: 'smooth' }))
}
async function openDog(city = '北京') {
  if (locked.value) return
  busy.value = true
  try { show(await artBook(city, 'dog', '', 18, 0)) }
  catch (e) { error.value = errorMessage(e) }
  finally { busy.value = false }
}
async function generate(names?: string[], prompt?: string, type = mode.value) {
  if (locked.value) return
  busy.value = true
  error.value = ''
  try {
    show(await plan(provider.value, type, names, prompt))
    if (route.query.tour) router.replace('/map')
  } catch (e) {
    error.value = errorMessage(e)
    ElMessage.error(error.value)
  } finally { busy.value = false }
}
function changeMode(type: Mode) {
  modeMenu.value = false
  if (newPlan.value || !book.value) mode.value = type
  else if (type !== mode.value) generate(stops.value, undefined, type)
}
function begin() {
  resetForm()
  newPlan.value = true
  activeField.value = 0
  form.value = ['', '']
}
function changeProvider(p: Provider) {
  if (locked.value || provider.value === p) return
  provider.value = p
  if (isPattern.value) {
    if (!config.value.webToken || p === 'westlake') setCity(p === 'westlake' ? '杭州' : '北京')
    return
  }
  if (p === 'tianditu' && !config.value.webToken && book.value?.provider === 'westlake' && !newPlan.value) openDog()
  if (p === 'westlake' && book.value && !book.value.stops.every(s => inWestLake([s.lng, s.lat]))) {
    generate(undefined, '环西湖一圈')
  }
}
const visibleBook = computed(() => !isPattern.value ? book.value : null)
function startEdit(index: number, add = false) {
  if (!book.value || locked.value || pane.value !== 'map') return
  if (book.value.art) { map.value?.focus(index); return }
  resetForm()
  edit.value = index
  inserting.value = add
  value.value = add ? '' : stops.value[index]
  nextTick(() => {
    const el = document.querySelector<HTMLInputElement>('#stop-name')
    el?.select()
    el?.scrollIntoView({block: 'nearest'})
  })
}
function updateStop(name: string) {
  if (edit.value === null || !name.trim()) return
  const next = stops.value.slice()
  next.splice(edit.value, inserting.value ? 0 : 1, name.trim())
  generate(next)
}
function deleteStop() {
  if (edit.value === null) return
  generate(stops.value.filter((_, i) => i !== edit.value))
}
function move(index: number) {
  if (dragged.value === null || locked.value || dragged.value === index) return
  const next = stops.value.slice()
  next.splice(index, 0, ...next.splice(dragged.value, 1))
  dragged.value = null
  generate(next)
}
async function selectPoint(name: string, action?: 'from'|'via'|'to') {
  if (locked.value) return
  if (isPattern.value) {
    try {
      if (name.includes(',')) center.value = name
      else if (provider.value === 'westlake') {
        const pos = landmarks.value.find(p => p.name === name)!
        center.value = pos.lng + ',' + pos.lat
      } else center.value = (await geocode(name))[0].location
    } catch { ElMessage.error('无法确定中心点') }
    return
  }
  if (pane.value !== 'map') return
  if (newPlan.value) {
    form.value[activeField.value] = name
    activeField.value = Math.min(form.value.length - 1, activeField.value + 1)
  } else if (edit.value !== null) updateStop(name)
  else if (action && book.value) {
    startEdit(action === 'from' ? 0 : stops.value.length - 1, action === 'via')
    updateStop(name)
  }
}
function retitle() {
  if (!book.value || !title.value.trim()) return
  book.value.title = title.value.trim()
  rename.value = saved.value = false
}
async function persist(download: boolean) {
  if (!book.value || locked.value) return
  busy.value = true
  try {
    if (download) await exportBook(book.value)
    else {
      await saveBook(book.value)
      saved.value = true
      ElMessage.success(nickname.value ? '已保存到我的路书' : '已保存在本浏览器的「我的路书」')
    }
  } catch (e) { ElMessage.error(errorMessage(e)) }
  finally { busy.value = false }
}
function logout() {
  clearAuth()
  router.push('/map')
  ElMessage.success('已退出登录')
}
watch(nickname, () => { saved.value = false })
watch(pane, () => {
  resetForm()
  if (isPattern.value) {
    pattern.value = []
    setCity('北京')
  } else if (book.value) {
    mode.value = book.value.mode
    provider.value = config.value.webToken ? 'tianditu' : book.value.provider
  }
  if (pane.value === 'map' && !book.value && !busy.value) generate(undefined, '环西湖一圈')
})
onMounted(async () => {
  if (getToken()) me().catch(() => { /* 401 is handled by the API client */ })
  places().then(data => { landmarks.value = data }).catch(() => {})
  mapConfig().then(current => {
    config.value = { ...current, webToken: config.value.webToken || current.webToken }
    if (config.value.webToken) provider.value = 'tianditu'
  }).catch(() => {})
  if (isPattern.value) { setCity('北京'); return }
  if (pane.value === 'library') return
  const example = cityForTour(route.query.tour)
  if (example) return openDog(example.name)
  try {
    busy.value = true
    book.value = await plan('westlake', 'riding', undefined, '环西湖一圈')
  } catch (e) { error.value = errorMessage(e) }
  finally { busy.value = false }
})
</script>

<template>
  <header class="topbar">
    <router-link to="/map" class="brand"><img src="/logo.svg" alt=""/>RideSketch</router-link>
    <nav>
      <router-link v-for="item in nav" :key="item.id" :to="'/' + item.id"><component :is="item.icon" :size="18"/>{{ item.name }}</router-link>
    </nav>
    <div class="actions">
      <template v-if="pane === 'map'">
        <button class="secondary" :disabled="locked || !visibleBook || newPlan" aria-label="导出轨迹" @click="persist(true)"><Download :size="16"/><span>导出 GPX</span></button>
        <button class="primary" :disabled="locked || !visibleBook || saved || newPlan" @click="persist(false)"><component :is="saved ? Check : Bookmark" :size="16"/>{{ saved ? '已保存' : '保存路书' }}</button>
      </template>
      <div class="account">
        <button v-if="nickname" :title="nickname + ' · 退出登录'" @click="logout"><b>{{ nickname.slice(0,1) }}</b><LogOut :size="16"/></button>
        <router-link v-else to="/login"><b><UserRound :size="17"/></b><span>登录</span></router-link>
      </div>
    </div>
  </header>
  <main>
    <aside ref="sidebar" class="sidebar">
      <LibraryPanel v-if="pane === 'library'" @open="show"/>
      <PatternPanel v-else-if="isPattern" :center="center" @draw="pattern = $event" @city="setCity" @route="show"/>
      <template v-else>
        <AssistantBox :provider="provider" :busy="locked" @plan="generate(undefined, $event)" @route="show" @streaming="streaming = $event"/>
        <div v-if="error" class="warning alert" role="alert">{{ error }}<button @click="error = ''"><X :size="16"/></button></div>
        <div class="summary" v-if="visibleBook || newPlan">
          <div class="title-row">
            <h1>{{ newPlan ? '新建路线' : book?.title }}</h1>
            <button v-if="book && !newPlan" class="icon" aria-label="修改路书名称" @click="title = book.title; rename = true"><PencilLine :size="15"/></button>
            <div class="mode">
              <span v-if="book?.art && !newPlan" class="inline mode-button"><Bike :size="17"/>骑行</span>
              <button v-else class="mode-button" @click="modeMenu = !modeMenu" :disabled="locked">
                <component :is="mode === 'riding' ? Bike : Footprints" :size="17"/>{{ mode === 'riding' ? '骑行' : '步行' }}<ChevronDown :size="13"/>
              </button>
              <div v-if="modeMenu" class="float search-options">
                <button @click="changeMode('riding')"><Bike :size="16"/>骑行</button>
                <button @click="changeMode('walking')"><Footprints :size="16"/>步行</button>
              </div>
            </div>
          </div>
          <div class="art-info" v-if="book?.art && !newPlan">
            <svg :viewBox="artViewBox(book.art.outline)" aria-label="目标轮廓" role="img"><polygon :points="book.art.outline.map(([x,y]) => x+','+(-y)).join(' ')"/></svg>
            <div><b>{{ book.art.source }}</b> · 目标 {{ book.art.targetKm }} km<small>已匹配骑行路网，通行请以现场为准</small></div>
          </div>
          <div class="stats" v-if="book && !newPlan">
            <div><label><Milestone/>总里程</label><strong>{{ km(book.distanceMeters) }}</strong> km</div>
            <div><label><Clock3/>预计用时</label><strong>{{ minutes(book.durationSeconds) }}</strong> 分钟</div>
            <div><label><Mountain/>累计爬升</label><strong>{{ book.ascentMeters ?? '—' }}</strong> m</div>
          </div>
        </div>
        <form v-if="newPlan" class="panel stack" @submit.prevent="generate(form)">
          <p class="muted">输入地点名称，或选择输入框后在地图上点选位置。</p>
          <label v-for="(_, i) in form" :key="i">
            {{ i === 0 ? '起点' : i === form.length - 1 ? '终点' : '途经点 ' + i }}
            <span class="field"><input required v-model.trim="form[i]" :class="{active:activeField === i}" list="places" placeholder="搜索地点或在地图选点" @focus="activeField = i"/>
              <button type="button" v-if="i && i < form.length - 1" @click="form.splice(i,1); activeField = 0"><X :size="16"/></button>
            </span>
          </label>
          <button type="button" v-if="form.length < 10" class="add" @click="form.splice(-1,0,''); activeField = form.length - 2"><Plus :size="16"/>添加途经点</button>
          <button class="primary" :disabled="locked">生成路书<ArrowRight :size="16"/></button>
          <button v-if="book" type="button" class="muted" @click="mode = book.mode; resetForm()">取消</button>
        </form>
        <section class="itinerary" v-else-if="book && visibleBook">
          <div class="section-title">
            <h2>路线点</h2><span class="count">{{ stops.length }}</span>
            <button v-if="book.art" @click="router.push('/patterns')"><Shapes :size="15"/>设计图案</button>
            <button v-else :disabled="locked" @click="generate(stops.slice().reverse())"><ArrowUpDown :size="14"/>反转路线</button>
          </div>
          <div class="rows">
            <div v-for="(name, i) in stops" :key="i" class="row" :class="{active:edit === i && !inserting}"
                 :draggable="!book.art" @dragstart="dragged = i" @dragover.prevent @drop.prevent="move(i)" @dragend="dragged = null">
              <button class="stop" :disabled="locked" @click="startEdit(i)">
                <MapPin v-if="book.art" class="art-stop" :size="15"/><GripVertical v-else class="grip" :size="15"/>
                <b :class="['dot', i === 0 ? 'start' : i === stops.length - 1 ? 'end' : '']">{{ i === 0 ? '起' : i === stops.length - 1 ? '终' : i }}</b>
                <span>{{ name }}</span><small>{{ km(distanceAt(book,i)) }} km</small><ChevronRight :size="14"/>
              </button>
              <div v-if="edit === i && !inserting" class="edit-actions">
                <button @click="map?.focus(i)"><MapPin :size="14"/>定位</button>
                <button v-if="stops.length > 2" @click="deleteStop"><Trash2 :size="14"/>移除</button>
              </div>
            </div>
          </div>
          <form v-if="edit !== null" class="editor" @submit.prevent="updateStop(value)">
            <label>{{ inserting ? '添加途经点' : '替换地点' }} · 也可点击地图选点</label>
            <div class="field"><input id="stop-name" v-model="value" required placeholder="地点名称或经纬度" maxlength="100"/><button class="primary" :disabled="locked"><Check :size="16"/></button><button type="button" @click="resetForm"><X :size="16"/></button></div>
            <div class="prompts"><button type="button" v-for="p in suggestions" :key="p.name" @click="updateStop(p.name)">{{ p.name }}</button></div>
          </form>
          <button v-else-if="!book.art && stops.length < 10" class="add" :disabled="locked" @click="startEdit(stops.length - 1, true)"><Plus :size="16"/>添加途经点</button>
        </section>
        <div v-else class="panel"><button v-if="!busy" class="secondary" @click="generate(undefined, '环西湖一圈')"><RefreshCw :size="15"/>重新加载路线</button></div>
        <div v-if="book && !newPlan" class="bottom-actions">
          <button class="secondary" @click="begin" :disabled="locked"><CirclePlus :size="16"/>新建路线</button>
          <button class="primary" @click="details = true"><ListOrdered :size="17"/>分段路书<ChevronRight :size="16"/></button>
        </div>
      </template>
    </aside>
    <RouteMap ref="map" :config="config" @token="config.webToken = $event" :book="visibleBook" :provider="provider" :pattern="isPattern ? pattern : undefined" :places="landmarks"
              :picking="edit !== null || newPlan" :center="center" @provider="changeProvider" @city="isPattern ? setCity($event) : openDog($event)" @edit="startEdit" @select="selectPoint"/>
    <div v-if="busy" class="loading float"><LoaderCircle :size="17"/>处理中…</div>
  </main>
  <datalist id="places" v-if="provider === 'westlake'"><option v-for="p in landmarks" :key="p.name" :value="p.name"/></datalist>
  <AccountDialog v-if="pane === 'login' || pane === 'register'" :key="String(pane)" :register-mode="pane === 'register'"/>
  <ElDialog v-model="rename" title="修改路书名称" width="400px">
    <form @submit.prevent="retitle" class="stack"><input v-model="title" required maxlength="60" aria-label="路书名称"/><button class="primary">确认</button></form>
  </ElDialog>
  <ElDialog v-model="details" title="分段路书" width="520px">
    <div v-if="book" class="stack details">
      <h2>{{ book.title }}</h2>
      <p class="muted">{{ loop(book) ? '环线 · ' : '' }}{{ km(book.distanceMeters) }} km · 约 {{ minutes(book.durationSeconds) }} 分钟{{ book.elevations.length ? ' · 按' + (book.mode === 'walking' ? '步行 4.5' : '骑行 15') + ' km/h 估算' : '' }}</p>
      <details v-for="(leg, i) in book.legs" :key="i" :open="i === 0">
        <summary>{{ i + 1 }}. {{ stops[i] }} → {{ stops[i+1] }}<small>{{ km(leg.distanceMeters) }} km · {{ minutes(leg.durationSeconds) }} 分钟</small></summary>
        <ol><li v-for="(instruction, j) in leg.directions" :key="j">{{ instruction }}</li></ol>
      </details>
      <p class="muted">路线和高程仅供规划参考。地点会匹配到附近道路，请以现场通行标志为准。</p>
    </div>
  </ElDialog>
</template>
