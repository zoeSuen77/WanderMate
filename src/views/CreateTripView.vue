<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { House, MagicStick, MapLocation } from '@element-plus/icons-vue'
import MapCanvas from '../components/MapCanvas.vue'
import { cityOptions } from '../data/mock'
import { useTripStore } from '../stores/tripStore'

const router = useRouter()
const store = useTripStore()
const formRef = ref()
const submitting = ref(false)
const form = reactive({ city: '', startDate: '', days: 4, budget: 5000, interests: ['人文历史', '当地美食'], pace: '适中', travelers: 2, requirements: '' })
const interestOptions = ['人文历史', '当地美食', '自然风光', '艺术展览', '城市漫步', '亲子体验']
const rules = { city: [{ required: true, message: '请选择目的地', trigger: 'change' }], startDate: [{ required: true, message: '请选择出发日期', trigger: 'change' }] }

const submit = async () => {
  if (!(await formRef.value?.validate().catch(() => false))) return
  submitting.value = true
  try {
    const trip = await store.createTrip({ ...form })
    ElMessage.success('旅行已创建并保存到数据库')
    await router.push(`/planner/${trip.id}`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '创建旅行失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="page create-page">
    <header class="page-topbar">
      <button class="page-home-button" @click="router.push('/')"><House /><span>返回首页</span></button>
      <div><p class="eyebrow">PLAN A NEW JOURNEY</p><h1>创建旅行计划</h1><p>请告诉我你的偏好，我们会为你准备一份专属行程。</p></div>
      <span class="prototype-badge">LOCAL FIRST</span>
    </header>

    <div class="create-layout">
      <section class="form-panel">
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" size="large" @submit.prevent="submit">
          <div class="form-section-title"><span>01</span><div><b>基础信息</b><small>BASIC INFO</small></div></div>
          <el-form-item label="目的地城市" prop="city"><el-select v-model="form.city" filterable allow-create placeholder="搜索或输入城市" style="width:100%"><el-option v-for="city in cityOptions" :key="city" :label="city" :value="city" /></el-select></el-form-item>
          <div class="form-grid three"><el-form-item label="出发日期" prop="startDate"><el-date-picker v-model="form.startDate" type="date" placeholder="选择日期" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item><el-form-item label="旅行天数"><el-input-number v-model="form.days" :min="1" :max="30" style="width:100%" /></el-form-item><el-form-item label="同行人数"><el-input-number v-model="form.travelers" :min="1" :max="20" style="width:100%" /></el-form-item></div>
          <div class="form-divider" />
          <div class="form-section-title"><span>02</span><div><b>旅行偏好</b><small>TRAVEL STYLE</small></div></div>
          <el-form-item label="预算范围"><div class="budget-input"><el-slider v-model="form.budget" :min="1000" :max="30000" :step="500" /><strong>¥ {{ form.budget.toLocaleString() }}</strong></div></el-form-item>
          <el-form-item label="兴趣标签"><el-checkbox-group v-model="form.interests" class="interest-group"><el-checkbox-button v-for="item in interestOptions" :key="item" :label="item" :value="item" /></el-checkbox-group></el-form-item>
          <el-form-item label="旅行节奏"><el-radio-group v-model="form.pace" class="pace-group"><el-radio-button value="轻松">☕ 轻松慢游</el-radio-button><el-radio-button value="适中">◉ 张弛有度</el-radio-button><el-radio-button value="紧凑">⚡ 高效打卡</el-radio-button></el-radio-group></el-form-item>
          <el-form-item label="特殊要求"><el-input v-model="form.requirements" type="textarea" :rows="4" maxlength="200" show-word-limit placeholder="例如：带长辈出行，少爬坡；希望预留半天自由时间…" /></el-form-item>
          <el-button native-type="submit" class="generate-button" type="primary" size="large" :icon="MagicStick" :loading="submitting">创建并开始规划<span>保存到本地数据库</span></el-button>
        </el-form>
      </section>
      <section class="create-map-panel"><MapCanvas :city="form.city" :empty="!form.city" /><div v-if="form.city" class="city-preview"><span><MapLocation /></span><div><small>DESTINATION</small><b>{{ form.city }}</b><p>{{ form.days }} 天 · {{ form.travelers }} 人 · ¥{{ form.budget.toLocaleString() }}</p></div></div></section>
    </div>
  </div>
</template>
