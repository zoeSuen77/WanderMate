<script setup lang="ts">
import { Calendar, Delete, EditPen, Location } from '@element-plus/icons-vue'
import type { Trip } from '../data/mock'

defineProps<{ trip: Trip }>()
defineEmits<{ view: []; edit: []; remove: [] }>()
</script>

<template>
  <article class="trip-card">
    <div class="trip-card-cover" :style="{ '--cover-color': trip.tone }">
      <span class="cover-grid" /><span class="cover-sun" /><span class="cover-city">{{ trip.city }}</span>
      <el-tag class="status-tag" effect="dark" round>{{ trip.status }}</el-tag>
      <div class="cover-title"><small>{{ trip.country }}</small><h3>{{ trip.title }}</h3></div>
    </div>
    <div class="trip-card-body">
      <div class="trip-facts">
        <span><el-icon><Calendar /></el-icon>{{ trip.date }}</span>
        <span><el-icon><Location /></el-icon>{{ trip.days }} 天</span>
        <b>¥{{ trip.budget.toLocaleString() }}</b>
      </div>
      <div class="trip-card-actions">
        <el-button type="primary" @click="$emit('view')">查看详情</el-button>
        <el-button :icon="EditPen" @click="$emit('edit')">继续编辑</el-button>
        <el-button class="delete-action" :icon="Delete" circle aria-label="删除" @click="$emit('remove')" />
      </div>
    </div>
  </article>
</template>
