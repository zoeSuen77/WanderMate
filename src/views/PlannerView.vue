<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { VueDraggable } from 'vue-draggable-plus'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, ArrowUp, Calendar, Delete, EditPen, Plus, Rank, Search } from '@element-plus/icons-vue'
import MapCanvas from '../components/MapCanvas.vue'
import PlannerAssistantPanel from '../components/assistant/PlannerAssistantPanel.vue'
import PlannerMobileNav, { type PlannerMobileView } from '../components/planner/PlannerMobileNav.vue'
import PlaceDetailPanel from '../components/planner/PlaceDetailPanel.vue'
import { type Place, type PlaceType } from '../data/mock'
import { useTripStore } from '../stores/tripStore'
import { mapApi, type MapPlace } from '../api/maps'
import { tripApi, type ApiRoutePlan } from '../api/trips'

const route = useRoute()
const router = useRouter()
const store = useTripStore()
const trip = computed(() => store.getTrip(route.params.id))
const activeDay = ref(1)
const mobileView = ref<PlannerMobileView>('map')
const sidePanelMode = ref<'place' | 'assistant'>('assistant')
const detailTrigger = ref<HTMLElement | null>(null)
const selected = ref<Place | null>(null)
const search = ref('')
const addOpen = ref(false)
const editOpen = ref(false)
const editPlaceOpen = ref(false)
const routeHistoryOpen = ref(false)
const routeHistoryLoading = ref(false)
const routeHistoryError = ref('')
const routeHistory = ref<ApiRoutePlan[]>([])
const activatingRouteId = ref('')
const saving = ref(false)
const searching = ref(false)
const mapSearchEnabled = ref(false)
const remoteResults = ref<MapPlace[]>([])
let searchTimer: ReturnType<typeof setTimeout> | undefined
const addForm = reactive({ name: '', english: '', type: '景点' as PlaceType, day: 1, time: '10:00', duration: '1.5小时', transport: '待规划', cost: 0, note: '', priority: 'WANT_TO_GO' as NonNullable<Place['priority']>, address: '', latitude: undefined as number | undefined, longitude: undefined as number | undefined, provider: '', providerPlaceId: '' })
const editPlaceForm = reactive({ day: 1, time: '10:00', duration: '1.5小时', cost: 0, note: '', transport: '待规划', priority: 'WANT_TO_GO' as NonNullable<Place['priority']>, itemStatus: 'PENDING' as NonNullable<Place['itemStatus']> })
const editForm = reactive({ title: '', days: 1, budget: 0, status: '规划中' as '规划中' | '已完成' | '即将出发', pace: '适中' })
const sidePanelOpen = computed(() => sidePanelMode.value === 'assistant' || Boolean(selected.value))
const dayPlaces = computed(() => (trip.value?.places || []).filter((place) => (place.day || 1) === activeDay.value).sort((a, b) => (a.order || 0) - (b.order || 0) || a.time.localeCompare(b.time)))
const visiblePlaces = computed(() => {
  const keyword = search.value.trim().toLowerCase()
  return keyword ? dayPlaces.value.filter((place) => `${place.name}${place.english}${place.type}`.toLowerCase().includes(keyword)) : dayPlaces.value
})
const routeSummary = computed(() => trip.value?.routeSummaries?.[activeDay.value])
const routeStatusText = computed(() => ({ ACTIVE: '路线有效', STALE: '路线已过期', FAILED: '生成失败', DRAFT: '生成中' }[routeSummary.value?.status || ''] || '尚未生成路线'))
const routeStatusClass = computed(() => (routeSummary.value?.status || 'EMPTY').toLowerCase())
const plannedMinutes = computed(() => dayPlaces.value.reduce((sum, place) => sum + Math.round((Number.parseFloat(place.duration) || 1) * 60), 0) + (routeSummary.value?.travelMinutes || 0))
const sortablePlaces = ref<Place[]>([])
const sorting = ref(false)
const sortAnnouncement = ref('')
const typeClass = (type: Place['type']) => ({ '景点': 'sight', '美食': 'food', '酒店': 'hotel', '购物': 'shop' }[type])

