<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Calendar, EditPen, House, MapLocation, Money, Share } from '@element-plus/icons-vue'
import DayTimeline from '../components/DayTimeline.vue'
import MapCanvas from '../components/MapCanvas.vue'
import { useTripStore } from '../stores/tripStore'

const route = useRoute()
const router = useRouter()
const store = useTripStore()
const trip = computed(() => store.getTrip(route.params.id))
const openDays = ref(['1'])
const dayGroups = computed(() => {
  if (!trip.value) return []
  const start = new Date(`${trip.value.startDate || new Date().toISOString().slice(0, 10)}T12:00:00`)
  return Array.from({ length: trip.value.days }, (_, index) => {
    const date = new Date(start)
    date.setDate(date.getDate() + index)
    const places = trip.value!.places.filter((place) => (place.day || 1) === index + 1).sort((a, b) => (a.order || 0) - (b.order || 0) || a.time.localeCompare(b.time))
    return { day: index + 1, label: places.length ? (index === 0 ? `初见${trip.value!.city}` : `${trip.value!.city}漫游`) : '自由探索', date: new Intl.DateTimeFormat('zh-CN', { month: '2-digit', day: '2-digit', weekday: 'short' }).format(date), places }
  })
})
const totalPlaces = computed(() => trip.value?.places.length || 0)
const plannedCost = computed(() => trip.value?.places.reduce((sum, place) => sum + place.cost, 0) || 0)
const routePoints = computed(() => Object.values(trip.value?.routePoints || {}).flat())
const routeTotals = computed(() => Object.values(trip.value?.routeSummaries || {}).reduce((total, route) => {
  if (route && route.status === 'ACTIVE') { total.distance += route.distanceMeters; total.minutes += route.travelMinutes }
  return total
}, { distance: 0, minutes: 0 }))
const budgetPercent = computed(() => trip.value ? Math.min(100, Math.round((plannedCost.value / Math.max(1, trip.value.budget)) * 100)) : 0)

const share = async () => {
  try {
    await navigator.clipboard.writeText(window.location.href)
    ElMessage.success('本机链接已复制，仅当前电脑可访问')
  } catch {
    ElMessage.info('当前地址已在浏览器地址栏中')
  }
}
</script>

<template>
  <div v-if="trip" class="page detail-page">
    <section class="trip-hero" :style="{ '--hero-color': trip.tone }">
      <button class="hero-back" @click="router.push('/')"><House />返回首页</button>
      <div class="hero-art"><span class="hero-sun" /><span class="hero-lines" /><b>{{ trip.city }}</b></div>
      <div class="hero-content"><p>{{ trip.country }} · PERSONAL JOURNEY</p><h1>{{ trip.title }}</h1><div class="hero-facts"><span><Calendar />{{ trip.date }}</span><span>{{ trip.days }} 天 {{ Math.max(0, trip.days - 1) }} 晚</span><span><Money />预算 ¥{{ trip.budget.toLocaleString() }}</span></div></div>
      <div class="hero-actions"><el-button :icon="Share" @click="share">分享</el-button><el-button :icon="MapLocation" @click="router.push(`/trips/${trip.id}/today`)">今日行程</el-button><el-button type="primary" :icon="EditPen" @click="router.push(`/planner/${trip.id}`)">继续编辑</el-button></div>
    </section>

    <section class="detail-body">
      <div class="detail-itinerary">
        <button class="today-mode-entry" type="button" @click="router.push(`/trips/${trip.id}/today`)"><span><MapLocation /></span><span><b>打开今日行程</b><small>查看下一站、通勤和完成状态</small></span><strong>进入旅行模式 →</strong></button>
        <header class="section-header"><div><p class="eyebrow">DAILY PLAN</p><h2>每日行程</h2></div><span>共 {{ totalPlaces }} 个地点</span></header>
        <el-collapse v-model="openDays" class="day-collapse">
          <el-collapse-item v-for="group in dayGroups" :key="group.day" :name="String(group.day)">
            <template #title><div class="collapse-title"><span>DAY<br><b>{{ String(group.day).padStart(2, '0') }}</b></span><div><h3>{{ group.label }}</h3><p>{{ group.date }} · {{ group.places.length }} 个地点</p></div></div></template>
            <DayTimeline v-if="group.places.length" :places="group.places" />
            <div v-else class="empty-day-detail"><p>这一天还没有安排地点。</p><el-button @click="router.push(`/planner/${trip.id}`)">去添加地点</el-button></div>
          </el-collapse-item>
        </el-collapse>
      </div>
      <aside class="detail-map-column">
        <div class="sticky-map"><header><div><p class="eyebrow">ROUTE OVERVIEW</p><h3>行程地图</h3></div><span>已生成路线</span></header><MapCanvas :city="trip.city" :places="trip.places" :route-points="routePoints" compact :interactive="false" /><footer><span><b>{{ totalPlaces }}</b>地点</span><i /><span><b>{{ (routeTotals.distance / 1000).toFixed(1) }}</b>km</span><i /><span><b>{{ (routeTotals.minutes / 60).toFixed(1) }}</b>小时通勤</span></footer></div>
        <div class="budget-card"><div><p class="eyebrow">BUDGET</p><h3>预算概览</h3></div><b>¥{{ trip.budget.toLocaleString() }}</b><el-progress :percentage="budgetPercent" :show-text="false" :stroke-width="8" /><p><span>已规划 ¥{{ plannedCost.toLocaleString() }}</span><span>剩余 ¥{{ Math.max(0, trip.budget - plannedCost).toLocaleString() }}</span></p></div>
      </aside>
    </section>
  </div>
  <el-result v-else icon="warning" title="旅行不存在" sub-title="这段旅行可能已被删除"><template #extra><el-button type="primary" @click="router.push('/')">返回首页</el-button></template></el-result>
</template>
