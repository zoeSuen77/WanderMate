<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Aim, FullScreen, Location, Minus, Plus } from '@element-plus/icons-vue'
import type { Place } from '../data/mock'
import { mapApi, type MapConfig } from '../api/maps'
import RealMap from './RealMap.vue'

const props = withDefaults(defineProps<{
  city?: string
  places?: Place[]
  selectedId?: string
  interactive?: boolean
  empty?: boolean
  compact?: boolean
  routePoints?: [number, number][]
}>(), { city: '', places: () => [], selectedId: '', interactive: true, empty: false, compact: false, routePoints: () => [] })

const emit = defineEmits<{ select: [place: Place] }>()
const roadPath = computed(() => props.places.map((p) => `${p.x},${p.y}`).join(' '))
const pinClass = (type: Place['type']) => ({ '景点': 'sight', '美食': 'food', '酒店': 'hotel', '购物': 'shop' }[type])
const mapConfig = ref<MapConfig>()
const realMapFailed = ref(false)
const realEnabled = computed(() => !realMapFailed.value && !props.empty && Boolean(mapConfig.value?.displayEnabled))
onMounted(async () => {
  try { mapConfig.value = await mapApi.config() } catch { /* 后端未启动时继续使用静态地图 */ }
})
</script>

<template>
  <div class="mock-map" :class="{ compact, empty }">
    <RealMap v-if="realEnabled && mapConfig" :config="mapConfig" :city="city" :places="places" :selected-id="selectedId" :interactive="interactive" :compact="compact" :route-points="routePoints" @select="emit('select', $event)" @unavailable="realMapFailed = true" />
    <template v-else>
    <div class="map-paper">
      <span v-for="n in 10" :key="`road-${n}`" class="map-road" :style="{ '--n': n }" />
      <span class="river river-one" /><span class="river river-two" />
      <span class="district d1">渝中区</span><span class="district d2">江北区</span><span class="district d3">南岸区</span>
    </div>

    <template v-if="!empty && city">
      <svg v-if="places.length > 1" class="route-line" viewBox="0 0 100 100" preserveAspectRatio="none">
        <polyline :points="roadPath" fill="none" stroke="currentColor" stroke-width="0.65" stroke-linecap="round" stroke-dasharray="1.4 1.3" />
      </svg>
      <button
        v-for="(place, index) in places" :key="place.id" class="map-pin"
        :class="[pinClass(place.type), { active: selectedId === place.id }]"
        :style="{ left: `${place.x}%`, top: `${place.y}%` }" :disabled="!interactive" @click="emit('select', place)"
      >
        <span>{{ place.type === '酒店' ? 'H' : index + 1 }}</span>
        <b>{{ place.name }}</b>
      </button>
      <div class="city-label"><small>EXPLORE</small><strong>{{ city }}</strong><span>CHONGQING</span></div>
    </template>

    <div v-else class="map-empty">
      <span><Location /></span><b>{{ city ? `${city}地图预览` : '选择一段行程' }}</b>
      <p>{{ city ? '城市信息已识别，这里将显示行程地图' : '左侧选中行程后，地图和路线会在这里展开' }}</p>
    </div>

    <div v-if="!empty" class="map-controls">
      <button aria-label="放大"><Plus /></button><button aria-label="缩小"><Minus /></button><button aria-label="定位"><Aim /></button>
    </div>
    <button v-if="!compact && !empty" class="map-fullscreen" aria-label="全屏"><FullScreen /></button>
    <div v-if="!compact && !empty" class="map-legend"><span><i class="legend-sight" />景点</span><span><i class="legend-food" />美食</span><span><i class="legend-hotel" />酒店</span></div>
    <span v-if="!empty && mapConfig && !mapConfig.displayEnabled" class="map-provider-hint">静态地图 · 配置高德 Key 后启用真实地图</span>
    </template>
  </div>
</template>
