<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { House, Plus, Search } from '@element-plus/icons-vue'
import TripCard from '../components/TripCard.vue'
import { useTripStore } from '../stores/tripStore'

const router = useRouter()
const store = useTripStore()
const query = ref('')
const tab = ref('全部')
const filteredTrips = computed(() => store.trips.value.filter((trip) => (tab.value === '全部' || trip.status === tab.value) && `${trip.city}${trip.title}`.toLowerCase().includes(query.value.trim().toLowerCase())))

const remove = async (id: string) => {
  const trip = store.getTrip(id)
  if (!trip) return
  await ElMessageBox.confirm(`确定删除“${trip.title}”吗？`, '删除旅行', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  try {
    await store.removeTrip(id)
    ElMessage.success('旅行已从数据库删除')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除旅行失败')
  }
}
</script>

<template>
  <div class="page plans-page page-contained">
    <button class="page-home-link" @click="router.push('/')"><House />返回首页</button>
    <header class="collection-header"><div><p class="eyebrow">SAVED JOURNEYS</p><h1>我的旅行计划</h1><p>把对远方的期待，收藏成一张张可以出发的蓝图。</p></div><el-button type="primary" size="large" :icon="Plus" @click="router.push('/trips/new')">新建计划</el-button></header>
    <div class="collection-toolbar"><el-segmented v-model="tab" :options="['全部', '规划中', '即将出发', '已完成']" /><el-input v-model="query" :prefix-icon="Search" placeholder="搜索城市或行程标题" clearable /></div>
    <el-empty v-if="!filteredTrips.length" description="没有匹配的旅行计划"><el-button type="primary" @click="router.push('/trips/new')">创建第一段旅行</el-button></el-empty>
    <div v-else class="trip-grid">
      <TripCard v-for="trip in filteredTrips" :key="trip.id" :trip="trip" @view="router.push(`/trips/${trip.id}`)" @edit="router.push(`/planner/${trip.id}`)" @remove="remove(trip.id)" />
      <button class="add-trip-card" @click="router.push('/trips/new')"><span><Plus /></span><b>规划下一站</b><small>创建一个新的旅行计划</small></button>
    </div>
  </div>
</template>