const selectPlace = (place: Place) => {
  detailTrigger.value = document.activeElement instanceof HTMLElement ? document.activeElement : null
  selected.value = place
  sidePanelMode.value = 'place'
}

const closePlaceDetail = async () => {
  selected.value = null
  sidePanelMode.value = 'assistant'
  await nextTick()
  detailTrigger.value?.focus({ preventScroll: true })
  detailTrigger.value = null
}

const handleProposalApplied = async () => {
  if (!trip.value) return
  const selectedId = selected.value?.id
  const refreshed = await store.refreshTrip(trip.value.id)
  selected.value = selectedId ? refreshed.places.find((place) => place.id === selectedId) || null : null
  if (selected.value?.day) activeDay.value = selected.value.day
  ElMessage.success('助手提案已确认并同步到行程')
}

const removePlaceFromDetail = async (place: Place) => {
  await remove(place.id)
  if (selected.value) return
  await nextTick()
  detailTrigger.value?.focus({ preventScroll: true })
  detailTrigger.value = null
}

watch(activeDay, () => {
  selected.value = null
  if (sidePanelMode.value === 'place') sidePanelMode.value = 'assistant'
  addForm.day = activeDay.value
  routeHistoryOpen.value = false
})
watch(mobileView, (view) => {
  if (view === 'assistant') sidePanelMode.value = 'assistant'
})
watch(dayPlaces, (places) => { if (!sorting.value) sortablePlaces.value = [...places] }, { immediate: true })
watch(search, (keyword) => {
  clearTimeout(searchTimer)
  remoteResults.value = []
  if (!mapSearchEnabled.value || keyword.trim().length < 2 || !trip.value) return
  searchTimer = setTimeout(async () => {
    searching.value = true
    try { remoteResults.value = await mapApi.search(trip.value!.city, keyword.trim()) }
    catch (error) { ElMessage.error(error instanceof Error ? error.message : '地点搜索失败') }
    finally { searching.value = false }
  }, 350)
})

onMounted(async () => {
  try { mapSearchEnabled.value = (await mapApi.config()).searchEnabled } catch { mapSearchEnabled.value = false }
})

const openAdd = () => {
  Object.assign(addForm, { name: '', english: '', type: '景点', day: activeDay.value, time: '10:00', duration: '1.5小时', transport: '待规划', cost: 0, note: '', priority: 'WANT_TO_GO', address: '', latitude: undefined, longitude: undefined, provider: '', providerPlaceId: '' })
  addOpen.value = true
}

const categoryToType = (category: string): PlaceType => {
  if (category.includes('餐饮') || category.includes('美食')) return '美食'
  if (category.includes('住宿') || category.includes('酒店')) return '酒店'
  if (category.includes('购物')) return '购物'
  return '景点'
}

const chooseRemotePlace = (place: MapPlace) => {
  openAdd()
  Object.assign(addForm, {
    name: place.name,
    english: place.name,
    type: categoryToType(place.category),
    address: place.address || '',
    latitude: place.latitude,
    longitude: place.longitude,
    provider: place.provider,
    providerPlaceId: place.providerPlaceId,
  })
  remoteResults.value = []
  search.value = ''
}

const submitPlace = async () => {
  if (!trip.value || !addForm.name.trim()) return ElMessage.warning('请输入地点名称')
  saving.value = true
  try {
    const created = await store.addPlace(trip.value.id, { ...addForm, name: addForm.name.trim(), english: addForm.english.trim() || addForm.name.trim() })
    selected.value = created
    activeDay.value = addForm.day
    addOpen.value = false
    ElMessage.success('地点已添加并保存到数据库')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '添加地点失败')
  } finally {
    saving.value = false
  }
}

const remove = async (id: string) => {
  if (!trip.value) return
  try {
    await store.removePlace(trip.value.id, id)
    if (selected.value?.id === id) selected.value = null
    ElMessage.success('地点已从行程移除')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '删除地点失败')
  }
}

