<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ChatDotRound, Check, Close, Delete, EditPen, Location, Lock, Unlock } from '@element-plus/icons-vue'
import type { Place } from '../../data/mock'

const { place, showTabs = false } = defineProps<{ place: Place; showTabs?: boolean }>()
const emit = defineEmits<{
  close: []
  assistant: []
  edit: [place: Place]
  status: [place: Place, status: NonNullable<Place['itemStatus']>]
  'toggle-lock': [place: Place]
  remove: [place: Place]
}>()

const closeButton = ref<HTMLButtonElement>()
const status = computed(() => place.itemStatus || 'PENDING')
const typeClass = (type: Place['type']) => ({ 景点: 'sight', 美食: 'food', 酒店: 'hotel', 购物: 'shop' }[type])

onMounted(() => closeButton.value?.focus({ preventScroll: true }))
</script>

<template>
  <div class="mobile-detail-backdrop" aria-hidden="true" @click="emit('close')" />
  <aside class="place-detail-panel" role="dialog" :aria-label="`${place.name}地点详情`" @keydown.esc.stop="emit('close')">
    <nav v-if="showTabs" class="planner-side-tabs" role="tablist" aria-label="右侧面板">
      <button type="button" role="tab" aria-selected="true" class="active"><Location />地点详情</button>
      <button type="button" role="tab" :aria-selected="false" @click="emit('assistant')"><ChatDotRound />AI 助手</button>
    </nav>
    <div class="mobile-sheet-handle" aria-hidden="true" />
    <button ref="closeButton" class="detail-close" aria-label="关闭地点详情" @click="emit('close')"><Close /></button>
    <div class="detail-photo" :class="typeClass(place.type)">
      <span class="detail-photo-shape" />
      <small>{{ place.english }}</small>
      <b>{{ place.name }}</b>
    </div>
    <div class="detail-content">
      <el-tag effect="plain" round>{{ place.type }}</el-tag>
      <el-tag v-if="status !== 'PENDING'" :type="status === 'COMPLETED' ? 'success' : 'info'" effect="plain" round>{{ status === 'COMPLETED' ? '已完成' : '已跳过' }}</el-tag>
      <h2>{{ place.name }}</h2>
      <p class="detail-english">{{ place.english }}</p>
      <p class="detail-description">{{ place.address || '暂无可靠地址信息' }}</p>
      <dl>
        <div><dt>数据来源</dt><dd>{{ place.provider || '用户录入' }}</dd></div>
        <div><dt>停留时间</dt><dd>{{ place.duration }}</dd></div>
        <div><dt>预算估算</dt><dd>¥{{ place.cost }}</dd></div>
        <div><dt>交通建议</dt><dd>{{ place.transport }}</dd></div>
      </dl>
      <div class="detail-note"><b>✦ 行程备注</b><p>{{ place.note || '可以在后续编辑中添加备注。' }}</p></div>
      <div class="detail-actions">
        <el-button type="primary" :icon="EditPen" @click="emit('edit', place)">编辑地点安排</el-button>
        <el-button v-if="status !== 'COMPLETED'" :icon="Check" @click="emit('status', place, 'COMPLETED')">标记完成</el-button>
        <el-button v-if="status !== 'SKIPPED'" @click="emit('status', place, 'SKIPPED')">跳过此地点</el-button>
        <el-button v-if="status !== 'PENDING'" @click="emit('status', place, 'PENDING')">恢复待开始</el-button>
        <el-button :icon="place.locked ? Unlock : Lock" @click="emit('toggle-lock', place)">{{ place.locked ? '解锁地点' : '锁定地点' }}</el-button>
        <el-button :icon="Delete" @click="emit('remove', place)">从行程删除</el-button>
      </div>
    </div>
  </aside>
</template>
