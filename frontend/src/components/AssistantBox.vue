<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ArrowUp, Sparkles, ChevronDown, Square, Trash2, WandSparkles, MessagesSquare, Check } from 'lucide-vue-next'
import { chat, type Provider, type Book, type ToolStep } from '../api/books'
import { errorMessage } from '../utils/format'
import { nickname } from '../api/http'

const props = defineProps<{ provider: Provider; busy: boolean }>()
const emit = defineEmits<{ plan: [prompt: string]; route: [book: Book]; streaming: [busy: boolean] }>()
const text = ref('')
const model = ref(false)
const menu = ref(false)
const history = ref<{ question: string; answer: string; steps: ToolStep[] }[]>([])
const chatBox = ref<HTMLElement>()
const status = ref('')
const labels: Record<string, string> = { plan_roadbook: '规划路线', plan_pattern: '试算图案',
  search_guide: '查询指南', geocode_address: '查找地点' }
const examples = ['比较上海和南宁的小狗环线，选最接近18公里的', '图案能指定起点吗？']
let session = crypto.randomUUID()
let sessionProvider: Provider | undefined
let routeUpdate = false
let controller: AbortController | null = null
const sending = ref(false)

function stop() { controller?.abort() }
function reset() {
  controller?.abort()
  session = crypto.randomUUID()
  sessionProvider = undefined
  history.value = []
  status.value = ''
}
watch(nickname, reset)
// A route returned by this turn can switch the map region. Preserve its conversation.
watch(() => props.provider, () => { if (!routeUpdate) reset() })
onBeforeUnmount(reset)
function switchMode(enable: boolean) {
  menu.value = false
  model.value = enable
}
async function send() {
  const message = text.value.trim()
  if (!message || props.busy) return
  if (!model.value) {
    emit('plan', message)
    return
  }
  text.value = ''
  sending.value = true
  emit('streaming', true)
  sessionProvider ??= props.provider
  history.value.push({ question: message, answer: '', steps: [] })
  const row = history.value[history.value.length - 1]
  status.value = '正在思考…'
  const current = controller = new AbortController()
  try {
    await chat(message, session, sessionProvider, current.signal, event => {
      if (current.signal.aborted) return
      if (event.type === 'tool_start') status.value = (labels[event.content.name] || '检查请求') + '…'
      if (event.type === 'tool_end') {
        row.steps.push(event.content)
        status.value = '正在核对结果…'
      }
      if (event.type === 'route') {
        routeUpdate = true
        emit('route', event.content)
        nextTick(() => { routeUpdate = false })
      }
      if (event.type === 'token') {
        status.value = ''
        row.answer += event.content
      }
      nextTick(() => chatBox.value?.scrollTo(0, chatBox.value.scrollHeight))
    })
  } catch (error) {
    row.answer += current.signal.aborted ? '已停止' : errorMessage(error)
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
      <button class="engine" @click="menu = !menu" :disabled="busy">{{ model ? '路书 Agent' : '快捷规划' }}<ChevronDown :size="13"/></button>
      <div v-if="menu" class="engine-options float">
        <button @click="switchMode(false)"><WandSparkles :size="17"/>快捷规划<small>路线与图案</small><Check v-if="!model" :size="14"/></button>
        <button @click="switchMode(true)"><MessagesSquare :size="17"/>路书 Agent<small>比较与追问</small><Check v-if="model" :size="14"/></button>
      </div>
    </div>
    <div v-if="model && history.length" ref="chatBox" class="chat-log" role="log">
      <article v-for="(row,i) in history" :key="i">
        <b>{{ row.question }}</b>
        <details v-if="row.steps.length" class="tool-log">
          <summary>{{ row.steps.length }} 次调用 · 查看依据</summary>
          <div v-for="step in row.steps" :key="step.step">
            <strong>{{ step.step }}. {{ labels[step.name] || '检查请求' }}{{ step.ok ? '' : '（未完成）' }}</strong>
            <template v-if="step.sources.length">
              <section v-for="source in step.sources" :key="source.title">
                <b>《{{ source.title }}》</b>{{ source.text }}
              </section>
            </template>
            <span v-else>{{ step.result }}</span>
          </div>
        </details>
        <p v-if="row.answer">{{ row.answer }}</p>
      </article>
      <small v-if="status">{{ status }}</small>
    </div>
    <form @submit.prevent="send">
      <input v-model="text" aria-label="描述路线" maxlength="500" :placeholder="model ? '比较城市、修改里程或查询规则…' : provider === 'westlake' ? '描述路线或想骑的图案…' : '试试在北京骑一个小狗图案…'"/>
      <button v-if="sending" type="button" aria-label="停止生成" @click="stop"><Square :size="13" fill="white"/></button>
      <button v-else aria-label="生成路书" :disabled="busy"><ArrowUp :size="20" :stroke-width="2.5"/></button>
    </form>
    <div class="prompts" v-if="!model">
      <button v-for="p in ['上海小狗图案','南宁小狗图案','环西湖一圈']" :key="p" :disabled="busy" @click="quick(p)">{{ p }}</button>
    </div>
    <template v-else>
      <div v-if="!history.length" class="prompts">
        <button v-for="(prompt,i) in examples" :key="prompt" :disabled="busy" @click="quick(prompt)">{{ i ? '能指定起点吗' : '上海和南宁比一比' }}</button>
      </div>
      <p v-if="!history.length">对话和工具摘要会发给所配置的模型，完整轨迹留在本地。</p>
    </template>
  </section>
</template>