const openPlaceEdit = (place: Place) => {
  selected.value = place
  Object.assign(editPlaceForm, { day: place.day || 1, time: place.time, duration: place.duration, cost: place.cost, note: place.note, transport: place.transport, priority: place.priority || 'WANT_TO_GO', itemStatus: place.itemStatus || 'PENDING' })
  editPlaceOpen.value = true
}

const savePlaceEdit = async () => {
  if (!trip.value || !selected.value) return
  saving.value = true
  const id = selected.value.id
  try {
    if ((selected.value.day || 1) !== editPlaceForm.day) {
      await store.movePlace(trip.value.id, id, editPlaceForm.day, trip.value.places.filter((item) => (item.day || 1) === editPlaceForm.day).length, editPlaceForm.time)
    }
    selected.value = await store.updatePlace(trip.value.id, id, { ...editPlaceForm })
    activeDay.value = editPlaceForm.day
    editPlaceOpen.value = false
    ElMessage.success('地点安排已更新，相关路线已标记为过期')
  } catch (error) { ElMessage.error(error instanceof Error ? error.message : '更新地点失败') }
  finally { saving.value = false }
}

const setItemStatus = async (place: Place, status: NonNullable<Place['itemStatus']>) => {
  if (!trip.value) return
  try {
    selected.value = await store.updatePlace(trip.value.id, place.id, { itemStatus: status })
    ElMessage.success(status === 'COMPLETED' ? '已标记完成' : status === 'SKIPPED' ? '已跳过，路线需要重新生成' : '已恢复为待开始')
  } catch (error) { ElMessage.error(error instanceof Error ? error.message : '更新状态失败') }
}

const persistOrder = async (ordered: Place[], movedName?: string) => {
  if (!trip.value || sorting.value) return
  const previous = [...dayPlaces.value]
  sorting.value = true
  const selectedId = selected.value?.id
  try {
    const refreshed = await store.reorderDay(trip.value.id, activeDay.value, ordered.map((item) => item.id))
    selected.value = selectedId ? refreshed.places.find((item) => item.id === selectedId) || null : null
    const message = movedName ? movedName + "的顺序已更新" : "地点顺序已保存，路线需要重新生成"
    sortAnnouncement.value = message
    ElMessage.success(message)
  } catch (error) {
    sortablePlaces.value = previous
    ElMessage.error(error instanceof Error ? error.message : "排序保存失败")
  } finally { sorting.value = false }
}

const persistDraggedOrder = (event: { oldIndex?: number; newIndex?: number }) => {
  if (event.oldIndex === event.newIndex) return
  void persistOrder([...sortablePlaces.value])
}

const movePlaceBy = (place: Place, offset: number) => {
  const from = sortablePlaces.value.findIndex((item) => item.id === place.id)
  const to = from + offset
  if (from < 0 || to < 0 || to >= sortablePlaces.value.length) return
  const next = [...sortablePlaces.value]
  const [moved] = next.splice(from, 1)
  next.splice(to, 0, moved)
  sortablePlaces.value = next
  void persistOrder(next, place.name)
}

const toggleLock = async (place: Place) => {
  if (!trip.value) return
  const next = !place.locked
  try {
    selected.value = await store.updatePlace(trip.value.id, place.id, { locked: next })
    ElMessage.success(next ? '地点已锁定' : '地点已解锁')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '更新地点失败')
  }
}

const optimize = async () => {
  if (!trip.value || !dayPlaces.value.length) return ElMessage.info('请先为当天添加地点')
  saving.value = true
  try {
    await store.optimizeDay(trip.value.id, activeDay.value)
    selected.value = null
    ElMessage.success(`Day ${activeDay.value} 已优化并保存路线`)
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '路线生成失败')
  } finally {
    saving.value = false
  }
}

