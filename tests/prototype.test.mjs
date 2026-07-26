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
  assert.match(planner, /VueDraggable/)
  assert.match(planner, /handle="\.drag-handle"/)
  assert.match(planner, /keydown\.alt\.up/)
  assert.match(planner, /movePlaceBy/)
  assert.doesNotMatch(planner, /演示评分|StarFilled/)
  assert.match(detail, /routeTotals/)
  assert.doesNotMatch(detail, /totalPlaces \* 3\.1/)
})
