<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowRight, Calendar, MapLocation, MoreFilled, Plus, Refresh, User } from '@element-plus/icons-vue'
import MapCanvas from '../components/MapCanvas.vue'
import { useTripStore } from '../stores/tripStore'

const router = useRouter()
const store = useTripStore()
const selectedId = ref<string>('')
const profileOpen = ref(false)
const selected = computed(() => store.getTrip(selectedId.value))

const resetData = async () => {
  await ElMessageBox.confirm('将从后端数据库重新读取全部旅行计划。', '刷新数据库数据', { type: 'info', confirmButtonText: '立即刷新', cancelButtonText: '取消' })
  await store.reset()
  selectedId.value = ''
  profileOpen.value = false
  ElMessage.success('已从数据库刷新')
}
</script>

<template>
  <div class="page home-page">
    <section class="home-intro">
      <div><p class="eyebrow">MY JOURNEYS</p><h1>我的行程</h1><p>每一次出发，都从一个好奇的念头开始。</p></div>
      <div class="home-intro-actions">
        <el-button type="primary" size="large" :icon="Plus" @click="router.push('/trips/new')">新建旅行</el-button>
        <el-popover v-model:visible="profileOpen" placement="bottom-end" :width="240" trigger="click">
          <template #reference><button class="home-user-button" aria-label="个人中心"><User /></button></template>
          <div class="local-profile"><span><User /></span><div><b>旅行家</b><small>{{ store.source.value === 'api' ? '本地数据库已连接' : '离线缓存模式' }}</small></div></div>
          <p class="profile-help">{{ store.source.value === 'api' ? '行程保存在本机 Spring Boot 数据库中。' : `后端暂不可用：${store.error.value || '请启动后端'}` }}</p>
          <el-button class="profile-reset" :icon="Refresh" :loading="store.loading.value" @click="resetData">刷新数据库数据</el-button>
        </el-popover>
      </div>
    </section>

    <section class="home-workspace">
      <aside class="journey-list">
        <div class="section-caption"><b>近期行程</b><span>{{ store.trips.value.length }} 个计划</span></div>
        <button v-for="trip in store.trips.value" :key="trip.id" class="journey-item" :class="{ active: selectedId === trip.id }" @click="selectedId = trip.id">
          <span class="journey-monogram" :style="{ background: trip.tone }">{{ trip.city.slice(0, 1) }}</span>
          <span class="journey-copy"><small>{{ trip.country }}</small><b>{{ trip.city }}</b><em><Calendar />{{ trip.dateShort }} · {{ trip.days }}天</em></span>
          <span class="journey-state">{{ trip.status }}</span><MoreFilled class="more-icon" />
        </button>
        <button class="new-journey-row" @click="router.push('/trips/new')"><Plus />创建一段新旅行</button>
        <div class="journey-tip"><span>✦</span><p><b>从哪里开始？</b>选中一个城市，在地图上查看它的地点与路线。</p></div>
      </aside>

      <div class="home-map-panel">
        <MapCanvas :city="selected?.city" :places="selected?.places || []" :empty="!selected" @select="router.push(`/planner/${selected?.id}`)" />
        <div v-if="selected" class="selected-trip-card">
          <div><span>{{ selected.country }} · {{ selected.days }} DAYS</span><h2>{{ selected.title }}</h2><p>{{ selected.date }} · 预算 ¥{{ selected.budget.toLocaleString() }}</p></div>
          <el-button type="primary" circle :icon="ArrowRight" @click="router.push(`/planner/${selected.id}`)" />
        </div>
        <div v-else class="empty-map-caption"><MapLocation /><span><b>地图等待你的选择</b><small>从左侧挑选一段行程</small></span></div>
      </div>
    </section>
  </div>
</template>