const routeStatusLabel = (status: string) => ({
  ACTIVE: '当前有效',
  STALE: '已过期',
  SUPERSEDED: '历史版本',
  FAILED: '生成失败',
  DRAFT: '生成中',
}[status] || status)

const formatRouteTime = (value: string) => {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : new Intl.DateTimeFormat('zh-CN', {
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).format(date)
}

const openRouteHistory = async () => {
  const dayId = trip.value?.dayIds?.[activeDay.value]
  if (!trip.value || !dayId) return
  routeHistoryOpen.value = true
  routeHistoryLoading.value = true
  routeHistoryError.value = ''
  routeHistory.value = []
  try {
    routeHistory.value = await tripApi.routeHistory(trip.value.id, dayId)
  } catch (error) {
    routeHistoryError.value = error instanceof Error ? error.message : '路线历史加载失败'
  } finally {
    routeHistoryLoading.value = false
  }
}


const activateHistoricalRoute = async (plan: ApiRoutePlan) => {
  if (!trip.value || !plan.activatable) return
  try {
    await ElMessageBox.confirm(
      `确定重新激活路线版本 ${plan.version} 吗？这会恢复该版本保存的地点顺序。`,
      '重新激活历史路线',
      { type: 'warning', confirmButtonText: '重新激活', cancelButtonText: '取消' },
    )
    activatingRouteId.value = plan.id
    await store.activateRoute(trip.value.id, activeDay.value, plan.id)
    selected.value = null
    await openRouteHistory()
    ElMessage.success(`路线版本 ${plan.version} 已重新激活`)
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(error instanceof Error ? error.message : '路线重新激活失败')
  } finally {
    activatingRouteId.value = ''
  }
}

const openEdit = () => {
  if (!trip.value) return
  Object.assign(editForm, { title: trip.value.title, days: trip.value.days, budget: trip.value.budget, status: trip.value.status, pace: trip.value.pace || '适中' })
  editOpen.value = true
}

const saveEdit = async () => {
  if (!trip.value || !editForm.title.trim()) return
  saving.value = true
  try {
    await store.updateTrip(trip.value.id, { ...editForm, title: editForm.title.trim() })
    if (activeDay.value > editForm.days) activeDay.value = editForm.days
    editOpen.value = false
    ElMessage.success('旅行信息已保存到数据库')
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

const savePlan = async () => {
  if (!trip.value) return
  ElMessage.success('行程已经保存在数据库中')
  await router.push(`/trips/${trip.value.id}`)
}
</script>

<template>
  <div v-if="trip" class="planner-page">
    <header class="planner-topbar">
      <button class="planner-brand" @click="router.push('/')"><span>⌖</span><b>WanderMate</b></button>
      <button class="back-to-trips" @click="router.push('/')"><span>⌂</span>返回首页</button>
      <div class="planner-title"><small>{{ trip.country }} · {{ trip.days }} DAYS</small><b>{{ trip.city }}·{{ trip.title }}</b></div>
      <div class="planner-actions"><el-button :icon="EditPen" @click="openEdit">编辑信息</el-button><el-button type="primary" @click="savePlan">保存计划</el-button></div>
    </header>

    <div class="planner-workspace" :class="[{ 'detail-closed': !sidePanelOpen }, `mobile-view-${mobileView}`]">
      <aside class="itinerary-panel">
        <div class="itinerary-heading"><div><p class="eyebrow">ITINERARY</p><h2>{{ trip.city }}行程</h2><span><Calendar />{{ trip.date }}</span></div><button @click="optimize"><span>⌁</span> 优化路线</button></div>
        <div class="day-tabs"><button v-for="day in trip.days" :key="day" :class="{ active: activeDay === day }" @click="activeDay = day"><small>DAY</small><b>{{ String(day).padStart(2, '0') }}</b></button></div>
        <div class="day-overview"><span><b>DAY {{ activeDay }}</b><small>{{ dayPlaces.length ? `${trip.city}漫游` : '自由探索' }}</small><i class="route-state" :class="routeStatusClass">{{ routeStatusText }}</i></span><em>{{ dayPlaces.length }} 个地点 · 约 {{ (plannedMinutes / 60).toFixed(1) }} 小时</em></div>
        <button class="route-history-button" type="button" @click="openRouteHistory">查看路线历史</button>
        <p v-if="routeSummary?.warnings?.length" class="route-warning">{{ routeSummary.warnings[0] }}</p>
        <VueDraggable v-if="dayPlaces.length" v-model="sortablePlaces" class="planner-place-list" role="list" aria-label="当天地点排序列表" :animation="160" handle=".drag-handle" ghost-class="sort-ghost" chosen-class="sort-chosen" :delay="120" :delay-on-touch-only="true" v-on:end="persistDraggedOrder">
          <article v-for="(place, index) in sortablePlaces" :key="place.id" role="listitem" tabindex="0" :aria-label="place.name + '，第 ' + (index + 1) + ' 站。按 Alt 加上下方向键调整顺序'" :class="{ active: selected?.id === place.id, completed: place.itemStatus === 'COMPLETED', skipped: place.itemStatus === 'SKIPPED' }" v-on:keydown.alt.up.prevent="movePlaceBy(place, -1)" v-on:keydown.alt.down.prevent="movePlaceBy(place, 1)" v-on:click="selectPlace(place)">
            <div class="place-time">{{ place.time }}<span v-if="index < sortablePlaces.length - 1" /></div><i :class="typeClass(place.type)">{{ index + 1 }}</i>
            <div><small>{{ place.type }} · {{ place.duration }}<template v-if="place.locked"> · 已锁定</template></small><b>{{ place.name }}</b><p>{{ place.itemStatus === 'COMPLETED' ? '已完成' : place.itemStatus === 'SKIPPED' ? '已跳过' : place.transport }}</p></div>
            <div class="sort-controls">
              <button class="drag-handle" type="button" :aria-label="'拖动' + place.name + '调整顺序'" title="按住拖动" v-on:click.stop><Rank /></button>
              <button class="sort-step" type="button" :disabled="index === 0 || sorting" :aria-label="'上移' + place.name" v-on:click.stop="movePlaceBy(place, -1)"><ArrowUp /></button>
              <button class="sort-step" type="button" :disabled="index === sortablePlaces.length - 1 || sorting" :aria-label="'下移' + place.name" v-on:click.stop="movePlaceBy(place, 1)"><ArrowDown /></button>
            </div>
            <button class="remove-place" aria-label="删除地点" v-on:click.stop="remove(place.id)"><Delete /></button>
          </article>
        </VueDraggable>
        <div v-else class="empty-planner-day"><span>⌖</span><b>Day {{ activeDay }} 还没有安排</b><p>添加想去的地点，再让系统帮你优化顺序。</p></div>
        <p class="sr-only" aria-live="polite">{{ sortAnnouncement }}</p>
        <button class="add-place-button" @click="openAdd"><Plus />添加景点或餐厅</button>
      </aside>

      <section class="planner-map">
        <div class="map-search"><div class="map-search-box"><el-input v-model="search" :prefix-icon="Search" :loading="searching" :placeholder="mapSearchEnabled ? '搜索高德地点，或筛选当天地点' : '筛选当天的景点、餐厅或酒店'" clearable /><div v-if="remoteResults.length" class="poi-results"><button v-for="place in remoteResults" :key="place.providerPlaceId" @click="chooseRemotePlace(place)"><span><b>{{ place.name }}</b><small>{{ place.category }}</small></span><em>{{ place.address || trip.city }}</em></button></div></div><el-button type="primary" :icon="Plus" @click="openAdd">添加地点</el-button></div>
        <MapCanvas :city="trip.city" :places="visiblePlaces" :selected-id="selected?.id" :route-points="trip.routePoints?.[activeDay] || []" @select="selectPlace" />
      </section>

      <PlannerAssistantPanel
        v-if="sidePanelMode === 'assistant'"
        :trip-id="trip.id"
        :city="trip.city"
        :selected-day-id="trip.dayIds?.[activeDay]"
        :selected-item-id="selected?.id"
        :has-selected-place="Boolean(selected)"
        @show-place="sidePanelMode = 'place'"
        @proposal-applied="handleProposalApplied"
      />

      <PlaceDetailPanel
        v-if="selected && sidePanelMode === 'place'"
        :show-tabs="true"
        :place="selected"
        @close="closePlaceDetail"
        @assistant="sidePanelMode = 'assistant'"
        @edit="openPlaceEdit"
        @status="setItemStatus"
        @toggle-lock="toggleLock"
        @remove="removePlaceFromDetail"
      />
    </div>

    <PlannerMobileNav v-model="mobileView" />

    <el-dialog v-model="routeHistoryOpen" :title="`Day ${activeDay} 路线历史`" width="min(600px, 92vw)">
      <div v-loading="routeHistoryLoading" class="route-history-dialog">
        <el-alert v-if="routeHistoryError" :title="routeHistoryError" type="error" show-icon :closable="false">
          <template #default><el-button text type="primary" @click="openRouteHistory">重新加载</el-button></template>
        </el-alert>
        <el-empty v-else-if="!routeHistoryLoading && !routeHistory.length" description="当天还没有生成过路线" />
        <ol v-else class="route-history-list">
          <li v-for="plan in routeHistory" :key="plan.id" :class="{ active: plan.status === 'ACTIVE' }">
            <header>
              <span><b>版本 {{ plan.version }}</b><el-tag size="small" :type="plan.status === 'ACTIVE' ? 'success' : plan.status === 'STALE' ? 'warning' : 'info'">{{ routeStatusLabel(plan.status) }}</el-tag></span>
              <time :datetime="plan.calculatedAt">{{ formatRouteTime(plan.calculatedAt) }}</time>
            </header>
            <dl>
              <div><dt>来源</dt><dd>{{ plan.provider || 'ESTIMATE' }}</dd></div>
              <div><dt>距离</dt><dd>{{ (plan.distanceMeters / 1000).toFixed(1) }} km</dd></div>
              <div><dt>通勤</dt><dd>{{ plan.travelMinutes }} 分钟</dd></div>
              <div><dt>步行</dt><dd>{{ plan.walkingMinutes }} 分钟</dd></div>
            </dl>
            <p v-if="plan.warnings?.length">{{ plan.warnings.join('；') }}</p>
            <footer class="route-history-actions">
              <small v-if="!plan.activatable">{{ plan.activationBlockReason || '当前版本不可重新激活' }}</small>
              <el-button v-else size="small" type="primary" plain :loading="activatingRouteId === plan.id" @click="activateHistoricalRoute(plan)">重新激活</el-button>
            </footer>
          </li>
        </ol>
        <p class="route-history-readonly">只有地点、时间和约束仍兼容的历史版本可以重新激活。</p>
      </div>
    </el-dialog>

    <el-dialog v-model="addOpen" title="添加行程地点" width="min(520px, 92vw)" destroy-on-close>
      <el-form :model="addForm" label-position="top"><div class="dialog-form-grid"><el-form-item label="地点名称" class="span-2"><el-input v-model="addForm.name" placeholder="例如：洪崖洞" /></el-form-item><el-form-item v-if="addForm.address" label="地点地址" class="span-2"><el-input v-model="addForm.address" readonly /></el-form-item><el-form-item label="英文名"><el-input v-model="addForm.english" placeholder="可选" /></el-form-item><el-form-item label="类型"><el-select v-model="addForm.type"><el-option v-for="type in ['景点','美食','酒店','购物']" :key="type" :value="type" /></el-select></el-form-item><el-form-item label="安排日期"><el-select v-model="addForm.day"><el-option v-for="day in trip.days" :key="day" :label="`Day ${day}`" :value="day" /></el-select></el-form-item><el-form-item label="优先级"><el-select v-model="addForm.priority"><el-option label="必去" value="MUST_GO" /><el-option label="想去" value="WANT_TO_GO" /><el-option label="备选" value="OPTIONAL" /></el-select></el-form-item><el-form-item label="开始时间"><el-time-select v-model="addForm.time" start="07:00" step="00:30" end="23:00" /></el-form-item><el-form-item label="停留时长"><el-input v-model="addForm.duration" /></el-form-item><el-form-item label="预算"><el-input-number v-model="addForm.cost" :min="0" :step="50" /></el-form-item><el-form-item label="交通建议"><el-input v-model="addForm.transport" /></el-form-item><el-form-item label="备注" class="span-2"><el-input v-model="addForm.note" type="textarea" :rows="3" /></el-form-item></div></el-form>
      <template #footer><el-button @click="addOpen = false">取消</el-button><el-button type="primary" :loading="saving" @click="submitPlace">添加到行程</el-button></template>
    </el-dialog>

    <el-dialog v-model="editPlaceOpen" title="编辑地点安排" width="min(520px, 92vw)">
      <el-form :model="editPlaceForm" label-position="top"><div class="dialog-form-grid"><el-form-item label="安排日期"><el-select v-model="editPlaceForm.day"><el-option v-for="day in trip.days" :key="day" :label="`Day ${day}`" :value="day" /></el-select></el-form-item><el-form-item label="执行状态"><el-select v-model="editPlaceForm.itemStatus"><el-option label="待开始" value="PENDING" /><el-option label="已完成" value="COMPLETED" /><el-option label="已跳过" value="SKIPPED" /></el-select></el-form-item><el-form-item label="开始时间"><el-time-select v-model="editPlaceForm.time" start="07:00" step="00:30" end="23:00" /></el-form-item><el-form-item label="优先级"><el-select v-model="editPlaceForm.priority"><el-option label="必去" value="MUST_GO" /><el-option label="想去" value="WANT_TO_GO" /><el-option label="备选" value="OPTIONAL" /></el-select></el-form-item><el-form-item label="停留时长"><el-input v-model="editPlaceForm.duration" /></el-form-item><el-form-item label="预算"><el-input-number v-model="editPlaceForm.cost" :min="0" :step="50" /></el-form-item><el-form-item label="交通建议" class="span-2"><el-input v-model="editPlaceForm.transport" /></el-form-item><el-form-item label="备注" class="span-2"><el-input v-model="editPlaceForm.note" type="textarea" :rows="3" /></el-form-item></div></el-form>
      <template #footer><el-button @click="editPlaceOpen = false">取消</el-button><el-button type="primary" :loading="saving" @click="savePlaceEdit">保存安排</el-button></template>
    </el-dialog>

    <el-dialog v-model="editOpen" title="编辑旅行信息" width="min(480px, 92vw)"><el-form :model="editForm" label-position="top"><el-form-item label="旅行标题"><el-input v-model="editForm.title" /></el-form-item><div class="dialog-form-grid"><el-form-item label="旅行天数"><el-input-number v-model="editForm.days" :min="1" :max="30" /></el-form-item><el-form-item label="预算"><el-input-number v-model="editForm.budget" :min="0" :step="500" /></el-form-item><el-form-item label="状态"><el-select v-model="editForm.status"><el-option v-for="status in ['规划中','即将出发','已完成']" :key="status" :value="status" /></el-select></el-form-item><el-form-item label="旅行节奏"><el-select v-model="editForm.pace"><el-option v-for="pace in ['轻松','适中','紧凑']" :key="pace" :value="pace" /></el-select></el-form-item></div></el-form><template #footer><el-button @click="editOpen = false">取消</el-button><el-button type="primary" :loading="saving" @click="saveEdit">保存修改</el-button></template></el-dialog>
  </div>
  <el-result v-else icon="warning" title="旅行不存在" sub-title="这段旅行可能已被删除"><template #extra><el-button type="primary" @click="router.push('/')">返回首页</el-button></template></el-result>
</template>
