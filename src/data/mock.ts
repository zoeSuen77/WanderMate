export type PlaceType = '景点' | '美食' | '酒店' | '购物'

export interface Place {
  id: string
  name: string
  english: string
  type: PlaceType
  time: string
  duration: string
  transport: string
  cost: number
  note: string
  x: number
  y: number
  day?: number
  order?: number
  locked?: boolean
  completed?: boolean
  dayId?: string
  address?: string
  latitude?: number
  longitude?: number
  provider?: string
  providerPlaceId?: string
  priority?: 'MUST_GO' | 'WANT_TO_GO' | 'OPTIONAL'
  itemStatus?: 'PENDING' | 'COMPLETED' | 'SKIPPED'
}

export interface RouteSummary {
  status: 'ACTIVE' | 'STALE' | 'SUPERSEDED' | 'FAILED' | 'DRAFT' | string
  distanceMeters: number
  travelMinutes: number
  walkingMinutes: number
  estimatedTransportCost: number
  provider: string
  calculatedAt: string
  warnings: string[]
}

export interface Trip {
  id: string
  city: string
  country: string
  title: string
  date: string
  dateShort: string
  days: number
  budget: number
  status: '规划中' | '已完成' | '即将出发'
  tone: string
  places: Place[]
  startDate?: string
  pace?: string
  travelers?: number
  interests?: string[]
  requirements?: string
  dayIds?: Record<number, string>
  version?: number
  routePoints?: Record<number, [number, number][]>
  routeSummaries?: Record<number, RouteSummary | undefined>
}

export const trips: Trip[] = [
  {
    id: 'chongqing', city: '重庆', country: 'CHINA', title: '山城食光漫游', date: '2026.08.12 — 08.16', dateShort: '08月12日', days: 5, budget: 4800, status: '即将出发', tone: '#d95f46',
    places: [
      { id: 'cq1', name: '解放碑', english: 'Jiefangbei', type: '景点', time: '09:30', duration: '1.5小时', transport: '步行 8 分钟', cost: 0, note: '早上人少，适合拍照', x: 45, y: 52 },
      { id: 'cq2', name: '八一好吃街', english: 'Bayi Food Street', type: '美食', time: '11:30', duration: '1小时', transport: '步行 6 分钟', cost: 120, note: '小面、酸辣粉和山城汤圆', x: 51, y: 58 },
      { id: 'cq3', name: '洪崖洞', english: 'Hongya Cave', type: '景点', time: '18:00', duration: '2小时', transport: '地铁 1 站', cost: 0, note: '亮灯前到达江对岸', x: 62, y: 43 },
      { id: 'cq4', name: '来福士洲际酒店', english: 'InterContinental Raffles City', type: '酒店', time: '21:00', duration: '住宿', transport: '打车 10 分钟', cost: 760, note: '靠近朝天门', x: 71, y: 34 },
    ],
  },
  {
    id: 'shanghai', city: '上海', country: 'CHINA', title: '海上艺术周末', date: '2026.09.04 — 09.06', dateShort: '09月04日', days: 3, budget: 3200, status: '规划中', tone: '#355c55',
    places: [
      { id: 'sh1', name: '武康大楼', english: 'Wukang Mansion', type: '景点', time: '09:00', duration: '1小时', transport: '地铁 10 号线', cost: 0, note: '法梧树下散步', x: 36, y: 61 },
      { id: 'sh2', name: 'West Bund Museum', english: 'West Bund Museum', type: '景点', time: '14:00', duration: '2.5小时', transport: '打车 18 分钟', cost: 120, note: '提前预约特展', x: 46, y: 73 },
      { id: 'sh3', name: '和府新华路店', english: 'Hefu Noodle', type: '美食', time: '12:00', duration: '1小时', transport: '步行 12 分钟', cost: 88, note: '安静吃午饭', x: 40, y: 55 },
    ],
  },
  {
    id: 'tokyo', city: '东京', country: 'JAPAN', title: '东京慢行手记', date: '2026.10.01 — 10.06', dateShort: '10月01日', days: 6, budget: 9800, status: '规划中', tone: '#546b92',
    places: [
      { id: 'tk1', name: '浅草寺', english: 'Sensō-ji', type: '景点', time: '08:30', duration: '1.5小时', transport: '银座线', cost: 0, note: '早到避开人流', x: 63, y: 32 },
      { id: 'tk2', name: '上野公园', english: 'Ueno Park', type: '景点', time: '11:00', duration: '2小时', transport: '地铁 8 分钟', cost: 0, note: '雨天去东京国立博物馆', x: 52, y: 39 },
      { id: 'tk3', name: '银座 篝', english: 'Ginza Kagari', type: '美食', time: '13:30', duration: '1小时', transport: '地铁 15 分钟', cost: 110, note: '鸡白汤拉面', x: 48, y: 57 },
    ],
  },
]

export const dayGroups = [
  { day: 1, label: '初见山城', date: '08月12日 · 周三', places: trips[0].places.slice(0, 3) },
  { day: 2, label: '江北与老街', date: '08月13日 · 周四', places: [
    { id: 'd21', name: '李子坝轻轨站', english: 'Liziba Station', type: '景点' as const, time: '09:30', duration: '1小时', transport: '轨道交通 2 号线', cost: 0, note: '观景台拍轻轨穿楼', x: 31, y: 47 },
    { id: 'd22', name: '鹅岭二厂', english: 'TESTBED 2', type: '景点' as const, time: '11:00', duration: '2小时', transport: '步行 15 分钟', cost: 0, note: '看江景和旧厂房', x: 39, y: 45 },
  ]},
  { day: 3, label: '南山一日', date: '08月14日 · 周五', places: [
    { id: 'd31', name: '南山一棵树', english: 'Nanshan Tree', type: '景点' as const, time: '16:30', duration: '2小时', transport: '打车 30 分钟', cost: 30, note: '日落前抵达', x: 78, y: 61 },
  ]},
]

export const cityOptions = ['重庆', '上海', '东京', '成都', '杭州', '香港']
