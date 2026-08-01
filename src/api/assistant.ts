import { apiRequest, type ApiPlanner } from './trips'
export interface AssistantGeoPoint {
  latitude: number
  longitude: number
}

export interface AssistantQueryContext {
  city?: string
  selectedDayId?: string
  selectedItemId?: string
  routeOrigin?: AssistantGeoPoint
  routeDestination?: AssistantGeoPoint
  travelMode?: 'WALKING' | 'DRIVING' | 'TRANSIT' | 'BICYCLING'
}

export interface AssistantSseEvent<T = unknown> {
  id?: string
  event: string
  data: T
}

interface ErrorEnvelope {
  error?: { message?: string; details?: string[] }
}

export function parseAssistantSseBlock(block: string): AssistantSseEvent | null {
  let id: string | undefined
  let event = 'message'
  const dataLines: string[] = []

  for (const line of block.replace(/\r/g, '').split('\n')) {
    if (!line || line.startsWith(':')) continue
    const separator = line.indexOf(':')
    const field = separator === -1 ? line : line.slice(0, separator)
    const value = separator === -1 ? '' : line.slice(separator + 1).replace(/^ /, '')
    if (field === 'id') id = value
    else if (field === 'event') event = value
    else if (field === 'data') dataLines.push(value)
  }

  if (!dataLines.length) return null
  const rawData = dataLines.join('\n')
  let data: unknown = rawData
  try {
    data = JSON.parse(rawData)
  } catch {
    // SSE also permits plain-text data.
  }
  return { id, event, data }
}

export async function streamAssistantQuery(
  tripId: string,
  message: string,
  context: AssistantQueryContext,
  onEvent: (event: AssistantSseEvent) => void,
  signal?: AbortSignal,
): Promise<void> {
  const response = await fetch(`/api/v1/trips/${tripId}/assistant/query`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream, application/json',
    },
    body: JSON.stringify({ message, context }),
    signal,
  })

  if (!response.ok) {
    const body = await response.json().catch(() => ({})) as ErrorEnvelope
    throw new Error(body.error?.details?.join('；') || body.error?.message || `助手请求失败（${response.status}）`)
  }
  if (!response.body) throw new Error('浏览器不支持流式响应')

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  while (true) {
    const { done, value } = await reader.read()
    buffer += decoder.decode(value, { stream: !done }).replace(/\r\n/g, '\n')
    const blocks = buffer.split('\n\n')
    buffer = blocks.pop() ?? ''
    for (const block of blocks) {
      const event = parseAssistantSseBlock(block)
      if (event) onEvent(event)
    }
    if (done) break
  }
  const finalEvent = parseAssistantSseBlock(buffer)
  if (finalEvent) onEvent(finalEvent)
}


export interface AssistantProposalOperation {
  operationType: 'ADD_ITEM' | 'DELETE_ITEM' | 'MOVE_ITEM'
  itemId?: string
  sourceDayId?: string
  targetDayId?: string
  before?: Record<string, unknown>
  after?: Record<string, unknown>
}

export interface AssistantProposal {
  id: string
  tripId: string
  baseTripVersion: number
  status: 'PENDING_CONFIRMATION' | 'APPLIED' | 'REJECTED' | 'CONFLICTED' | 'EXPIRED'
  summary: string
  budgetDeltaMinor?: number
  constraintReport?: Record<string, unknown>
  operations: AssistantProposalOperation[]
  createdAt: string
  decidedAt?: string
  appliedAt?: string
}

export interface AssistantProposalDecision {
  proposal: AssistantProposal
  planner: ApiPlanner
}

export const confirmAssistantProposal = (tripId: string, proposalId: string, idempotencyKey: string) =>
  apiRequest<AssistantProposalDecision>(`/api/v1/trips/${tripId}/assistant/proposals/${proposalId}/confirm`, {
    method: 'POST', headers: { 'Idempotency-Key': idempotencyKey },
  })

export const rejectAssistantProposal = (tripId: string, proposalId: string) =>
  apiRequest<AssistantProposalDecision>(`/api/v1/trips/${tripId}/assistant/proposals/${proposalId}/reject`, {
    method: 'POST',
  })
