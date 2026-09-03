<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { Heart, Rabbit, Circle, Star, Dog, MapPin, WandSparkles, LoaderCircle, Route } from 'lucide-vue-next'
import { genPattern, listPatterns, type PatternTemplate, type PatternResult } from '../api/map'
import { artBook, type Book } from '../api/books'
import { errorMessage } from '../utils/format'
import { regions, regionAt } from '../utils/regions'

const props = defineProps<{ center: string }>()
const emit = defineEmits<{ draw: [points: number[][]]; city: [city: string]; route: [book: Book] }>()
const options = ref<PatternTemplate[]>([])
const shape = ref('dog'), distance = ref(18), rotation = ref(0)
const result = ref<PatternResult>()
const error = ref(''), description = ref(''), busy = ref(false)
const city = computed(() => regionAt(props.center.split(',').map(Number))?.name)
const icons: Record<string, typeof Heart> = { heart: Heart, rabbit: Rabbit, circle: Circle, star: Star, dog: Dog }
let revision = 0, mounted = true
async function draw() {
  const id = ++revision
  error.value = ''
  if (description.value) { emit('draw', []); return }
  try {
    const data = await genPattern(shape.value, distance.value, props.center, rotation.value)
    if (id !== revision) return
    result.value = data
    emit('draw', data.path)
  } catch (e) { if (id === revision) error.value = errorMessage(e) }
}
onMounted(async () => {
  try { options.value = await listPatterns() }
  catch (e) { error.value = errorMessage(e); return }
  draw()
})
onBeforeUnmount(() => { mounted = false })
watch([() => props.center, description, shape, rotation, distance], draw)
function choose(opt: PatternTemplate) {
  description.value = ''
  shape.value = opt.key
  distance.value = opt.defaultDistanceKm
}
async function generate() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    if (!city.value) throw new Error('请先选择内置路网覆盖的城市')
    const data = await artBook(city.value, shape.value, description.value, distance.value, rotation.value)
    if (mounted) emit('route', data)
  } catch (e) { error.value = errorMessage(e) }
  finally { busy.value = false }
}
</script>
<template>
  <form class="panel stack art-panel" @submit.prevent="generate">
    <h1>图案骑行</h1>
    <div class="regions">
      <button type="button" v-for="c in regions" :key="c.key" :disabled="busy" :class="{selected:city === c.name}" @click="emit('city', c.name)">
        <MapPin :size="15"/>{{ c.name }}
      </button>
    </div>
    <label>想骑出什么图案？
      <input v-model.trim="description" maxlength="180" :disabled="busy" placeholder="例如，一条尾巴朝右的小鲸鱼"/>
    </label>
    <p class="muted">自定义描述交给 DeepSeek 绘制。也可以直接选择下方的本地轮廓。</p>
    <div class="shapes">
      <button type="button" v-for="opt in options" :key="opt.key" :disabled="busy" :class="{selected:!description && shape === opt.key}" @click="choose(opt)">
        <component :is="icons[opt.key]" :size="22"/>{{ opt.name }}
      </button>
    </div>
    <label>目标里程 · {{ distance }} km<input type="range" min="5" max="36" step="1" v-model.number="distance" :disabled="busy"/></label>
    <label>旋转角度 · {{ rotation }}°<input type="range" min="-180" max="180" step="5" v-model.number="rotation" :disabled="busy"/></label>
    <button class="primary" :disabled="busy">
      <LoaderCircle v-if="busy" :size="17" class="spin"/><WandSparkles v-else-if="description" :size="17"/><Route v-else :size="17"/>
      {{ busy ? '正在生成骑行环线…' : description ? 'AI 生成骑行路书' : '匹配道路并生成路书' }}
    </button>
    <p class="warning" v-if="error" role="alert">{{ error }}</p>
    <article v-if="!description && result" class="detail-box">
      <h3>{{ result.patternName }}轮廓 · {{ result.stats.perimeterKm }} km</h3>
      <p>范围 {{ result.stats.bboxWidthKm }} × {{ result.stats.bboxHeightKm }} km · 面积 {{ result.stats.areaKm2 }} km²</p>
      <p class="muted">虚线仅预览轮廓，点击地图可移动预览。生成时会在所选区域内自动寻找最匹配的起点和道路。</p>
    </article>
    <p v-else class="muted">系统自动选择起点并沿骑行路网闭合。图案越简洁，路线通常越容易辨认。</p>
  </form>
</template>
