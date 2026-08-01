import { computed, reactive, watch } from 'vue'
import { tripApi, type ApiItem, type ApiPlanner } from '../api/trips'
import { trips as seedTrips, type Place, type PlaceType, type Trip } from '../data/mock'

const STORAGE_KEY = 'wandermate.frontend.v2'

export interface CreateTripInput {
  city: string
  startDate: string
  days: number
  budget: number
  pace: string
  travelers: number
  interests: string[]
  requirements: string
}

const countryCodes: Record<string, string> = { '东京': 'JP', '大阪': 'JP', '京都': 'JP', '香港': 'HK' }
const clone = <T>(value: T): T => JSON.parse(JSON.stringify(value))

function loadCache(): Trip[] {
  try {
    const stored = localStorage.getItem(STORAGE_KEY)
    return stored ? JSON.parse(stored) as Trip[] : clone(seedTrips)
  } catch {
    return clone(seedTrips)
  }
}

const state = reactive({
  trips: loadCache(),
  loading: false,
  error: '',
  source: 'cache' as 'api' | 'cache',
})

watch(() => state.trips, (value) => localStorage.setItem(STORAGE_KEY, JSON.stringify(value)), { deep: true })

function formatTripDate(startDate: string, days: number) {
  const start = new Date(`${startDate}T12:00:00`)
  const end = new Date(start)
  end.setDate(end.getDate() + days - 1)
  const pad = (value: number) => String(value).padStart(2, '0')
  return {
    full: `${start.getFullYear()}.${pad(start.getMonth() + 1)}.${pad(start.getDate())} — ${pad(end.getMonth() + 1)}.${pad(end.getDate())}`,
    short: `${pad(start.getMonth() + 1)}月${pad(start.getDate())}日`,
  }
}

const statusToUi = (value: string): Trip['status'] =>
  value === 'COMPLETED' ? '已完成' : value === 'UPCOMING' ? '即将出发' : '规划中'
const statusToApi = (value: Trip['status']) =>
  value === '已完成' ? 'COMPLETED' : value === '即将出发' ? 'UPCOMING' : 'PLANNING'
const paceToUi = (value: string) => value === 'RELAXED' ? '轻松' : value === 'FAST' ? '紧凑' : '适中'
const paceToApi = (value: string) => value === '轻松' ? 'RELAXED' : value === '紧凑' ? 'FAST' : 'BALANCED'
const typeToUi = (value: string): PlaceType =>
  value === 'FOOD' ? '美食' : value === 'HOTEL' ? '酒店' : value === 'SHOPPING' ? '购物' : '景点'
const typeToApi = (value: PlaceType) =>
  value === '美食' ? 'FOOD' : value === '酒店' ? 'HOTEL' : value === '购物' ? 'SHOPPING' : 'ATTRACTION'
const durationText = (minutes: number) => minutes % 60 === 0 ? `${minutes / 60}小时` : `${(minutes / 60).toFixed(1)}小时`
const durationMinutes = (value: string) => {
  const number = Number.parseFloat(value)
  return Number.isFinite(number) ? Math.max(15, Math.round(number * 60)) : 60
}

function mapItem(item: ApiItem, day: number, index: number): Place {
  return {
    id: item.id,
    dayId: item.dayId,
    name: item.place.name,
    english: item.place.englishName || item.place.name,
    type: typeToUi(item.place.category),
    time: item.startTime.slice(0, 5),
    duration: durationText(item.durationMinutes),
    transport: item.transportSuggestion || '待规划',
    cost: item.estimatedCost.amount / 100,
    note: item.note || '',
    x: 31 + ((index * 13) % 48),
    y: 31 + ((index * 17) % 43),
    day,
    order: item.sortOrder,
    locked: item.locked,
    completed: item.status === 'COMPLETED',
    itemStatus: item.status as Place['itemStatus'],
    priority: item.priority as Place['priority'],
    address: item.place.address,
    latitude: item.place.latitude,
    longitude: item.place.longitude,
    provider: item.place.provider,
    providerPlaceId: item.place.providerPlaceId,
  }
}

function parseRoutePoints(polyline?: string): [number, number][] {
  if (!polyline) return []
  return polyline.split(';').map((point) => point.split(',').map(Number))
    .filter((point) => point.length === 2 && point.every(Number.isFinite)) as [number, number][]
}

