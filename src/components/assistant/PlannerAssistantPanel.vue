<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ChatDotRound, Close, Delete, Location, Promotion, RefreshRight } from '@element-plus/icons-vue'
import type { AssistantQueryContext } from '../../api/assistant'
import { useAssistantStore, type AssistantMessage } from '../../stores/assistantStore'

const props = defineProps<{
  tripId: string
  city: string
  selectedDayId?: string
  selectedItemId?: string
  hasSelectedPlace: boolean
}>()
const emit = defineEmits<{ 'show-place': []; 'proposal-applied': [] }>()

const store = useAssistantStore()
const session = computed(() => store.getSession(props.tripId))
const draft = ref('')
const messageList = ref<HTMLElement>()
const suggestions = computed(() => [
  '今天有哪些安排', '预算还剩多少', '生成完整行程', '把宽窄巷子加入今天',
  ...(props.selectedItemId ? ['把这个地点移到第2天', '删除这个地点'] : []),
  '检查一下时间冲突',
])

const context = computed<AssistantQueryContext>(() => ({
  city: props.city,
  selectedDayId: props.selectedDayId,
  selectedItemId: props.selectedItemId,
  travelMode: 'TRANSIT',
}))

watch(
  () => [session.value.messages.length, session.value.messages.at(-1)?.text],
  async () => {
    await nextTick()
    messageList.value?.scrollTo({ top: messageList.value.scrollHeight, behavior: 'smooth' })
  },
)

function submit(value = draft.value) {
  const query = value.trim()
  if (!query || session.value.busy) return
  draft.value = ''
  void store.send(props.tripId, query, context.value)
}

function retry(message: AssistantMessage) {
  if (message.originalQuery) submit(message.originalQuery)
}

function handleComposerKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing) return
  event.preventDefault()
  submit()
}

const operationLabel = (value?: string) => ({
  ADD_ITEM: '添加地点', DELETE_ITEM: '删除地点', MOVE_ITEM: '移动地点',
}[value || ''] || value || '修改行程')

const proposalLabel = (message: AssistantMessage) => {
  const operations = message.proposal?.operations || []
  if (operations.length <= 1) return operationLabel(operations[0]?.operationType)
  if (operations.every(operation => operation.operationType === 'ADD_ITEM')) return `完整行程 · ${operations.length} 个地点`
  if (operations.every(operation => operation.operationType === 'MOVE_ITEM')) return `跨日调整 · ${operations.length} 项`
  if (operations.every(operation => operation.operationType === 'DELETE_ITEM')) return `预算优化 · ${operations.length} 个地点`
  return `修改行程 · ${operations.length} 项`
}

function budgetSummary(message: AssistantMessage) {
  const proposal = message.proposal
  const report = proposal?.constraintReport
  if (!proposal || !report || typeof proposal.budgetDeltaMinor !== 'number' || proposal.budgetDeltaMinor >= 0) return ''
  const target = Number(report.targetBudgetMinor)
  const proposed = Number(report.proposedTotalMinor)
  if (!Number.isFinite(target) || !Number.isFinite(proposed)) return ''
  return `预计节省 ¥${Math.abs(proposal.budgetDeltaMinor / 100).toFixed(2)} · 调整后 ¥${(proposed / 100).toFixed(2)} / 目标 ¥${(target / 100).toFixed(2)}`
}

function proposalItem(operation: NonNullable<AssistantMessage['proposal']>['operations'][number]) {
  const item = operation.after?.item
  return item && typeof item === 'object' ? item as Record<string, unknown> : undefined
}

function proposalPlaceName(operation: NonNullable<AssistantMessage['proposal']>['operations'][number]) {
  const place = proposalItem(operation)?.place
  if (place && typeof place === 'object') return String((place as Record<string, unknown>).name || '地点')
  return String(operation.after?.displayName || operation.before?.displayName || '地点')
}

function proposalStartTime(operation: NonNullable<AssistantMessage['proposal']>['operations'][number]) {
  return String(proposalItem(operation)?.startTime || operation.after?.startTime || '')
}

async function confirmProposal(message: AssistantMessage) {
  if (await store.confirm(props.tripId, message)) emit('proposal-applied')
}

const sourceLabel = (source?: string) => ({
  BUSINESS_DATABASE: '业务数据库',
  AMAP: '高德地图',
  MAP_PROVIDER: '地图服务',
  OPENAI: 'OpenAI',
  LANGGRAPH_CHECKPOINT: '规划检查点',
  DETERMINISTIC_TOOL: '确定性校验',
  RAG: '用户旅行资料',
}[source || ''] || source || '')
</script>

