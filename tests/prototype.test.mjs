import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'

test('Vue app exposes all five routes', async () => {
  const router = await readFile(new URL('../src/router/index.ts', import.meta.url), 'utf8')
  for (const route of ["path: '/'", "path: '/trips/new'", "path: '/planner/:id?'", "path: '/plans'", "path: '/trips/:id'"]) {
    assert.match(router, new RegExp(route.replace(/[/?]/g, '\\$&')))
  }
  assert.match(router, /component: \(\) => import\(/)
})

test('frontend connects to the local backend and supports real map with static fallback', async () => {
  const [api, mapApi, vite, map, realMap] = await Promise.all([
    readFile(new URL('../src/api/trips.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/api/maps.ts', import.meta.url), 'utf8'),
    readFile(new URL('../vite.config.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/MapCanvas.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/RealMap.vue', import.meta.url), 'utf8'),
  ])
  assert.match(api, /fetch\(path/)
  assert.match(api, /\/api\/v1\/trips/)
  assert.match(api, /routeHistory/)
  assert.match(api, /activateRoute/)
  assert.match(vite, /localhost:8080/)
  assert.match(mapApi, /\/api\/v1\/map\/places\/search/)
  assert.match(map, /RealMap/)
  assert.match(map, /map-paper/)
  assert.match(realMap, /webapi\.amap\.com/)
})

test('all data-changing pages use the shared API-backed trip store', async () => {
  const [store, home, create, planner, plans, detail] = await Promise.all([
    readFile(new URL("../src/stores/tripStore.ts", import.meta.url), 'utf8'),
    readFile(new URL("../src/views/HomeView.vue", import.meta.url), 'utf8'),
    readFile(new URL("../src/views/CreateTripView.vue", import.meta.url), 'utf8'),
    readFile(new URL("../src/views/PlannerView.vue", import.meta.url), 'utf8'),
    readFile(new URL("../src/views/PlansView.vue", import.meta.url), 'utf8'),
    readFile(new URL("../src/views/TripDetailView.vue", import.meta.url), 'utf8'),
  ])
  assert.match(store, /tripApi\.create/)
  assert.match(store, /tripApi\.addItem/)
  assert.match(store, /tripApi\.generateRoute/)
  assert.match(store, /localStorage\.setItem/)
  assert.match(store, /function createTrip/)
  assert.match(store, /function addPlace/)
  assert.match(store, /function updateTrip/)
  assert.match(store, /function removeTrip/)
  for (const view of [home, create, planner, plans, detail]) assert.match(view, /useTripStore/)
  assert.match(store, /function reorderDay/)
  assert.match(store, /function movePlace/)
  assert.match(planner, /routeStatusText/)
  assert.match(planner, /openRouteHistory/)
  assert.match(planner, /查看路线历史/)
  assert.match(planner, /activateHistoricalRoute/)
  assert.match(planner, /只有地点、时间和约束仍兼容/)
  assert.match(planner, /VueDraggable/)
  assert.match(planner, /handle="\.drag-handle"/)
  assert.match(planner, /keydown\.alt\.up/)
  assert.match(planner, /movePlaceBy/)
  assert.match(planner, /PlannerMobileNav/)
  assert.match(planner, /mobile-view-\${mobileView}/)
  assert.match(planner, /PlannerAssistantPanel/)
  assert.doesNotMatch(planner, /演示评分|StarFilled/)
  assert.match(detail, /routeTotals/)
  assert.doesNotMatch(detail, /totalPlaces \* 3\.1/)
})

test('mobile planner provides itinerary, map, and an interactive read-only assistant view', async () => {
  const [planner, navigation, styles] = await Promise.all([
    readFile(new URL('../src/views/PlannerView.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/planner/PlannerMobileNav.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/styles/functional.css', import.meta.url), 'utf8'),
  ])
  assert.match(planner, /mobile-view-\${mobileView}/)
  assert.match(planner, /PlannerAssistantPanel/)
  assert.match(planner, /sidePanelMode/)
  assert.match(planner, /@show-place/)
  assert.doesNotMatch(planner, /旅行助手即将接入/)
  for (const view of ['itinerary', 'map', 'assistant']) assert.match(navigation, new RegExp(`value: '${view}'`))
  assert.match(navigation, /role="tablist"/)
  assert.match(navigation, /aria-selected/)
  assert.match(styles, /@media\(max-width:767px\)/)
  assert.match(styles, /mobile-view-itinerary/)
  assert.match(styles, /mobile-view-map/)
  assert.match(styles, /mobile-view-assistant/)
})

test('mobile place detail becomes an accessible bottom sheet without changing desktop data flow', async () => {
  const [planner, detail, styles] = await Promise.all([
    readFile(new URL('../src/views/PlannerView.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/planner/PlaceDetailPanel.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/styles/functional.css', import.meta.url), 'utf8'),
  ])
  assert.match(planner, /PlaceDetailPanel/)
  assert.match(planner, /closePlaceDetail/)
  assert.match(planner, /detailTrigger/)
  assert.match(planner, /removePlaceFromDetail/)
  assert.match(detail, /role="dialog"/)
  assert.match(detail, /@keydown.esc.stop/)
  assert.match(detail, /mobile-detail-backdrop/)
  assert.match(detail, /closeButton\.value\?\.focus/)
  assert.match(detail, /emit\('toggle-lock'/)
  assert.match(styles, /\.place-detail-panel\{position:fixed!important/)
  assert.match(styles, /bottom:calc\(70px \+ env\(safe-area-inset-bottom\)\)/)
  assert.match(styles, /max-height:min\(68dvh,620px\)/)
  assert.match(styles, /prefers-reduced-motion:reduce/)
})


test("frontend provides a typed Spring SSE assistant client for the planner assistant UI", async () => {
  const assistant = await readFile(new URL("../src/api/assistant.ts", import.meta.url), "utf8")
  assert.match(assistant, /streamAssistantQuery/)
  assert.match(assistant, /assistant\/query/)
  assert.match(assistant, /Accept: .text\/event-stream, application\/json./)
  assert.match(assistant, /parseAssistantSseBlock/)
  assert.match(assistant, /AbortSignal/)
})

test("planner assistant keeps SSE sessions per trip and exposes accessible recovery controls", async () => {
  const [panel, store, styles] = await Promise.all([
    readFile(new URL("../src/components/assistant/PlannerAssistantPanel.vue", import.meta.url), "utf8"),
    readFile(new URL("../src/stores/assistantStore.ts", import.meta.url), "utf8"),
    readFile(new URL("../src/styles/functional.css", import.meta.url), "utf8"),
  ])
  assert.match(panel, /role="tablist"/)
  assert.match(panel, /aria-live="polite"/)
  assert.match(panel, /确认后写入/)
  assert.match(panel, /只有确认后才由 Spring 写入/)
  assert.match(panel, /handleComposerKeydown/)
  assert.match(panel, /store\.cancel/)
  assert.match(panel, /retry\(message\)/)
  assert.match(store, /streamAssistantQuery/)
  assert.match(store, /AbortController/)
  assert.match(store, /run\.completed/)
  assert.match(store, /tool\.completed/)
  assert.doesNotMatch(store, /tripApi\.(addItem|updateItem|deleteItem)/)
  assert.match(store, /confirmAssistantProposal/)
  assert.match(store, /idempotencyKey/)
  assert.match(panel, /assistant-proposal/)
  assert.match(panel, /确认应用/)
  assert.match(panel, /proposal-applied/)
  assert.match(styles, /\.planner-assistant-panel/)
  assert.match(styles, /mobile-view-assistant \.planner-assistant-panel/)
  assert.match(styles, /prefers-reduced-motion:reduce/)
})


test("simple assistant writes require proposal confirmation and Spring idempotency", async () => {
  const [api, planner, backend, agent] = await Promise.all([
    readFile(new URL("../src/api/assistant.ts", import.meta.url), "utf8"),
    readFile(new URL("../src/views/PlannerView.vue", import.meta.url), "utf8"),
    readFile(new URL("../backend/src/main/java/com/wandermate/api/service/AssistantProposalService.java", import.meta.url), "utf8"),
    readFile(new URL("../agent-service/app/agent/service.py", import.meta.url), "utf8"),
  ])
  assert.match(api, /Idempotency-Key/)
  assert.match(api, /proposals\/\$\{proposalId\}\/confirm/)
  assert.match(api, /proposals\/\$\{proposalId\}\/reject/)
  assert.match(planner, /selected-item-id/)
  assert.match(planner, /handleProposalApplied/)
  assert.match(backend, /PENDING_CONFIRMATION/)
  assert.match(backend, /MAX_SIMPLE_OPERATIONS = 1/)
  assert.match(backend, /TRIP_VERSION_CONFLICT/)
  assert.match(backend, /IdempotencyRecordEntity/)
  assert.match(backend, /OPERATION_NOT_ALLOWED/)
  assert.match(agent, /TaskStatus.NEEDS_CONFIRMATION/)
  assert.match(agent, /create_simple_proposal/)
})


test('full itinerary planning stays behind the same confirmation boundary', async () => {
  const store = await readFile(new URL('../src/stores/assistantStore.ts', import.meta.url), 'utf8')
  const panel = await readFile(new URL('../src/components/assistant/PlannerAssistantPanel.vue', import.meta.url), 'utf8')
  const backend = await readFile(new URL('../backend/src/main/java/com/wandermate/api/service/AssistantProposalService.java', import.meta.url), 'utf8')
  assert.match(store, /run_planning_graph: '运行复杂规划工作流'/)
  assert.match(store, /generate_itinerary_outline/)
  assert.match(store, /data.status === 'NEEDS_CONFIRMATION'/)
  assert.doesNotMatch(store, /data.status === 'DRAFT_READY'.*message.proposal/s)
  assert.match(panel, /完整行程/)
  assert.match(panel, /operations\.slice\(0, 6\)/)
  assert.match(backend, /createFullItinerary/)
  assert.match(backend, /FULL_ITINERARY_REQUIRES_EMPTY_TRIP/)
})

test('cross-day planning previews multiple moves behind the confirmation boundary', async () => {
  const panel = await readFile(new URL('../src/components/assistant/PlannerAssistantPanel.vue', import.meta.url), 'utf8')
  const store = await readFile(new URL('../src/stores/assistantStore.ts', import.meta.url), 'utf8')
  const backend = await readFile(new URL('../backend/src/main/java/com/wandermate/api/service/AssistantProposalService.java', import.meta.url), 'utf8')
  assert.match(panel, /跨日调整 · \$\{operations\.length\} 项/)
  assert.match(panel, /operation\.after\?\.displayName/)
  assert.match(store, /generate_cross_day_adjustment: '生成跨日调整候选'/)
  assert.match(backend, /createCrossDay/)
  assert.match(backend, /validateCrossDayOperations/)
  assert.match(backend, /TaskType\.CROSS_DAY_ADJUSTMENT/)
})

test('budget replanning previews deterministic savings behind the confirmation boundary', async () => {
  const [api, panel, store, backend] = await Promise.all([
    readFile(new URL('../src/api/assistant.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/assistant/PlannerAssistantPanel.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/stores/assistantStore.ts', import.meta.url), 'utf8'),
    readFile(new URL('../backend/src/main/java/com/wandermate/api/service/AssistantProposalService.java', import.meta.url), 'utf8'),
  ])
  assert.match(api, /budgetDeltaMinor\?: number/)
  assert.match(api, /constraintReport\?: Record<string, unknown>/)
  assert.match(panel, /预算优化 · \$\{operations\.length\} 个地点/)
  assert.match(panel, /预计节省 ¥/)
  assert.match(panel, /proposal\.budgetDeltaMinor/)
  assert.match(store, /generate_budget_replan: '生成预算删减候选'/)
  assert.match(backend, /TaskType\.BUDGET_REPLAN/)
  assert.match(backend, /validateBudgetOperations/)
  assert.match(backend, /PROTECTED_BUDGET_ITEM/)
})

test('assistant labels user knowledge retrieval as RAG without adding a second agent', async () => {
  const store = await readFile(new URL('../src/stores/assistantStore.ts', import.meta.url), 'utf8')
  const panel = await readFile(new URL('../src/components/assistant/PlannerAssistantPanel.vue', import.meta.url), 'utf8')
  assert.match(store, /retrieve_user_documents: '检索旅行资料'/)
  assert.match(panel, /RAG: '用户旅行资料'/)
})

test('today mode uses persisted trip state and dedicated complete or skip endpoints without fake weather', async () => {
  const [router, today, store, api, detail, shell] = await Promise.all([
    readFile(new URL('../src/router/index.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/views/TodayTripView.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/stores/tripStore.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/api/trips.ts', import.meta.url), 'utf8'),
    readFile(new URL('../src/views/TripDetailView.vue', import.meta.url), 'utf8'),
    readFile(new URL('../src/components/AppShell.vue', import.meta.url), 'utf8'),
  ])
  assert.match(router, /path: '\/trips\/:id\/today'/)
  assert.match(router, /TodayTripView/)
  assert.match(today, /tripDayState/)
  assert.match(today, /下一站/)
  assert.match(today, /天气服务尚未配置/)
  assert.match(today, /当前不展示模拟天气/)
  assert.match(today, /MapCanvas/)
  assert.match(today, /store\.completePlace/)
  assert.match(today, /store\.skipPlace/)
  assert.match(today, /env\(safe-area-inset-bottom\)/)
  assert.match(store, /tripApi\.completeItem/)
  assert.match(store, /tripApi\.skipItem/)
  assert.match(api, /\/complete/)
  assert.match(api, /\/skip/)
  assert.match(detail, /\/trips\/\$\{trip\.id\}\/today/)
  assert.match(shell, /trip-today/)
})
