<script setup lang="ts">
import { ChatDotRound, MapLocation, Notebook } from '@element-plus/icons-vue'

export type PlannerMobileView = 'itinerary' | 'map' | 'assistant'

defineProps<{ modelValue: PlannerMobileView }>()
const emit = defineEmits<{ 'update:modelValue': [view: PlannerMobileView] }>()

const items = [
  { value: 'itinerary' as const, label: '行程', icon: Notebook },
  { value: 'map' as const, label: '地图', icon: MapLocation },
  { value: 'assistant' as const, label: '助手', icon: ChatDotRound },
]
</script>

<template>
  <nav class="mobile-planner-nav" aria-label="手机规划视图">
    <div role="tablist" aria-label="切换规划内容">
      <button
        v-for="item in items"
        :key="item.value"
        type="button"
        role="tab"
        :aria-selected="modelValue === item.value"
        :tabindex="modelValue === item.value ? 0 : -1"
        :class="{ active: modelValue === item.value }"
        @click="emit('update:modelValue', item.value)"
      >
        <el-icon><component :is="item.icon" /></el-icon>
        <span>{{ item.label }}</span>
      </button>
    </div>
  </nav>
</template>