<template>
  <aside class="planner-assistant-panel" aria-label="WanderMate 旅行助手">
    <nav class="planner-side-tabs" role="tablist" aria-label="右侧面板">
      <button type="button" role="tab" :aria-selected="false" :disabled="!hasSelectedPlace" @click="emit('show-place')">
        <Location />地点详情
      </button>
      <button type="button" role="tab" aria-selected="true" class="active">
        <ChatDotRound />AI 助手
      </button>
    </nav>

    <header class="assistant-panel-header">
      <div><span aria-hidden="true">✦</span><div><small>WANDERMATE</small><h2>旅行助手</h2></div></div>
      <span class="assistant-readonly-badge">确认后写入</span>
    </header>

    <div ref="messageList" class="assistant-messages" aria-live="polite">
      <section v-if="!session.messages.length" class="assistant-welcome">
        <span aria-hidden="true">✦</span>
        <h3>想先了解哪一部分？</h3>
        <p>我可以查询行程，也能为空白旅行生成完整计划、调整已有行程的跨日安排，或提出单地点添加、删除和移动建议。所有修改都要由你确认后才会写入。</p>
        <div class="assistant-suggestions">
          <button v-for="suggestion in suggestions" :key="suggestion" type="button" @click="submit(suggestion)">
            {{ suggestion }}
          </button>
        </div>
      </section>

      <article
        v-for="message in session.messages"
        :key="message.id"
        class="assistant-message"
        :class="[message.role, message.status]"
      >
        <div class="assistant-message-avatar" aria-hidden="true">{{ message.role === 'assistant' ? '✦' : '你' }}</div>
        <div class="assistant-message-content">
          <p v-if="message.text">{{ message.text }}</p>
          <p v-else-if="message.status === 'pending'" class="assistant-thinking">
            <i /><i /><i /><span>{{ message.stage }}</span>
          </p>
          <ul v-if="message.tools.length" class="assistant-tool-list" aria-label="工具调用结果">
            <li v-for="tool in message.tools" :key="tool.name" :class="tool.status.toLowerCase()">
              <span>{{ tool.status === 'COMPLETED' ? '✓' : tool.status === 'UNAVAILABLE' ? '!' : '×' }}</span>
              <div><b>{{ tool.label }}</b><small>{{ sourceLabel(tool.source) || tool.detail || tool.status }}</small></div>
            </li>
          </ul>
          <section v-if="message.proposal" class="assistant-proposal" :class="message.proposal.status.toLowerCase()">
            <header><span>待确认修改</span><b>{{ proposalLabel(message) }}</b></header>
            <p>{{ message.proposal.summary }}</p>
            <p v-if="budgetSummary(message)" class="assistant-proposal-budget">{{ budgetSummary(message) }}</p>
            <ul v-if="message.proposal.operations.length > 1" class="assistant-proposal-items">
              <li v-for="(operation, index) in message.proposal.operations.slice(0, 6)" :key="`${operation.targetDayId}-${index}`">
                <span>{{ proposalStartTime(operation) }}</span>{{ proposalPlaceName(operation) }}
              </li>
              <li v-if="message.proposal.operations.length > 6">另有 {{ message.proposal.operations.length - 6 }} 个地点…</li>
            </ul>
            <small>基于行程版本 {{ message.proposal.baseTripVersion }} · 共 {{ message.proposal.operations.length }} 个操作</small>
            <div v-if="message.proposal.status === 'PENDING_CONFIRMATION'">
              <button type="button" :disabled="message.decisionBusy" @click="store.reject(tripId, message)">拒绝</button>
              <button type="button" class="confirm" :disabled="message.decisionBusy" @click="confirmProposal(message)">
                {{ message.decisionBusy ? '处理中…' : '确认应用' }}
              </button>
            </div>
            <strong v-else>{{ message.proposal.status === 'APPLIED' ? '✓ 已应用' : message.proposal.status === 'REJECTED' ? '已拒绝' : '提案不可用' }}</strong>
          </section>
          <footer v-if="message.role === 'assistant' && message.status !== 'pending'">
            <span v-if="message.source">来源：{{ sourceLabel(message.source) }}</span>
            <button v-if="message.status === 'error' || message.status === 'cancelled'" type="button" @click="retry(message)">
              <RefreshRight />重试
            </button>
          </footer>
        </div>
      </article>
    </div>

    <div class="assistant-composer">
      <div class="assistant-composer-meta">
        <span>Day {{ selectedDayId ? '已选择' : '未选择' }} · {{ city }}</span>
        <button v-if="session.messages.length && !session.busy" type="button" @click="store.clear(tripId)">
          <Delete />清空
        </button>
      </div>
      <textarea
        v-model="draft"
        rows="2"
        maxlength="2000"
        aria-label="向旅行助手提问"
        placeholder="询问行程、预算、冲突或路线…"
        :disabled="session.busy"
        @keydown="handleComposerKeydown"
      />
      <button v-if="session.busy" class="assistant-stop" type="button" @click="store.cancel(tripId)">
        <Close />停止
      </button>
      <button v-else class="assistant-send" type="button" :disabled="!draft.trim()" @click="submit()">
        <Promotion />发送
      </button>
      <small>查询直接返回；完整生成和地点修改都会先生成提案，只有确认后才由 Spring 写入。</small>
    </div>
  </aside>
</template>
