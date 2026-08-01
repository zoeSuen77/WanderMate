<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Calendar, Check, Clock, EditPen, House, Location, MapLocation, Money } from '@element-plus/icons-vue'
import MapCanvas from '../components/MapCanvas.vue'
import type { Place } from '../data/mock'
import { useTripStore } from '../stores/tripStore'

const route = useRoute()
const router = useRouter()
const store = useTripStore()
const trip = computed(() => store.getTrip(route.params.id))
const updatingId = ref('')
const mapSection = ref<HTMLElement | null>(null)

const localDateKey = (date: Date) => {
  const pad = (value: number) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}
const tripDayState = computed(() => {
  if (!trip.value?.startDate) return { day: 1, mode: 'preview', message: '日期信息不完整，当前预览 Day 1' }
  const today = new Date(`${localDateKey(new Date())}T12:00:00`)
  const start = new Date(`${trip.value.startDate}T12:00:00`)
  const offset = Math.round((today.getTime() - start.getTime()) / 86_400_000)
  if (offset < 0) return { day: 1, mode: 'upcoming', message: `距离出发还有 ${Math.abs(offset)} 天，当前预览 Day 1` }
  if (offset >= trip.value.days) return { day: trip.value.days, mode: 'past', message: '旅行已经结束，当前回顾最后一天' }
  return { day: offset + 1, mode: 'today', message: `旅行第 ${offset + 1} 天，按本机日期自动定位` }
})
const activeDay = computed(() => tripDayState.value.day)
const dayPlaces = computed(() => (trip.value?.places || []).filter((place) => (place.day || 1) === activeDay.value).sort((a, b) => (a.order || 0) - (b.order || 0) || a.time.localeCompare(b.time)))
const pendingPlaces = computed(() => dayPlaces.value.filter((place) => (place.itemStatus || 'PENDING') === 'PENDING'))
const nextPlace = computed(() => pendingPlaces.value[0])
const completedCount = computed(() => dayPlaces.value.filter((place) => place.itemStatus === 'COMPLETED').length)
const skippedCount = computed(() => dayPlaces.value.filter((place) => place.itemStatus === 'SKIPPED').length)
const progress = computed(() => dayPlaces.value.length ? Math.round(((completedCount.value + skippedCount.value) / dayPlaces.value.length) * 100) : 0)
const routeSummary = computed(() => trip.value?.routeSummaries?.[activeDay.value])
const routePoints = computed(() => trip.value?.routePoints?.[activeDay.value] || [])
const dayDate = computed(() => {
  if (!trip.value?.startDate) return ''
  const date = new Date(`${trip.value.startDate}T12:00:00`)
  date.setDate(date.getDate() + activeDay.value - 1)
  return new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(date)
})
const statusText = (place: Place) => place.itemStatus === 'COMPLETED' ? '已完成' : place.itemStatus === 'SKIPPED' ? '已跳过' : '待开始'

