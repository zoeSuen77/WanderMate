<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Compass, Fold, House, MapLocation, Notebook, Plus, User } from '@element-plus/icons-vue'

const route = useRoute()
const router = useRouter()
const compact = ref(false)
const hideSidebar = computed(() => ['planner', 'trip-today'].includes(String(route.name)))
const activePath = computed(() => route.path)

const items = [
  { path: '/', label: '行程首页', icon: House },
  { path: '/plans', label: '我的计划', icon: Notebook },
  { path: '/planner/chongqing', label: '地图规划', icon: MapLocation },
]
</script>

<template>
  <div class="app-frame" :class="{ 'sidebar-hidden': hideSidebar, 'sidebar-compact': compact }">
    <aside v-if="!hideSidebar" class="app-sidebar">
      <button class="brand" aria-label="WanderMate 首页" @click="router.push('/')">
        <span class="brand-mark"><Compass /></span>
        <span v-if="!compact"><strong>WanderMate</strong><small>AI TRAVEL STUDIO</small></span>
      </button>

      <el-button v-if="!compact" class="create-button" type="primary" :icon="Plus" @click="router.push('/trips/new')">
        创建新旅行
      </el-button>
      <el-button v-else circle class="create-button compact-create" type="primary" :icon="Plus" @click="router.push('/trips/new')" />

      <nav class="main-nav" aria-label="主导航">
        <button v-for="item in items" :key="item.path" :class="{ active: activePath === item.path }" @click="router.push(item.path)">
          <el-icon><component :is="item.icon" /></el-icon><span v-if="!compact">{{ item.label }}</span>
        </button>
      </nav>

      <div class="sidebar-spacer" />
      <div v-if="!compact" class="ai-card">
        <span class="ai-spark">✦</span>
        <div><b>AI 行程灵感</b><p>告诉我你想去哪，一起把想法变成路线。</p></div>
      </div>
      <button class="profile" @click="compact = !compact">
        <span class="avatar"><User /></span>
        <span v-if="!compact"><b>下午好，旅行家</b><small>个人工作台</small></span>
        <el-icon><Fold /></el-icon>
      </button>
    </aside>

    <main class="app-main"><router-view /></main>
  </div>
</template>
