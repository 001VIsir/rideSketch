<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowUp, Sparkles, ChevronDown, Square, Trash2, WandSparkles, MessagesSquare, Check } from 'lucide-vue-next'
import { chat, type Provider, type Book } from '../api/books'
import { errorMessage } from '../utils/format'
import { nickname } from '../api/http'

const props = defineProps<{ provider: Provider; busy: boolean }>()
const emit = defineEmits<{ plan: [prompt: string]; route: [book: Book]; streaming: [busy: boolean] }>()
const text = ref('')
const model = ref(false)
const menu = ref(false)
const history = ref<{ question: string; answer: string }[]>([])
const chatBox = ref<HTMLElement>()
const status = ref('')
let session = crypto.randomUUID()
let controller: AbortController | null = null
const sending = ref(false)

function stop() { controller?.abort() }
function reset() {
  controller?.abort()
  session = crypto.randomUUID()
  history.value = []
  status.value = ''
}
watch([() => props.provider, nickname], reset)
onBeforeUnmount(reset)
function switchMode(enable: boolean) {
  menu.value = false
  model.value = enable
}
async function send() {
  const message = text.value.trim()
  if (!message || props.busy) return
  if (!model.value || /图案|形状|轮廓|剪影|骑出|骑一?[个只条颗]|小狗|狗狗|爱心|五角星/.test(message)) {
    emit('plan', message)
    return
  }
  text.value = ''
  sending.value = true
  emit('streaming', true)
  history.value.push({ question: message, answer: '' })
  const row = history.value[history.value.length - 1]
  status.value = '正在思考…'
  controller = new AbortController()
  try {
    await chat(message, session, props.provider, controller.signal, event => {
      if (event.type === 'tool_start') status.value = '正在查询路线…'
      if (event.type === 'route') emit('route', event.content)
      if (event.type === 'token') {
        status.value = ''
        row.answer += event.content
      }
      nextTick(() => chatBox.value?.scrollTo(0, chatBox.value.scrollHeight))
    })
  } catch (error) {
    row.answer += controller.signal.aborted ? '已停止' : errorMessage(error)
  } finally {
    sending.value = false
    controller = null
    status.value = ''
    emit('streaming', false)
    nextTick(() => chatBox.value?.scrollTo(0, chatBox.value.scrollHeight))
  }
}
function quick(prompt: string) {
  text.value = prompt
  send()
}
</script>
<template>
  <section class="assistant">
    <div class="assistant-title">
      <Sparkles :size="18" fill="currentColor"/>AI 路书助手
      <button v-if="model && history.length" @click="reset" title="清空对话"><Trash2 :size="14"/></button>
      <button class="engine" @click="menu = !menu" :disabled="busy">{{ model ? '模型对话' : '快捷规划' }}<ChevronDown :size="13"/></button>
      <div v-if="menu" class="engine-options float">
        <button @click="switchMode(false)"><WandSparkles :size="17"/>快捷规划<small>路线与图案</small><Check v-if="!model" :size="14"/></button>
        <button @click="switchMode(true)"><MessagesSquare :size="17"/>模型对话<small>Ollama</small><Check v-if="model" :size="14"/></button>
      </div>
    </div>
    <div v-if="model && history.length" ref="chatBox" class="chat-log" role="log">
      <template v-for="(row,i) in history" :key="i"><b>{{ row.question }}</b><p>{{ row.answer }}</p></template>
      <small v-if="status">{{ status }}</small>
    </div>
    <form @submit.prevent="send">
      <input v-model="text" aria-label="描述路线" maxlength="500" :placeholder="model ? '向骑行助手提问…' : provider === 'westlake' ? '描述路线或想骑的图案…' : '试试在北京骑一个小狗图案…'"/>
      <button v-if="sending" type="button" aria-label="停止生成" @click="stop"><Square :size="13" fill="white"/></button>
      <button v-else aria-label="生成路书" :disabled="busy"><ArrowUp :size="20" :stroke-width="2.5"/></button>
    </form>
    <div class="prompts" v-if="!model">
      <button v-for="p in ['上海小狗图案','南宁小狗图案','环西湖一圈']" :key="p" :disabled="busy" @click="quick(p)">{{ p }}</button>
    </div>
    <p v-else>使用已配置的模型服务，规划结果会同步到地图</p>
  </section>
</template>