const updateStatus = async (place: Place, status: 'COMPLETED' | 'SKIPPED') => {
  if (!trip.value || updatingId.value) return
  if (status === 'SKIPPED') {
    try {
      await ElMessageBox.confirm(`确定跳过“${place.name}”吗？路线可能需要重新生成。`, '跳过地点', { confirmButtonText: '确认跳过', cancelButtonText: '取消', type: 'warning' })
    } catch { return }
  }
  updatingId.value = place.id
  try {
    if (status === 'COMPLETED') await store.completePlace(trip.value.id, place.id)
    else await store.skipPlace(trip.value.id, place.id)
    ElMessage.success(status === 'COMPLETED' ? `${place.name}已完成` : `${place.name}已跳过`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新状态失败')
  } finally { updatingId.value = '' }
}
const showMap = () => mapSection.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
const scrollTop = () => window.scrollTo({ top: 0, behavior: 'smooth' })
</script>

<template>
  <main v-if="trip" class="today-page">
    <header class="today-topbar">
      <button type="button" aria-label="返回旅行详情" @click="router.push(`/trips/${trip.id}`)"><ArrowLeft /></button>
      <button class="today-brand" type="button" aria-label="返回首页" @click="router.push('/')"><span>⌖</span><b>WanderMate</b></button>
      <button type="button" aria-label="编辑行程" @click="router.push(`/planner/${trip.id}`)"><EditPen /></button>
    </header>

    <div class="today-content">
      <section class="today-hero" :style="{ '--today-tone': trip.tone }">
        <div><p>{{ trip.city }} · DAY {{ activeDay }}</p><h1>今日行程</h1><span><Calendar />{{ dayDate }}</span></div>
        <strong>{{ progress }}<small>%</small></strong>
      </section>
      <div class="today-context" :class="tripDayState.mode"><span>{{ tripDayState.mode === 'today' ? '今日' : '预览' }}</span><p>{{ tripDayState.message }}</p><small :class="store.source.value">{{ store.source.value === 'api' ? '数据来源：旅行数据库' : '当前显示：本机缓存' }}</small></div>

      <section class="today-progress-card">
        <header><div><p class="eyebrow">TODAY'S PROGRESS</p><h2>今天的节奏</h2></div><b>{{ completedCount }} 完成 · {{ skippedCount }} 跳过 · {{ pendingPlaces.length }} 待开始</b></header>
        <el-progress :percentage="progress" :show-text="false" :stroke-width="8" />
      </section>
      <section class="today-weather-card"><span>天气</span><div><b>天气服务尚未配置</b><p>当前不展示模拟天气；接入真实天气 API 后显示温度、降雨和更新时间。</p></div><small>来源：未接入</small></section>

      <section v-if="nextPlace" class="next-stop-card">
        <header><div><p class="eyebrow">NEXT STOP</p><h2>下一站</h2></div><span>{{ nextPlace.time }}</span></header>
        <div class="next-stop-main"><span><Location /></span><div><small>{{ nextPlace.type }} · {{ nextPlace.duration }}</small><h3>{{ nextPlace.name }}</h3><p>{{ nextPlace.address || nextPlace.note || '暂无地点备注' }}</p></div></div>
        <dl><div><dt><Clock />通勤建议</dt><dd>{{ nextPlace.transport || '待规划' }}</dd></div><div><dt><Money />预算估算</dt><dd>¥{{ nextPlace.cost }}</dd></div></dl>
        <footer><el-button :icon="MapLocation" @click="showMap">地图查看</el-button><el-button type="primary" :icon="Check" :loading="updatingId === nextPlace.id" @click="updateStatus(nextPlace, 'COMPLETED')">到达并完成</el-button></footer>
      </section>
      <section v-else class="today-done-card"><span><Check /></span><div><h2>{{ dayPlaces.length ? '今天的行程已处理完' : '今天还没有安排' }}</h2><p>{{ dayPlaces.length ? '可以回顾地图，或让旅行助手根据临时变化重新规划。' : '前往规划页添加地点后，这里会自动同步。' }}</p></div><el-button type="primary" @click="router.push(`/planner/${trip.id}`)">{{ dayPlaces.length ? '打开旅行助手' : '添加地点' }}</el-button></section>

      <section ref="mapSection" class="today-map-card">
        <header><div><p class="eyebrow">TODAY'S MAP</p><h2>当日地图</h2></div><span :class="routeSummary?.status?.toLowerCase()">{{ routeSummary?.status === 'ACTIVE' ? '路线有效' : routeSummary?.status === 'STALE' ? '路线已过期' : '尚无有效路线' }}</span></header>
        <MapCanvas :city="trip.city" :places="dayPlaces" :route-points="routePoints" compact :interactive="false" />
        <footer v-if="routeSummary"><span>{{ (routeSummary.distanceMeters / 1000).toFixed(1) }} km</span><span>{{ routeSummary.travelMinutes }} 分钟通勤</span><span>来源：{{ routeSummary.provider || '估算' }}</span></footer>
        <footer v-else><span>前往规划页生成路线后，这里会同步真实路线摘要。</span></footer>
      </section>

      <section class="today-list-card">
        <header><div><p class="eyebrow">SCHEDULE</p><h2>今日全部安排</h2></div><span>{{ dayPlaces.length }} 个地点</span></header>
        <ol v-if="dayPlaces.length">
          <li v-for="(place, index) in dayPlaces" :key="place.id" :class="(place.itemStatus || 'PENDING').toLowerCase()">
            <time>{{ place.time }}</time><i>{{ index + 1 }}</i><div><small>{{ place.type }} · {{ place.duration }}</small><h3>{{ place.name }}</h3><p>{{ place.transport || '待规划' }}</p><span>{{ statusText(place) }}</span></div>
            <div v-if="(place.itemStatus || 'PENDING') === 'PENDING'" class="today-item-actions"><button type="button" :disabled="Boolean(updatingId)" @click="updateStatus(place, 'SKIPPED')">跳过</button><button type="button" :disabled="Boolean(updatingId)" @click="updateStatus(place, 'COMPLETED')">完成</button></div>
          </li>
        </ol>
        <div v-else class="today-empty"><p>Day {{ activeDay }} 还没有地点。</p><el-button @click="router.push(`/planner/${trip.id}`)">去规划</el-button></div>
      </section>
    </div>
    <nav class="today-bottom-nav" aria-label="今日行程快捷导航"><button type="button" @click="router.push('/')"><House /><span>首页</span></button><button type="button" class="active" @click="scrollTop"><Calendar /><span>今日</span></button><button type="button" @click="showMap"><MapLocation /><span>地图</span></button><button type="button" @click="router.push(`/planner/${trip.id}`)"><EditPen /><span>调整</span></button></nav>
  </main>
  <el-result v-else icon="warning" title="旅行不存在" sub-title="这段旅行可能已被删除"><template #extra><el-button type="primary" @click="router.push('/')">返回首页</el-button></template></el-result>
</template>

<style scoped>
.today-page{min-height:100dvh;padding-bottom:88px;background:linear-gradient(180deg,#edf2ec 0,#f7f6f1 360px)}
.today-topbar{position:sticky;z-index:30;top:0;height:60px;padding:0 max(14px,env(safe-area-inset-left));display:grid;grid-template-columns:44px 1fr 44px;align-items:center;background:#ffffffeb;border-bottom:1px solid var(--line);backdrop-filter:blur(16px)}
.today-topbar>button{width:44px;height:44px;padding:12px;border:0;border-radius:12px;background:transparent;color:var(--green)}.today-topbar .today-brand{width:auto;justify-self:center;padding:0 10px;display:flex;align-items:center;gap:7px;color:var(--ink)}.today-brand span{width:25px;height:25px;border-radius:8px;display:grid;place-items:center;background:var(--green);color:#fff}.today-brand b{font:600 14px 'Noto Serif SC',serif}
.today-content{width:min(720px,100%);margin:auto;padding:18px 14px 34px;display:grid;gap:14px}.today-content>section,.today-context{border:1px solid var(--line);border-radius:17px;background:#fff;box-shadow:0 10px 30px #2b493d0a}
.today-hero{--today-tone:#285e52;min-height:178px;padding:25px;overflow:hidden;position:relative;display:flex;align-items:flex-end;justify-content:space-between;color:#fff;background:linear-gradient(130deg,color-mix(in srgb,var(--today-tone),#173f35 45%),var(--today-tone))!important}.today-hero:after{content:'';position:absolute;width:210px;height:210px;right:-55px;top:-75px;border-radius:50%;border:1px solid #ffffff26;box-shadow:0 0 0 28px #ffffff0a,0 0 0 58px #ffffff08}.today-hero>div,.today-hero>strong{position:relative;z-index:1}.today-hero p{margin:0 0 8px;font-size:10px;letter-spacing:.16em}.today-hero h1{margin:0 0 15px;font:600 32px 'Noto Serif SC',serif}.today-hero span{display:flex;align-items:center;gap:7px;font-size:12px;color:#ffffffd6}.today-hero span svg{width:15px}.today-hero>strong{font-size:38px}.today-hero>strong small{font-size:13px}
.today-context{padding:11px 13px;display:grid;grid-template-columns:auto 1fr auto;align-items:center;gap:9px;box-shadow:none}.today-context>span{padding:4px 8px;border-radius:99px;background:#e7f1ea;color:var(--green);font-size:10px;font-weight:800}.today-context:not(.today)>span{background:#fff0dc;color:#98621c}.today-context p{margin:0;font-size:11px}.today-context small{font-size:9px;color:var(--muted)}.today-context small.cache{color:#a56420}
.today-progress-card,.next-stop-card,.today-map-card,.today-list-card{padding:18px}.today-progress-card header,.next-stop-card>header,.today-map-card>header,.today-list-card>header{margin-bottom:14px;display:flex;align-items:flex-end;justify-content:space-between;gap:10px}.today-content .eyebrow{margin:0 0 3px}.today-content h2{margin:0;font:600 18px 'Noto Serif SC',serif}.today-progress-card header>b{font-size:10px;color:var(--muted)}
.today-weather-card{padding:14px 16px;display:grid;grid-template-columns:44px 1fr auto;align-items:center;gap:12px;background:#fffbf2!important;border-color:#eadfca!important}.today-weather-card>span{width:44px;height:44px;border-radius:13px;display:grid;place-items:center;background:#f6e7c8;color:#94651f;font-size:11px;font-weight:800}.today-weather-card b{font-size:12px}.today-weather-card p{margin:4px 0 0;color:var(--muted);font-size:10px;line-height:1.5}.today-weather-card small{font-size:9px;color:#94651f}
.next-stop-card{border-color:#bdd3c5!important}.next-stop-card>header>span{padding:6px 10px;border-radius:99px;background:#e8f1ea;color:var(--green);font-size:13px;font-weight:800}.next-stop-main{display:flex;gap:13px}.next-stop-main>span{flex:0 0 42px;width:42px;height:42px;padding:11px;border-radius:13px;background:var(--green);color:#fff}.next-stop-main small{font-size:9px;color:var(--coral)}.next-stop-main h3{margin:3px 0;font:600 23px 'Noto Serif SC',serif}.next-stop-main p{margin:0;color:var(--muted);font-size:10px}.next-stop-card dl{margin:16px 0;display:grid;grid-template-columns:1fr 1fr;gap:9px}.next-stop-card dl>div{padding:11px;border-radius:11px;background:#f5f7f3}.next-stop-card dt{display:flex;align-items:center;gap:5px;color:var(--muted);font-size:9px}.next-stop-card dt svg{width:12px}.next-stop-card dd{margin:5px 0 0;font-size:11px;font-weight:700}.next-stop-card>footer{display:grid;grid-template-columns:1fr 1.35fr;gap:9px}.next-stop-card .el-button{margin:0;min-height:43px}
.today-done-card{padding:18px;display:flex;align-items:center;gap:13px}.today-done-card>span{flex:0 0 44px;width:44px;height:44px;padding:12px;border-radius:50%;background:#e5f1e9;color:var(--green)}.today-done-card>div{flex:1}.today-done-card p{margin:5px 0 0;color:var(--muted);font-size:10px}
.today-map-card{scroll-margin-top:72px}.today-map-card>header>span{padding:5px 8px;border-radius:99px;background:#eef1ed;color:var(--muted);font-size:9px;font-weight:800}.today-map-card>header>span.active{background:#e4efe8;color:#34704e}.today-map-card>header>span.stale{background:#fff0df;color:#a96220}.today-map-card :deep(.mock-map){height:300px;border-radius:13px}.today-map-card>footer{padding-top:12px;display:flex;justify-content:space-between;gap:10px;color:var(--muted);font-size:9px}
.today-list-card>header>span{font-size:10px;color:var(--muted)}.today-list-card ol{margin:0;padding:0;list-style:none}.today-list-card li{min-height:92px;padding:12px 0;display:grid;grid-template-columns:42px 28px minmax(0,1fr) auto;gap:8px;border-top:1px solid #edf0ec;align-items:start}.today-list-card time{padding-top:7px;color:var(--muted);font-size:11px}.today-list-card li>i{width:27px;height:27px;margin-top:2px;border-radius:50%;display:grid;place-items:center;background:var(--green);color:#fff;font-size:10px;font-style:normal}.today-list-card li.completed,.today-list-card li.skipped{opacity:.58}.today-list-card li.completed h3,.today-list-card li.skipped h3{text-decoration:line-through}.today-list-card li>div>small{font-size:9px;color:var(--coral)}.today-list-card li h3{margin:3px 0;font:600 14px 'Noto Serif SC',serif}.today-list-card li p{margin:0;color:var(--muted);font-size:10px}.today-list-card li>div>span{display:inline-block;margin-top:6px;padding:3px 6px;border-radius:99px;background:#eef2ee;color:var(--muted);font-size:8px;font-weight:800}.today-item-actions{display:flex;gap:4px}.today-item-actions button{min-width:44px;min-height:38px;padding:0 8px;border:1px solid var(--line);border-radius:9px;background:#fff;color:var(--muted);font-size:9px}.today-item-actions button:last-child{border-color:#abc5b5;color:var(--green)}.today-item-actions button:disabled{opacity:.4}.today-empty{padding:24px;text-align:center;color:var(--muted);font-size:11px}
.today-bottom-nav{position:fixed;z-index:40;left:0;right:0;bottom:0;padding:7px 12px calc(7px + env(safe-area-inset-bottom));display:grid;grid-template-columns:repeat(4,1fr);background:#fffffff2;border-top:1px solid var(--line);backdrop-filter:blur(16px)}.today-bottom-nav button{min-height:55px;border:0;border-radius:12px;background:transparent;color:#7d8881;display:grid;place-items:center;align-content:center;gap:3px}.today-bottom-nav button svg{width:19px}.today-bottom-nav button span{font-size:10px;font-weight:700}.today-bottom-nav button.active{background:#e8f0eb;color:var(--green)}
.today-topbar button:focus-visible,.today-bottom-nav button:focus-visible,.today-item-actions button:focus-visible{outline:2px solid var(--green);outline-offset:2px}
@media(min-width:768px){.today-page{padding-bottom:30px}.today-content{padding-block:28px}.today-bottom-nav{position:sticky;width:min(480px,calc(100% - 28px));margin:0 auto 22px;border:1px solid var(--line);border-radius:16px;box-shadow:var(--shadow)}.today-topbar{padding-inline:calc((100% - 720px)/2)}}
@media(max-width:520px){.today-context{grid-template-columns:auto 1fr}.today-context small{grid-column:2}.today-weather-card{grid-template-columns:44px 1fr}.today-weather-card>small{grid-column:2}.next-stop-card dl{grid-template-columns:1fr}.today-list-card{padding-inline:14px}.today-list-card li{grid-template-columns:40px 26px minmax(0,1fr)}.today-item-actions{grid-column:3}.today-map-card :deep(.mock-map){height:250px}.today-done-card{align-items:flex-start;flex-wrap:wrap}.today-done-card .el-button{width:100%}}
@media(prefers-reduced-motion:reduce){*{scroll-behavior:auto!important}}
</style>
