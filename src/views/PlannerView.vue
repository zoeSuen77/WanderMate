<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { VueDraggable } from 'vue-draggable-plus'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, ArrowUp, Calendar, Check, Close, Delete, EditPen, Lock, Plus, Rank, Search, Unlock } from '@element-plus/icons-vue'
import MapCanvas from '../components/MapCanvas.vue'
import { type Place, type PlaceType } from '../data/mock'
import { useTripStore } from '../stores/tripStore'
import { mapApi, type MapPlace } from '../api/maps'

const route = useRoute()
const router = useRouter()
const store = useTripStore()
const trip = computed(() => store.getTrip(route.params.id))
const activeDay = ref(1)
const selected = ref<Place | null>(null)
const search = ref('')
const addOpen = ref(false)
const editOpen = ref(false)
const editPlaceOpen = ref(false)
const saving = ref(false)
const searching = ref(false)
const mapSearchEnabled = ref(false)
const remoteResults = ref<MapPlace[]>([])
let searchTimer: ReturnType<typeof setTimeout> | undefined
const addForm = reactive({ name: '', english: '', type: '景点' as PlaceType, day: 1, time: '10:00', duration: '1.5小时', transport: '待规划', cost: 0, note: '', priority: 'WANT_TO_GO' as NonNullable<Place['priority']>, address: '', latitude: undefined as number | undefined, longitude: undefined as number | undefined, provider: '', providerPlaceId: '' })
const editPlaceForm = reactive({ day: 1, time: '10:00', duration: '1.5小时', cost: 0, note: '', transport: '待规划', priority: 'WANT_TO_GO' as NonNullable<Place['priority']>, itemStatus: 'PENDING' as NonNullable<Place['itemStatus']> })
const editForm = reactive({ title: '', days: 1, budget: 0, status: '规划中' as '规划中' | '已完成' | '即将出发', pace: '适中' })
const drawerOpen = computed(() => Boolean(selected.value))
const dayPlaces = computed(() => (trip.value?.places || []).filter((place) => (place.day || 1) === activeDay.value).sort((a, b) => (a.order || 0) - (b.order || 0) || a.time.localeCompare(b.time)))
const visiblePlaces = computed(() => {
  const keyword = search.value.trim().toLowerCase()
  return keyword ? dayPlaces.value.filter((place) => `${place.name}${place.english}${place.type}`.toLowerCase().includes(keyword)) : dayPlaces.value
})
const routeSummary = computed(() => trip.value?.routeSummaries?.[activeDay.value])
const selectedStatus = computed(() => selected.value?.itemStatus || 'PENDING')
const routeStatusText = computed(() => ({ ACTIVE: '路线有效', STALE: '路线已过期', FAILED: '生成失败', DRAFT: '生成中' }[routeSummary.value?.status || ''] || '尚未生成路线'))
const routeStatusClass = computed(() => (routeSummary.value?.status || 'EMPTY').toLowerCase())
const plannedMinutes = computed(() => dayPlaces.value.reduce((sum, place) => sum + Math.round((Number.parseFloat(place.duration) || 1) * 60), 0) + (routeSummary.value?.travelMinutes || 0))
const sortablePlaces = ref<Place[]>([])
const sorting = ref(false)
const sortAnnouncement = ref('')
const typeClass = (type: Place['type']) => ({ '景点': 'sight', '美食': 'food', '酒店': 'hotel', '购物': 'shop' }[type])

