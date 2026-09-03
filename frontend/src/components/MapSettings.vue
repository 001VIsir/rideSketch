<script setup lang="ts">
import { ref } from 'vue'
import { ElDialog } from 'element-plus'
import { ArrowUpRight, KeyRound } from 'lucide-vue-next'
import type { MapConfig } from '../api/map'

const props = defineProps<{ config: MapConfig }>()
const emit = defineEmits<{ close: []; apply: [token: string] }>()
const token = ref('')
const temporary = sessionStorage.getItem('rs_tianditu')

function apply() {
  const next = token.value.trim()
  if (next) sessionStorage.setItem('rs_tianditu', next)
  if (next || props.config.webToken) emit('apply', next || props.config.webToken)
}
function forget() {
  sessionStorage.removeItem('rs_tianditu')
  emit('apply', '')
}
</script>
<template>
  <ElDialog :model-value="true" title="天地图设置" width="455px" @close="emit('close')">
    <form class="stack" @submit.prevent="apply">
      <label>浏览器端密钥
        <input v-model.trim="token" aria-label="天地图浏览器端密钥" type="password" autocomplete="off"
          maxlength="128" :required="!config.webToken" :placeholder="config.webToken ? '已配置，输入可临时替换' : '输入浏览器端应用的 tk'"/>
      </label>
      <p>此处输入的密钥只保存在当前标签页，用于加载天地图矢量或影像底图。请勿填写服务端密钥。</p>
      <a href="https://console.tianditu.gov.cn/" target="_blank" rel="noopener noreferrer" class="link inline">前往天地图控制台<ArrowUpRight :size="15"/></a>
      <div class="detail-box">
        <b>地名查询 · {{ config.geocoding ? '已配置' : '未配置' }}</b>
        <p v-if="!config.geocoding">配置后端环境变量 TIANDITU_SERVER_TK 并重启后，可搜索更多地点。也可直接在图上选点。</p>
        <b>路线计算</b>
        <p>已内置北京、杭州、上海和南宁部分城区路网。{{ config.regionalRouting ? '已配置区域路网服务。' : '其他地区可通过 GRAPHHOPPER_URL 接入自建路网。' }}</p>
      </div>
      <button class="primary" :disabled="!token && !config.webToken"><KeyRound :size="16"/>使用天地图</button>
      <button type="button" v-if="temporary" @click="forget">清除临时密钥并切回离线地图</button>
    </form>
  </ElDialog>
</template>
