<script setup lang="ts">
import { regionAt } from '../utils/regions'
import { onMounted, ref, watch } from 'vue'
import { ElMessageBox, ElMessage } from 'element-plus'
import { Trash2, BookMarked, Bike, Footprints, Plus } from 'lucide-vue-next'
import { listBooks, removeBook, type Entry, type Book } from '../api/books'
import { nickname } from '../api/http'
import { errorMessage, km, minutes } from '../utils/format'
defineEmits<{ open: [book: Book] }>()
const entries = ref<Entry[]>([])
const loading = ref(true)
async function reload() {
  loading.value = true
  entries.value = []
  try { entries.value = await listBooks() }
  catch (e) { ElMessage.error(errorMessage(e)) }
  finally { loading.value = false }
}
async function remove(row: Entry) {
  if (!await ElMessageBox.confirm('确定要删除「' + row.book.title + '」吗？', '删除路书', {
    confirmButtonText:'删除', cancelButtonText:'取消', type:'warning',
  }).then(() => true, () => false)) return
  try {
    await removeBook(row.id)
    await reload()
  } catch (e) { ElMessage.error(errorMessage(e)) }
}
onMounted(reload)
watch(nickname, reload)
</script>
<template>
  <div class="panel stack">
    <h1>我的路书</h1>
    <p class="muted">{{ nickname ? nickname + ' 的个人路书' : '游客路书仅保存在本浏览器中。登录后使用个人路书库。' }}</p>
    <p v-if="loading">正在读取…</p>
    <div v-else-if="!entries.length" class="empty"><BookMarked :size="35"/><h3>还没有保存路书</h3><router-link to="/map" class="primary"><Plus :size="17"/>规划路线</router-link></div>
    <article v-for="row in entries" :key="row.id" class="saved">
      <button class="open-book" @click="$emit('open', row.book)">
        <b><component :is="row.book.mode === 'riding' ? Bike : Footprints" :size="19"/>{{ row.book.title }}</b>
        <span>{{ km(row.book.distanceMeters) }} km · {{ minutes(row.book.durationSeconds) }} 分钟 · {{ row.book.stops.length }} 个地点</span>
        <small>{{ new Date(row.createdAt).toLocaleDateString() }} · {{ row.book.art ? (regionAt(row.book.path[0])?.name || '') + '路网' : row.book.provider === 'westlake' ? '西湖路网' : '天地图' }}</small>
      </button>
      <button aria-label="删除路书" @click="remove(row)"><Trash2 :size="16"/></button>
    </article>
  </div>
</template>