watch(activeDay, () => { selected.value = null; addForm.day = activeDay.value })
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

    <div class="planner-workspace" :class="{ 'detail-closed': !drawerOpen }">
      <aside class="itinerary-panel">
        <div class="itinerary-heading"><div><p class="eyebrow">ITINERARY</p><h2>{{ trip.city }}行程</h2><span><Calendar />{{ trip.date }}</span></div><button @click="optimize"><span>⌁</span> 优化路线</button></div>
        <div class="day-tabs"><button v-for="day in trip.days" :key="day" :class="{ active: activeDay === day }" @click="activeDay = day"><small>DAY</small><b>{{ String(day).padStart(2, '0') }}</b></button></div>
        <div class="day-overview"><span><b>DAY {{ activeDay }}</b><small>{{ dayPlaces.length ? `${trip.city}漫游` : '自由探索' }}</small><i class="route-state" :class="routeStatusClass">{{ routeStatusText }}</i></span><em>{{ dayPlaces.length }} 个地点 · 约 {{ (plannedMinutes / 60).toFixed(1) }} 小时</em></div>
        <p v-if="routeSummary?.warnings?.length" class="route-warning">{{ routeSummary.warnings[0] }}</p>
        <VueDraggable v-if="dayPlaces.length" v-model="sortablePlaces" class="planner-place-list" role="list" aria-label="当天地点排序列表" :animation="160" handle=".drag-handle" ghost-class="sort-ghost" chosen-class="sort-chosen" :delay="120" :delay-on-touch-only="true" v-on:end="persistDraggedOrder">
          <article v-for="(place, index) in sortablePlaces" :key="place.id" role="listitem" tabindex="0" :aria-label="place.name + '，第 ' + (index + 1) + ' 站。按 Alt 加上下方向键调整顺序'" :class="{ active: selected?.id === place.id, completed: place.itemStatus === 'COMPLETED', skipped: place.itemStatus === 'SKIPPED' }" v-on:keydown.alt.up.prevent="movePlaceBy(place, -1)" v-on:keydown.alt.down.prevent="movePlaceBy(place, 1)" v-on:click="selected = place">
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
        <MapCanvas :city="trip.city" :places="visiblePlaces" :selected-id="selected?.id" :route-points="trip.routePoints?.[activeDay] || []" @select="selected = $event" />
      </section>

      <aside v-if="selected" class="place-detail-panel">
        <button class="detail-close" aria-label="关闭详情" @click="selected = null"><Close /></button>
        <div class="detail-photo" :class="typeClass(selected.type)"><span class="detail-photo-shape" /><small>{{ selected.english }}</small><b>{{ selected.name }}</b></div>
        <div class="detail-content"><el-tag effect="plain" round>{{ selected.type }}</el-tag><el-tag v-if="selectedStatus !== 'PENDING'" :type="selectedStatus === 'COMPLETED' ? 'success' : 'info'" effect="plain" round>{{ selectedStatus === 'COMPLETED' ? '已完成' : '已跳过' }}</el-tag><h2>{{ selected.name }}</h2><p class="detail-english">{{ selected.english }}</p>
          <p class="detail-description">{{ selected.address || '暂无可靠地址信息' }}</p>
          <dl><div><dt>数据来源</dt><dd>{{ selected.provider || '用户录入' }}</dd></div><div><dt>停留时间</dt><dd>{{ selected.duration }}</dd></div><div><dt>预算估算</dt><dd>¥{{ selected.cost }}</dd></div><div><dt>交通建议</dt><dd>{{ selected.transport }}</dd></div></dl>
          <div class="detail-note"><b>✦ 行程备注</b><p>{{ selected.note || '可以在后续编辑中添加备注。' }}</p></div>
          <div class="detail-actions"><el-button type="primary" :icon="EditPen" @click="openPlaceEdit(selected)">编辑地点安排</el-button><el-button v-if="selectedStatus !== 'COMPLETED'" :icon="Check" @click="setItemStatus(selected, 'COMPLETED')">标记完成</el-button><el-button v-if="selectedStatus !== 'SKIPPED'" @click="setItemStatus(selected, 'SKIPPED')">跳过此地点</el-button><el-button v-if="selectedStatus !== 'PENDING'" @click="setItemStatus(selected, 'PENDING')">恢复待开始</el-button><el-button :icon="selected.locked ? Unlock : Lock" @click="toggleLock(selected)">{{ selected.locked ? '解锁地点' : '锁定地点' }}</el-button><el-button :icon="Delete" @click="remove(selected.id)">从行程删除</el-button></div>
        </div>
      </aside>
    </div>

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
