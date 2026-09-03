<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ChevronDown, ChartNoAxesCombined } from 'lucide-vue-next'
import type { Book } from '../api/books'
import { distances, km } from '../utils/format'

const props = defineProps<{ book: Book }>()
const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ hover: [index: number] }>()
const current = ref(-1)
const stats = computed(() => {
  const heights = props.book.elevations
  const high = Math.max(...heights), low = Math.min(...heights)
  const max = Math.ceil(high / 5) * 5 || 5
  const min = Math.floor(Math.min(0, low) / 5) * 5
  const d = distances(props.book.path)
  const fractions = d.map(v => v / (d[d.length - 1] || 1))
  const xy = heights.map((h, i) => [fractions[i] * 1000, 100 - (h - min) / (max - min) * 98])
  const line = xy.map(([x,y], i) => (i ? 'L' : 'M') + x.toFixed(2) + ' ' + y.toFixed(2)).join(' ')
  return { line, fractions, high, low, max, min }
})
function track(event: PointerEvent) {
  const box = (event.currentTarget as HTMLElement).getBoundingClientRect()
  const ratio = (event.clientX - box.left) / box.width
  const f = stats.value.fractions
  const i = f.findIndex(x => x >= ratio)
  current.value = i < 0 ? f.length - 1 : (i && ratio - f[i-1] < f[i] - ratio) ? i - 1 : i
  emit('hover', current.value)
}
function leave() { current.value = -1; emit('hover', -1) }
watch(() => props.book, leave)
</script>
<template>
  <aside class="profile float" :class="{small:!open}">
    <button @click="open = !open" class="chart-title"><ChartNoAxesCombined :size="18"/>海拔剖面
      <span v-if="open">最高 {{ Math.round(stats.high) }} m<i></i>最低 {{ Math.round(stats.low) }} m</span>
      <ChevronDown :size="17" :style="{transform: open ? '' : 'rotate(180deg)'}"/>
    </button>
    <div v-if="open" class="plot" @pointermove="track" @pointerleave="leave">
      <div class="ticks-y"><span v-for="i in [1, .5, 0]" :key="i">{{ Math.round(stats.min + i * (stats.max - stats.min)) }} m</span></div>
      <svg viewBox="0 0 1000 100" preserveAspectRatio="none" role="img" aria-label="路线海拔变化曲线">
        <defs><linearGradient id="alt" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stop-color="#397bff" stop-opacity=".36"/><stop offset="100%" stop-color="#397bff" stop-opacity=".05"/>
        </linearGradient></defs>
        <path d="M0 0H1000 M0 50H1000 M0 100H1000" stroke="#d8e0eb" stroke-width="1" stroke-dasharray="4 4" vector-effect="non-scaling-stroke"/>
        <path :d="stats.line + ' L1000 100 H0Z'" fill="url(#alt)"/>
        <path :d="stats.line" fill="none" stroke="#2465ff" stroke-width="2.2" stroke-linejoin="round" vector-effect="non-scaling-stroke"/>
      </svg>
      <div class="ticks-x"><span v-for="n in 6" :key="n">{{ n === 1 ? '0' : km(book.distanceMeters * (n - 1) / 5) }} km</span></div>
      <div class="probe" v-if="current >= 0" :style="{left: stats.fractions[current] * 100 + '%'}">
        <b :style="{transform: stats.fractions[current] > .8 ? 'translateX(-100%)' : ''}">{{ km(stats.fractions[current] * book.distanceMeters) }} km · {{ book.elevations[current] }} m</b>
      </div>
    </div>
  </aside>
</template>
