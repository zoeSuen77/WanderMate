<script setup lang="ts">
import { Bicycle, Coin, LocationFilled } from '@element-plus/icons-vue'
import type { Place } from '../data/mock'

defineProps<{ places: Place[] }>()
const typeClass = (type: Place['type']) => ({ '景点': 'sight', '美食': 'food', '酒店': 'hotel', '购物': 'shop' }[type])
</script>

<template>
  <div class="day-timeline">
    <article v-for="(place, index) in places" :key="place.id" class="timeline-row">
      <time>{{ place.time }}</time>
      <div class="timeline-axis"><i :class="typeClass(place.type)">{{ index + 1 }}</i><span v-if="index < places.length - 1" /></div>
      <div class="timeline-card" :class="{ completed: place.itemStatus === 'COMPLETED', skipped: place.itemStatus === 'SKIPPED' }">
        <div class="timeline-title"><div><el-tag size="small" effect="plain">{{ place.type }}</el-tag><h4>{{ place.name }}</h4><small>{{ place.english }}</small></div><b>{{ place.duration }}</b></div>
        <p>{{ place.note || '暂无备注' }}</p>
        <el-tag v-if="place.itemStatus && place.itemStatus !== 'PENDING'" size="small" :type="place.itemStatus === 'COMPLETED' ? 'success' : 'info'">{{ place.itemStatus === 'COMPLETED' ? '已完成' : '已跳过' }}</el-tag>
        <div class="timeline-meta"><span><el-icon><Bicycle /></el-icon>{{ place.transport }}</span><span><el-icon><Coin /></el-icon>预算 ¥{{ place.cost }}</span><span><el-icon><LocationFilled /></el-icon>查看地点</span></div>
      </div>
    </article>
  </div>
</template>