function mapPlanner(planner: ApiPlanner): Trip {
  const date = formatTripDate(planner.trip.startDate, planner.trip.dayCount)
  let itemIndex = 0
  const places = planner.days.flatMap((day) => day.items.map((item) => mapItem(item, day.dayNumber, itemIndex++)))
  return {
    id: planner.trip.id,
    city: planner.trip.city,
    country: planner.trip.country,
    title: planner.trip.title,
    date: date.full,
    dateShort: date.short,
    days: planner.trip.dayCount,
    budget: planner.trip.budget.amount / 100,
    status: statusToUi(planner.trip.status),
    tone: planner.trip.tone,
    places,
    startDate: planner.trip.startDate,
    pace: paceToUi(planner.trip.pace),
    travelers: planner.trip.travelerCount,
    interests: planner.trip.interestTags,
    requirements: planner.trip.specialRequirements,
    dayIds: Object.fromEntries(planner.days.map((day) => [day.dayNumber, day.id])),
    routePoints: Object.fromEntries(planner.days.map((day) => [
      day.dayNumber,
      day.activeRoutePlan?.status === 'ACTIVE'
        ? day.activeRoutePlan.legs.flatMap((leg) => parseRoutePoints(leg.polyline))
        : [],
    ])),
    routeSummaries: Object.fromEntries(planner.days.map((day) => [day.dayNumber, day.activeRoutePlan ? {
      status: day.activeRoutePlan.status,
      distanceMeters: day.activeRoutePlan.distanceMeters,
      travelMinutes: day.activeRoutePlan.travelMinutes,
      walkingMinutes: day.activeRoutePlan.walkingMinutes,
      estimatedTransportCost: day.activeRoutePlan.estimatedTransportCost / 100,
      provider: day.activeRoutePlan.provider,
      calculatedAt: day.activeRoutePlan.calculatedAt,
      warnings: day.activeRoutePlan.warnings,
    } : undefined])),
    version: planner.version,
  }
}

function replaceTrip(trip: Trip) {
  const index = state.trips.findIndex((item) => item.id === trip.id)
  if (index >= 0) state.trips.splice(index, 1, trip)
  else state.trips.unshift(trip)
}

async function refreshTrip(id: string) {
  const trip = mapPlanner(await tripApi.planner(id))
  replaceTrip(trip)
  return trip
}

async function initialize(force = false) {
  if (state.loading || (state.source === 'api' && !force)) return
  state.loading = true
  state.error = ''
  try {
    const summaries = await tripApi.list()
    state.trips.splice(0, state.trips.length, ...await Promise.all(summaries.map((trip) => tripApi.planner(trip.id).then(mapPlanner))))
    state.source = 'api'
  } catch (error) {
    state.error = error instanceof Error ? error.message : '后端连接失败'
    state.source = 'cache'
  } finally {
    state.loading = false
  }
}

function getTrip(id?: string | string[]) {
  const key = Array.isArray(id) ? id[0] : id
  return state.trips.find((trip) => trip.id === key)
}

async function createTrip(input: CreateTripInput) {
  const end = new Date(`${input.startDate}T12:00:00`)
  end.setDate(end.getDate() + input.days - 1)
  const created = await tripApi.create({
    title: `${input.city}·自由行计划`,
    startDate: input.startDate,
    dayCount: input.days,
    budget: { amount: Math.round(input.budget * 100), currency: 'CNY' },
    pace: paceToApi(input.pace),
    travelerCount: input.travelers,
    interestTags: input.interests,
    specialRequirements: input.requirements,
    cities: [{
      cityName: input.city,
      countryCode: countryCodes[input.city] || 'CN',
      arrivalDate: input.startDate,
      departureDate: end.toISOString().slice(0, 10),
      sortOrder: 1,
    }],
  })
  return refreshTrip(created.id)
}

async function updateTrip(id: string, patch: Partial<Trip>) {
  await tripApi.update(id, {
    ...(patch.title !== undefined && { title: patch.title }),
    ...(patch.startDate !== undefined && { startDate: patch.startDate }),
    ...(patch.days !== undefined && { dayCount: patch.days }),
    ...(patch.budget !== undefined && { budget: { amount: Math.round(patch.budget * 100), currency: 'CNY' } }),
    ...(patch.pace !== undefined && { pace: paceToApi(patch.pace) }),
    ...(patch.travelers !== undefined && { travelerCount: patch.travelers }),
    ...(patch.interests !== undefined && { interestTags: patch.interests }),
    ...(patch.requirements !== undefined && { specialRequirements: patch.requirements }),
    ...(patch.status !== undefined && { status: statusToApi(patch.status) }),
  })
  return refreshTrip(id)
}

async function removeTrip(id: string) {
  await tripApi.remove(id)
  const index = state.trips.findIndex((trip) => trip.id === id)
  if (index >= 0) state.trips.splice(index, 1)
}

async function addPlace(tripId: string, place: Omit<Place, 'id' | 'x' | 'y' | 'order'>) {
  const trip = getTrip(tripId)
  const day = place.day || 1
  const dayId = trip?.dayIds?.[day]
  if (!trip || !dayId) throw new Error('找不到对应的每日行程')
  const item = await tripApi.addItem(tripId, dayId, {
    place: {
      name: place.name,
      englishName: place.english,
      category: typeToApi(place.type),
      address: place.address,
      latitude: place.latitude,
      longitude: place.longitude,
      provider: place.provider,
      providerPlaceId: place.providerPlaceId,
    },
    startTime: place.time,
    durationMinutes: durationMinutes(place.duration),
    priority: place.priority || 'WANT_TO_GO',
    estimatedCost: { amount: Math.round(place.cost * 100), currency: 'CNY' },
    note: place.note,
    transportSuggestion: place.transport,
    locked: Boolean(place.locked),
    sortOrder: trip.places.filter((item) => item.day === day).length,
  })
  const refreshed = await refreshTrip(tripId)
  return refreshed.places.find((place) => place.id === item.id) || mapItem(item, day, refreshed.places.length)
}

