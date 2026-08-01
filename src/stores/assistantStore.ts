import { reactive } from 'vue'
import {
  confirmAssistantProposal,
  rejectAssistantProposal,
  streamAssistantQuery,
  type AssistantProposal,
  type AssistantQueryContext,
  type AssistantSseEvent,
} from '../api/assistant'

export type AssistantMessageStatus = 'pending' | 'completed' | 'warning' | 'error' | 'cancelled'

export interface AssistantToolActivity {
  name: string
  label: string
  status: string
  source?: string
  detail?: string
  data?: unknown
}

export interface AssistantMessage {
  id: string
  role: 'user' | 'assistant'
  text: string
  status: AssistantMessageStatus
  intent?: string
  source?: string
  stage?: string
  tools: AssistantToolActivity[]
  originalQuery?: string
  proposal?: AssistantProposal
  decisionBusy?: boolean
  idempotencyKey?: string
}

interface AssistantSession {
  messages: AssistantMessage[]
  busy: boolean
  controller?: AbortController
}

interface TaskEventData {
  answer?: string
  intent?: string
  status?: string
  source?: string
  text?: string
  label?: string
  name?: string
  detail?: string
  data?: unknown
}

const sessions = reactive<Record<string, AssistantSession>>({})

const toolLabels: Record<string, string> = {
  get_trip_context: '读取旅行行程',
  summarize_budget: '汇总旅行预算',
  check_constraints: '检查时间与预算约束',
  search_places: '搜索地图地点',
  calculate_route: '查询通勤路线',
  get_weather: '查询实时天气',
  create_change_proposal: '生成待确认提案',
  run_planning_graph: '运行复杂规划工作流',
  generate_itinerary_outline: '生成结构化行程候选',
  generate_cross_day_adjustment: '生成跨日调整候选',
  generate_budget_replan: '生成预算删减候选',
  retrieve_user_documents: '检索旅行资料',
}

const createId = () => globalThis.crypto?.randomUUID?.() || `${Date.now()}-${Math.random()}`

function getSession(tripId: string): AssistantSession {
  if (!sessions[tripId]) {
    sessions[tripId] = reactive<AssistantSession>({ messages: [], busy: false })
  }
  return sessions[tripId]
}

function readData(event: AssistantSseEvent): TaskEventData {
  return event.data && typeof event.data === 'object' ? event.data as TaskEventData : {}
}

function handleEvent(message: AssistantMessage, event: AssistantSseEvent) {
  const data = readData(event)
  if (event.event === 'run.started') {
    message.intent = data.intent
    message.stage = '正在理解问题'
  } else if (event.event === 'stage.changed') {
    message.stage = data.label || '正在执行只读查询'
  } else if (event.event === 'tool.completed' && data.name) {
    const activity: AssistantToolActivity = {
      name: data.name,
      label: toolLabels[data.name] || data.name,
      status: data.status || 'COMPLETED',
      source: data.source,
      detail: data.detail,
    }
    const index = message.tools.findIndex((tool) => tool.name === activity.name)
    if (index >= 0) message.tools.splice(index, 1, activity)
    else message.tools.push(activity)
  } else if (event.event === 'assistant.delta' && data.text) {
    message.text += data.text
  } else if (event.event === 'run.completed') {
    if (data.answer) message.text = data.answer
    message.intent = data.intent || message.intent
    message.source = data.source
    message.stage = ''
    if (data.status === 'NEEDS_CONFIRMATION' && data.data && typeof data.data === 'object') {
      message.proposal = data.data as AssistantProposal
    }
    message.status = data.status === 'UNAVAILABLE' ? 'warning' : 'completed'
  } else if (event.event === 'run.failed') {
    message.text = data.detail || '助手查询失败'
    message.stage = ''
    message.status = 'error'
  }
}

async function send(
  tripId: string,
  query: string,
  context: AssistantQueryContext = {},
) {
  const text = query.trim()
  const session = getSession(tripId)
  if (!text || session.busy) return

  const userMessage: AssistantMessage = {
    id: createId(),
    role: 'user',
    text,
    status: 'completed',
    tools: [],
  }
  const assistantMessage: AssistantMessage = {
    id: createId(),
    role: 'assistant',
    text: '',
    status: 'pending',
    stage: '正在连接旅行助手',
    tools: [],
    originalQuery: text,
  }
  session.messages.push(userMessage, assistantMessage)
  session.busy = true
  const controller = new AbortController()
  session.controller = controller

  try {
    await streamAssistantQuery(
      tripId,
      text,
      context,
      (event) => handleEvent(assistantMessage, event),
      controller.signal,
    )
    if (assistantMessage.status === 'pending') {
      assistantMessage.status = 'error'
      assistantMessage.stage = ''
      assistantMessage.text = '助手响应已结束，但没有返回最终结果。'
    }
  } catch (error) {
    assistantMessage.stage = ''
    if (error instanceof DOMException && error.name === 'AbortError') {
      assistantMessage.status = 'cancelled'
      assistantMessage.text = assistantMessage.text || '已停止本次查询。'
    } else {
      assistantMessage.status = 'error'
      assistantMessage.text = error instanceof Error ? error.message : '助手暂时不可用'
    }
  } finally {
    if (session.controller === controller) session.controller = undefined
    session.busy = false
  }
}


async function confirm(tripId: string, message: AssistantMessage) {
  if (!message.proposal || message.decisionBusy) return false
  message.decisionBusy = true
  try {
    message.idempotencyKey ||= `proposal-${message.proposal.id}-${createId()}`
    const result = await confirmAssistantProposal(tripId, message.proposal.id, message.idempotencyKey)
    message.proposal = result.proposal
    message.text += '\n\n已确认并写入行程。'
    return true
  } catch (error) {
    message.status = 'error'
    message.text += `\n\n确认失败：${error instanceof Error ? error.message : '未知错误'}`
    return false
  } finally {
    message.decisionBusy = false
  }
}

async function reject(tripId: string, message: AssistantMessage) {
  if (!message.proposal || message.decisionBusy) return
  message.decisionBusy = true
  try {
    const result = await rejectAssistantProposal(tripId, message.proposal.id)
    message.proposal = result.proposal
    message.text += '\n\n已拒绝，本次没有修改行程。'
  } catch (error) {
    message.status = 'error'
    message.text += `\n\n拒绝失败：${error instanceof Error ? error.message : '未知错误'}`
  } finally {
    message.decisionBusy = false
  }
}

function cancel(tripId: string) {
  getSession(tripId).controller?.abort()
}

function clear(tripId: string) {
  const session = getSession(tripId)
  session.controller?.abort()
  session.messages.splice(0)
}

export function useAssistantStore() {
  return { getSession, send, confirm, reject, cancel, clear }
}
