<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { MapConfig } from '../api/maps'
import type { Place } from '../data/mock'

const props = withDefaults(defineProps<{
  config: MapConfig
  city?: string
  places?: Place[]
  selectedId?: string
  interactive?: boolean
  compact?: boolean
  routePoints?: [number, number][]
}>(), { city: '', places: () => [], selectedId: '', interactive: true, compact: false, routePoints: () => [] })

const emit = defineEmits<{ select: [place: Place]; unavailable: [] }>()
const container = ref<HTMLElement>()
let map: any
let overlays: any[] = []
let loadPromise: Promise<any> | undefined

function loadAmap(config: MapConfig) {
  if ((window as any).AMap) return Promise.resolve((window as any).AMap)
  if (loadPromise) return loadPromise
  if (config.securityCode) (window as any)._AMapSecurityConfig = { securityJsCode: config.securityCode }
  loadPromise = new Promise((resolve, reject) => {
    const callback = `__wandermateAmapReady${Date.now()}`
    ;(window as any)[callback] = () => {
      delete (window as any)[callback]
      resolve((window as any).AMap)
    }
    const script = document.createElement('script')
    script.src = `https://webapi.amap.com/maps?v=2.0&key=${encodeURIComponent(config.jsKey || '')}&plugin=AMap.Scale,AMap.ToolBar&callback=${callback}`
    script.async = true
    script.onerror = () => reject(new Error('地图脚本加载失败'))
    document.head.appendChild(script)
  })
  return loadPromise
}

const typeClass = (type: Place['type']) => ({ '景点': 'sight', '美食': 'food', '酒店': 'hotel', '购物': 'shop' }[type])

function clearOverlays() {
  if (map && overlays.length) map.remove(overlays)
  overlays = []
}

function renderOverlays() {
  const AMap = (window as any).AMap
  if (!map || !AMap) return
  clearOverlays()
  const located = props.places.filter((place) => Number.isFinite(place.longitude) && Number.isFinite(place.latitude))
  located.forEach((place, index) => {
    const content = document.createElement('button')
    content.type = 'button'
    content.className = `real-map-marker ${typeClass(place.type)}${place.id === props.selectedId ? ' active' : ''}`
    const badge = document.createElement('span')
    badge.textContent = place.type === '酒店' ? 'H' : String(index + 1)
    const label = document.createElement('b')
    label.textContent = place.name
    content.append(badge, label)
    const marker = new AMap.Marker({
      position: [place.longitude, place.latitude],
      content,
      offset: new AMap.Pixel(-16, -34),
      zIndex: place.id === props.selectedId ? 150 : 100,
    })
    if (props.interactive) marker.on('click', () => emit('select', place))
    overlays.push(marker)
  })

  const path = props.routePoints.length > 1
    ? props.routePoints
    : located.map((place) => [place.longitude!, place.latitude!] as [number, number])
  if (path.length > 1) {
    overlays.push(new AMap.Polyline({
      path,
      strokeColor: '#d8664c',
      strokeWeight: 5,
      strokeOpacity: .9,
      showDir: true,
      lineJoin: 'round',
      zIndex: 80,
    }))
  }
  if (overlays.length) {
    map.add(overlays)
    map.setFitView(overlays, false, props.compact ? [42, 42, 42, 42] : [80, 80, 80, 80], 15)
  } else if (props.city) {
    map.setCity(props.city)
  }
}

onMounted(async () => {
  try {
    const AMap = await loadAmap(props.config)
    await nextTick()
    map = new AMap.Map(container.value, {
      zoom: 12,
      viewMode: '2D',
      mapStyle: 'amap://styles/whitesmoke',
      showLabel: true,
    })
    map.addControl(new AMap.Scale())
    if (!props.compact) map.addControl(new AMap.ToolBar({ position: 'RB' }))
    renderOverlays()
  } catch {
    emit('unavailable')
  }
})

watch(() => [props.city, props.places, props.selectedId, props.routePoints], renderOverlays, { deep: true })
onBeforeUnmount(() => { clearOverlays(); map?.destroy(); map = undefined })
</script>

<template><div ref="container" class="real-map-root" /></template>

<style>
.real-map-root{position:absolute;inset:0;background:#eef1ec}.real-map-marker{appearance:none;border:0;background:none;display:flex;align-items:center;filter:drop-shadow(0 5px 8px #26392f35);cursor:pointer;padding:0}.real-map-marker span{width:31px;height:31px;border:3px solid white;border-radius:50%;display:grid;place-items:center;color:white;font:700 10px sans-serif}.real-map-marker b{max-width:120px;margin-left:4px;padding:5px 8px;background:#fffffff2;border-radius:6px;color:#26392f;font:600 10px sans-serif;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}.real-map-marker.sight span{background:#d8664c}.real-map-marker.food span{background:#c99642}.real-map-marker.hotel span{background:#536f8d}.real-map-marker.shop span{background:#8b6d9b}.real-map-marker.active span{outline:3px solid #355c5588;transform:scale(1.12)}
</style>