async function updatePlace(tripId: string, placeId: string, patch: Partial<Place>) {
  const place = getTrip(tripId)?.places.find((item) => item.id === placeId)
  if (!place?.dayId) throw new Error('找不到地点所属行程')
  await tripApi.updateItem(tripId, place.dayId, placeId, {
    ...(patch.time !== undefined && { startTime: patch.time }),
    ...(patch.duration !== undefined && { durationMinutes: durationMinutes(patch.duration) }),
    ...(patch.cost !== undefined && { estimatedCost: { amount: Math.round(patch.cost * 100), currency: 'CNY' } }),
    ...(patch.note !== undefined && { note: patch.note }),
    ...(patch.transport !== undefined && { transportSuggestion: patch.transport }),
    ...(patch.locked !== undefined && { locked: patch.locked }),
    ...(patch.priority !== undefined && { priority: patch.priority }),
    ...(patch.itemStatus !== undefined && { status: patch.itemStatus }),
    ...(patch.completed !== undefined && { status: patch.completed ? 'COMPLETED' : 'PENDING' }),
  })
  const refreshed = await refreshTrip(tripId)
  return refreshed.places.find((item) => item.id === placeId)!
}

async function completePlace(tripId: string, placeId: string) {
  const place = getTrip(tripId)?.places.find((item) => item.id === placeId)
  if (!place?.dayId) throw new Error('找不到地点所属行程')
  await tripApi.completeItem(tripId, place.dayId, placeId)
  const refreshed = await refreshTrip(tripId)
  return refreshed.places.find((item) => item.id === placeId)!
}

async function skipPlace(tripId: string, placeId: string) {
  const place = getTrip(tripId)?.places.find((item) => item.id === placeId)
  if (!place?.dayId) throw new Error('找不到地点所属行程')
  await tripApi.skipItem(tripId, place.dayId, placeId)
  const refreshed = await refreshTrip(tripId)
  return refreshed.places.find((item) => item.id === placeId)!
}

async function removePlace(tripId: string, placeId: string) {
  const trip = getTrip(tripId)
  const place = trip?.places.find((item) => item.id === placeId)
  if (!trip || !place?.dayId) throw new Error('找不到地点所属行程')
  await tripApi.removeItem(tripId, place.dayId, placeId)
  await refreshTrip(tripId)
}

async function reorderDay(tripId: string, day: number, itemIds: string[]) {
  const trip = getTrip(tripId); const dayId = trip?.dayIds?.[day]
  if (!trip || !dayId) throw new Error('找不到对应的每日行程')
  await tripApi.reorderItems(tripId, dayId, trip.version || 0, itemIds)
  return refreshTrip(tripId)
}

async function movePlace(tripId: string, placeId: string, targetDay: number, sortOrder: number, startTime?: string) {
  const trip = getTrip(tripId); const place = trip?.places.find((item) => item.id === placeId)
  const targetDayId = trip?.dayIds?.[targetDay]
  if (!trip || !place?.dayId || !targetDayId) throw new Error('找不到地点或目标日期')
  await tripApi.moveItem(tripId, place.dayId, placeId, { targetDayId, sortOrder, startTime })
  return refreshTrip(tripId)
}

async function optimizeDay(tripId: string, day: number) {
  const trip = getTrip(tripId)
  const dayId = trip?.dayIds?.[day]
  if (!dayId) throw new Error('找不到对应的每日行程')
  await tripApi.generateRoute(tripId, dayId)
  return refreshTrip(tripId)
}


async function activateRoute(tripId: string, day: number, routePlanId: string) {
  const trip = getTrip(tripId)
  const dayId = trip?.dayIds?.[day]
  if (!dayId) throw new Error('找不到对应的每日行程')
  await tripApi.activateRoute(tripId, dayId, routePlanId)
  return refreshTrip(tripId)
}

async function reset() {
  await initialize(true)
}

export function useTripStore() {
  return {
    trips: computed(() => state.trips),
    loading: computed(() => state.loading),
    error: computed(() => state.error),
    source: computed(() => state.source),
    initialize,
    refreshTrip,
    getTrip,
    createTrip,
    updateTrip,
    removeTrip,
    addPlace,
    updatePlace,
    completePlace,
    skipPlace,
    removePlace,
    reorderDay,
    movePlace,
    optimizeDay,
    activateRoute,
    reset,
  }
}
