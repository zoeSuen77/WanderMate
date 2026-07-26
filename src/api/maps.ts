import { apiRequest } from './trips'

export interface MapConfig {
  provider: string
  displayEnabled: boolean
  searchEnabled: boolean
  jsKey?: string
  securityCode?: string
  coordinateSystem: string
}

export interface MapPlace {
  provider: string
  providerPlaceId: string
  name: string
  category: string
  address?: string
  latitude: number
  longitude: number
}

let configPromise: Promise<MapConfig> | undefined

export const mapApi = {
  config: () => configPromise ||= apiRequest<MapConfig>('/api/v1/map/config'),
  search: (city: string, keyword: string, category?: string) => {
    const query = new URLSearchParams({ city, keyword })
    if (category) query.set('category', category)
    return apiRequest<MapPlace[]>(`/api/v1/map/places/search?${query}`)
  },
}
