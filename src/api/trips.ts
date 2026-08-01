export interface ApiMoney {
  amount: number
  currency: string
}

export interface ApiTrip {
  id: string
  city: string
  country: string
  title: string
  startDate: string
  dayCount: number
  budget: ApiMoney
  pace: string
  travelerCount: number
  interestTags: string[]
  specialRequirements: string
  status: string
  tone: string
  version: number
}

export interface ApiPlace {
  id: string
  name: string
  englishName?: string
  category: string
  address?: string
  latitude?: number
  longitude?: number
  provider?: string
  providerPlaceId?: string
}

export interface ApiRouteLeg {
  fromItemId: string
  toItemId: string
  mode: string
  distanceMeters: number
  durationMinutes: number
  polyline?: string
}

export interface ApiRoutePlan {
  id: string
  dayId: string
  version: number
  status: string
  distanceMeters: number
  travelMinutes: number
  walkingMinutes: number
  estimatedTransportCost: number
  orderedItemIds: string[]
  legs: ApiRouteLeg[]
  warnings: string[]
  provider: string
  calculatedAt: string
  activatable: boolean
  activationBlockReason?: string
}

export interface ApiItem {
  id: string
  dayId: string
  startTime: string
  durationMinutes: number
  estimatedCost: ApiMoney
  note: string
  transportSuggestion: string
  locked: boolean
  status: string
  sortOrder: number
  place: ApiPlace
}

export interface ApiDay {
  id: string
  dayNumber: number
  date: string
  title: string
  items: ApiItem[]
  activeRoutePlan?: ApiRoutePlan
}

export interface ApiPlanner {
  trip: ApiTrip
  days: ApiDay[]
  version: number
}

export interface CreateTripPayload {
  title: string
  startDate: string
  dayCount: number
  budget: ApiMoney
  pace: string
  travelerCount: number
  interestTags: string[]
  specialRequirements: string
  cities: Array<{
    cityName: string
    countryCode: string
    arrivalDate: string
    departureDate: string
    sortOrder: number
  }>
}

export interface CreateItemPayload {
  place: {
    name: string
    englishName: string
    category: string
    address?: string
    latitude?: number
    longitude?: number
    provider?: string
    providerPlaceId?: string
  }
  startTime: string
  durationMinutes: number
  priority: string
  estimatedCost: ApiMoney
  note: string
  transportSuggestion: string
  locked: boolean
  sortOrder: number
}

export interface MoveItemPayload {
  targetDayId: string
  sortOrder: number
  startTime?: string
}

interface ErrorEnvelope {
  error?: { message?: string; details?: string[] }
}

export async function apiRequest<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    headers: { 'Content-Type': 'application/json', ...init?.headers },
  })
  if (!response.ok) {
    const body = await response.json().catch(() => ({})) as ErrorEnvelope
    throw new Error(body.error?.details?.join('；') || body.error?.message || `请求失败（${response.status}）`)
  }
  if (response.status === 204) return undefined as T
  const body = await response.json() as { data: T }
  return body.data
}

export const tripApi = {
  list: () => apiRequest<ApiTrip[]>('/api/v1/trips'),
  planner: (tripId: string) => apiRequest<ApiPlanner>(`/api/v1/trips/${tripId}/planner`),
  create: (payload: CreateTripPayload) => apiRequest<ApiTrip>('/api/v1/trips', { method: 'POST', body: JSON.stringify(payload) }),
  update: (tripId: string, payload: Record<string, unknown>) =>
    apiRequest<ApiTrip>(`/api/v1/trips/${tripId}`, { method: 'PATCH', body: JSON.stringify(payload) }),
  remove: (tripId: string) => apiRequest<void>(`/api/v1/trips/${tripId}`, { method: 'DELETE' }),
  addItem: (tripId: string, dayId: string, payload: CreateItemPayload) =>
    apiRequest<ApiItem>(`/api/v1/trips/${tripId}/days/${dayId}/items`, { method: 'POST', body: JSON.stringify(payload) }),
  updateItem: (tripId: string, dayId: string, itemId: string, payload: Record<string, unknown>) =>
    apiRequest<ApiItem>(`/api/v1/trips/${tripId}/days/${dayId}/items/${itemId}`, { method: 'PATCH', body: JSON.stringify(payload) }),
  removeItem: (tripId: string, dayId: string, itemId: string) =>
    apiRequest<void>(`/api/v1/trips/${tripId}/days/${dayId}/items/${itemId}`, { method: 'DELETE' }),
  reorderItems: (tripId: string, dayId: string, version: number, itemIds: string[]) =>
    apiRequest<ApiItem[]>(`/api/v1/trips/${tripId}/days/${dayId}/items/order`, {
      method: 'PUT',
      body: JSON.stringify({ version, items: itemIds.map((itemId, sortOrder) => ({ itemId, sortOrder })) }),
    }),
  moveItem: (tripId: string, dayId: string, itemId: string, payload: MoveItemPayload) =>
    apiRequest<ApiItem>(`/api/v1/trips/${tripId}/days/${dayId}/items/${itemId}/move`, {
      method: 'POST', body: JSON.stringify(payload),
    }),
  completeItem: (tripId: string, dayId: string, itemId: string) =>
    apiRequest<ApiItem>(`/api/v1/trips/${tripId}/days/${dayId}/items/${itemId}/complete`, { method: 'POST' }),
  skipItem: (tripId: string, dayId: string, itemId: string) =>
    apiRequest<ApiItem>(`/api/v1/trips/${tripId}/days/${dayId}/items/${itemId}/skip`, { method: 'POST' }),
  generateRoute: (tripId: string, dayId: string) =>
    apiRequest<ApiRoutePlan>(`/api/v1/trips/${tripId}/days/${dayId}/route-plans/generate`, {
      method: 'POST',
      body: JSON.stringify({
        travelModes: ['WALKING', 'TRANSIT'],
        optimizeFor: 'TIME',
        departureTime: '09:00',
        returnToHotel: false,
        preserveLockedItems: true,
      }),
    }),
  routeHistory: (tripId: string, dayId: string) =>
    apiRequest<ApiRoutePlan[]>(`/api/v1/trips/${tripId}/days/${dayId}/route-plans`),
  activateRoute: (tripId: string, dayId: string, routePlanId: string) =>
    apiRequest<ApiRoutePlan>(`/api/v1/trips/${tripId}/days/${dayId}/route-plans/${routePlanId}/activate`, { method: 'POST' }),
}
