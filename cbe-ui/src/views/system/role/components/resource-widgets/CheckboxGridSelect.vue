<script lang="ts" setup>
import type {
  ResourceOptionVO,
  ResourceTypeMetaVO
} from '@/api/system/permission'

import type { OptionPageFetcher } from './widget-utils'

import {
  defaultOptionPageFetcher,
  fetchOptionsByIds,
  isSameIdSet,
  normalizeOptionIds
} from './widget-utils'

defineOptions({ name: 'CheckboxGridSelect' })

const props = withDefaults(
  defineProps<{
    /** v-model：已选资源 ID 集合 */
    modelValue: Array<number | string>
    /** 资源类型元数据 */
    meta: ResourceTypeMetaVO
    /** 列数，默认取 meta.widgetProps.columns ?? 3 */
    columns?: number
    /** 每页条数，默认取 meta.widgetProps.pageSize ?? 30 */
    pageSize?: number
    disabled?: boolean
    /** 自定义分页获取器（配置中心预览用），默认走资源选项接口 */
    pageFetcher?: OptionPageFetcher
    /** 精简模式：隐藏全选/反选等批量工具（预览场景） */
    simple?: boolean
  }>(),
  {
    columns: undefined,
    pageSize: undefined,
    disabled: false,
    pageFetcher: undefined,
    simple: false
  }
)

const emit = defineEmits<{
  'update:modelValue': [ids: number[]]
  change: [ids: number[], optionsMap: Map<number, ResourceOptionVO>]
  'missing-change': [count: number]
}>()

const message = useMessage()

const fetcher = computed<OptionPageFetcher>(() => props.pageFetcher ?? defaultOptionPageFetcher)
const widgetProps = computed<Record<string, any>>(() => props.meta.widgetProps ?? {})
const columnCount = computed(
  () => props.columns ?? (Number(widgetProps.value.columns) || 3)
)
const defaultPageSize = computed(
  () => props.pageSize ?? (Number(widgetProps.value.pageSize) || 30)
)

// ==================== 选择状态：selectedMap 为唯一事实源 ====================
const selectedMap = ref<Map<number, ResourceOptionVO>>(new Map())
const missingIds = ref<number[]>([])

// ==================== 列表 / 查询 / 分页状态 ====================
const optionList = ref<ResourceOptionVO[]>([])
const total = ref(0)
const pageNo = ref(1)
const currentPageSize = ref(defaultPageSize.value)
const loading = ref(false)
const loadError = ref(false)
const allMatchedLoading = ref(false)
const queryForm = reactive<Record<string, string>>({})
const selectedCollapse = ref<string[]>([])

const queryFields = computed(() => props.meta.queryFields ?? [])

// 初始化查询表单键
queryFields.value.forEach((field) => {
  queryForm[field.field] = ''
})

const gridStyle = computed<Record<string, string>>(() => ({
  '--rc-columns': String(columnCount.value)
}))

const initialLoading = computed(() => loading.value && optionList.value.length === 0)

const selectedEntries = computed(() =>
  Array.from(selectedMap.value.entries()).map(([id, option]) => ({ id, option }))
)

const selectedCount = computed(() => selectedMap.value.size + missingIds.value.length)

// ==================== 查询条件 ====================
function buildConditions() {
  return queryFields.value
    .map((field) => ({
      field: field.field,
      value: (queryForm[field.field] ?? '').trim(),
      operator: field.operator || 'LIKE'
    }))
    .filter((condition) => condition.value !== '')
}

async function loadPage() {
  loading.value = true
  loadError.value = false
  try {
    const res = await fetcher.value({
      typeCode: props.meta.type,
      pageNo: pageNo.value,
      pageSize: currentPageSize.value,
      conditions: buildConditions()
    })
    optionList.value = res?.list ?? []
    total.value = Number(res?.total ?? 0)
  } catch {
    // 全局 axios 拦截器已统一提示后端 msg；这里仅切换为内联错误重试态
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pageNo.value = 1
  loadPage()
}

function handleResetQuery() {
  queryFields.value.forEach((field) => {
    queryForm[field.field] = ''
  })
  pageNo.value = 1
  loadPage()
}

function handlePageChange(page: number) {
  pageNo.value = page
  loadPage()
}

function handleSizeChange(size: number) {
  currentPageSize.value = size
  pageNo.value = 1
  loadPage()
}

// searchTrigger=input 时 300ms 防抖自动查询；默认按钮/回车触发
let searchTimer: ReturnType<typeof setTimeout> | undefined
watch(
  queryForm,
  () => {
    if (widgetProps.value.searchTrigger !== 'input') {
      return
    }
    clearTimeout(searchTimer)
    searchTimer = setTimeout(() => {
      pageNo.value = 1
      loadPage()
    }, 300)
  },
  { deep: true }
)
onBeforeUnmount(() => clearTimeout(searchTimer))

// ==================== 回显 ====================
function emitSelection() {
  const ids = normalizeOptionIds([
    ...selectedMap.value.keys(),
    ...missingIds.value
  ])
  emit('update:modelValue', ids)
  emit('change', ids, selectedMap.value)
  emit('missing-change', missingIds.value.length)
}

async function echoIds(ids: number[]) {
  if (ids.length === 0) {
    selectedMap.value = new Map()
    missingIds.value = []
    emitSelection()
    return
  }
  try {
    const { options, missingIds: missing } = await fetchOptionsByIds(
      props.meta.type,
      ids,
      fetcher.value
    )
    const map = new Map<number, ResourceOptionVO>()
    options.forEach((option) => map.set(Number(option.value), option))
    selectedMap.value = map
    missingIds.value = missing
    emitSelection()
  } catch {
    // 回显失败不阻塞第一页候选加载；保留原始 ID 由父级模型持有
  }
}

onMounted(async () => {
  const ids = normalizeOptionIds(props.modelValue)
  if (ids.length > 0) {
    await echoIds(ids)
  }
  await loadPage()
})

// 外部重置（面板重置/快照恢复）：与当前集合不一致时重建选择态
watch(
  () => props.modelValue,
  (raw) => {
    if (isSameIdSet(raw, collectIds())) {
      return
    }
    void rebuildFromExternal(normalizeOptionIds(raw))
  },
  { deep: true }
)

function collectIds(): number[] {
  return normalizeOptionIds([...selectedMap.value.keys(), ...missingIds.value])
}

async function rebuildFromExternal(ids: number[]) {
  const idSet = new Set(ids)
  const map = new Map(selectedMap.value)
  Array.from(map.keys()).forEach((id) => {
    if (!idSet.has(id)) {
      map.delete(id)
    }
  })
  const remainMissing = missingIds.value.filter((id) => idSet.has(id))
  const need = ids.filter((id) => !map.has(id))
  selectedMap.value = map
  missingIds.value = remainMissing
  if (need.length > 0) {
    try {
      const { options, missingIds: missing } = await fetchOptionsByIds(
        props.meta.type,
        need,
        fetcher.value
      )
      options.forEach((option) => map.set(Number(option.value), option))
      selectedMap.value = new Map(map)
      missingIds.value = Array.from(new Set([...remainMissing, ...missing]))
    } catch {
      // 忽略：外部模型仍保留 ID，下次交互会再次尝试
    }
  }
  emitSelection()
}

// ==================== 单个勾选 ====================
function isChecked(option: ResourceOptionVO): boolean {
  return selectedMap.value.has(Number(option.value))
}

function toggleOption(option: ResourceOptionVO) {
  if (props.disabled || option.disabled) {
    return
  }
  const id = Number(option.value)
  const map = new Map(selectedMap.value)
  if (map.has(id)) {
    map.delete(id)
  } else {
    map.set(id, option)
  }
  selectedMap.value = map
  emitSelection()
}

function removeSelected(id: number) {
  const map = new Map(selectedMap.value)
  map.delete(id)
  selectedMap.value = map
  emitSelection()
}

function removeMissing(id: number) {
  missingIds.value = missingIds.value.filter((item) => item !== id)
  emitSelection()
}

// ==================== 本页全选 / 半选 ====================
const selectablePageOptions = computed(() =>
  optionList.value.filter((option) => !option.disabled)
)
const checkedPageCount = computed(
  () =>
    selectablePageOptions.value.filter((option) =>
      selectedMap.value.has(Number(option.value))
    ).length
)
const allPageChecked = computed(
  () =>
    selectablePageOptions.value.length > 0 &&
    checkedPageCount.value === selectablePageOptions.value.length
)
const pageIndeterminate = computed(
  () => checkedPageCount.value > 0 && !allPageChecked.value
)

function toggleSelectAllPage(checked: boolean | string | number) {
  const map = new Map(selectedMap.value)
  if (checked) {
    selectablePageOptions.value.forEach((option) =>
      map.set(Number(option.value), option)
    )
  } else {
    selectablePageOptions.value.forEach((option) =>
      map.delete(Number(option.value))
    )
  }
  selectedMap.value = map
  emitSelection()
}

// ==================== 全选全部匹配 / 反选 ====================
async function fetchAllMatchedIds(): Promise<number[] | null> {
  const res = await fetcher.value({
    typeCode: props.meta.type,
    pageNo: 1,
    pageSize: currentPageSize.value,
    conditions: buildConditions(),
    selectAllMode: true
  })
  if (!res?.allMatchedIds) {
    return null
  }
  return res.allMatchedIds.map((id) => Number(id))
}

/** 把 ID 数组合并进 Map，缺失 label 的分批回显补全 */
async function mergeMatchedIds(ids: number[], invert = false) {
  const map = new Map(selectedMap.value)
  const needLabel: number[] = []
  ids.forEach((id) => {
    const exists = map.has(id)
    if (invert) {
      if (exists) {
        map.delete(id)
      } else {
        map.set(id, { value: id, label: `#${id}` })
        needLabel.push(id)
      }
    } else if (!exists) {
      map.set(id, { value: id, label: `#${id}` })
      needLabel.push(id)
    }
  })
  selectedMap.value = map
  emitSelection()
  if (needLabel.length > 0) {
    try {
      const { options } = await fetchOptionsByIds(
        props.meta.type,
        needLabel,
        fetcher.value
      )
      const next = new Map(selectedMap.value)
      options.forEach((option) => next.set(Number(option.value), option))
      selectedMap.value = next
      emitSelection()
    } catch {
      // label 补全失败时保留 #id 占位，不影响 ID 集合
    }
  }
}

async function selectAllMatched() {
  allMatchedLoading.value = true
  try {
    const ids = await fetchAllMatchedIds()
    if (!ids) {
      message.warning('后端未返回全部匹配 ID，请缩小筛选范围后重试')
      return
    }
    await mergeMatchedIds(ids, false)
    message.success(`已合并当前筛选下全部 ${ids.length} 项`)
  } catch {
    // 超 5000 等错误由全局拦截器展示后端 msg
  } finally {
    allMatchedLoading.value = false
  }
}

function invertPage() {
  const map = new Map(selectedMap.value)
  selectablePageOptions.value.forEach((option) => {
    const id = Number(option.value)
    if (map.has(id)) {
      map.delete(id)
    } else {
      map.set(id, option)
    }
  })
  selectedMap.value = map
  emitSelection()
}

/** 反选下拉命令分发 */
function handleInvertCommand(command: string) {
  if (command === 'page') {
    invertPage()
  } else {
    void invertAllMatched()
  }
}

const invertAllLoading = ref(false)
async function invertAllMatched() {
  invertAllLoading.value = true
  try {
    const ids = await fetchAllMatchedIds()
    if (!ids) {
      message.warning('后端未返回全部匹配 ID，请缩小筛选范围后重试')
      return
    }
    await mergeMatchedIds(ids, true)
  } catch {
    // 错误提示由全局拦截器处理
  } finally {
    invertAllLoading.value = false
  }
}

// ==================== 清空 ====================
async function clearAll() {
  if (selectedCount.value > 50) {
    try {
      await message.confirm(`已选 ${selectedCount.value} 项，确定清空全部已选资源吗？`)
    } catch {
      return
    }
  }
  selectedMap.value = new Map()
  missingIds.value = []
  emitSelection()
}

/** Tag 展示文本：优先 label，其次 code，最后 #id */
function tagLabel(id: number, option?: ResourceOptionVO): string {
  if (option?.label) {
    return option.label
  }
  if (option?.code) {
    return option.code
  }
  return `#${id}`
}
</script>

<template>
  <div class="resource-checkbox-widget">
    <!-- 查询筛选区（由 meta.queryFields 动态渲染） -->
    <ElForm
      v-if="queryFields.length > 0"
      class="query-form"
      :inline="true"
      @submit.prevent
    >
      <ElFormItem
        v-for="field in queryFields"
        :key="field.field"
        :label="field.label"
      >
        <ElSelect
          v-if="field.component === 'SELECT'"
          v-model="queryForm[field.field]"
          class="!w-200px"
          clearable
          filterable
          :placeholder="field.placeholder || `请选择${field.label}`"
          @change="handleSearch"
        >
          <ElOption
            v-for="opt in field.options || []"
            :key="String(opt.value)"
            :label="opt.label"
            :value="opt.value"
          />
        </ElSelect>
        <ElInput
          v-else
          v-model="queryForm[field.field]"
          class="!w-200px"
          clearable
          :placeholder="field.placeholder || `请输入${field.label}`"
          @keyup.enter="handleSearch"
        />
      </ElFormItem>
      <ElFormItem>
        <ElButton type="primary" @click="handleSearch">
          <Icon class="mr-4px" icon="ep:search" />
          查询
        </ElButton>
        <ElButton @click="handleResetQuery">
          <Icon class="mr-4px" icon="ep:refresh-left" />
          重置
        </ElButton>
      </ElFormItem>
    </ElForm>

    <!-- 工具条 -->
    <div class="toolbar">
      <div class="toolbar-left">
        <span class="selected-summary">已选 {{ selectedCount }} 项</span>
        <ElTooltip
          content="「全选全部匹配」会把当前筛选结果的 ID 固化为资源快照，此后新增且符合条件的资源不会自动包含；需要未来新增也可见请选择「全部资源」。"
          placement="top"
        >
          <Icon class="snapshot-tip" icon="ep:warning-filled" />
        </ElTooltip>
      </div>
      <div v-if="!simple" class="toolbar-right">
        <ElCheckbox
          :model-value="allPageChecked"
          :indeterminate="pageIndeterminate"
          :disabled="disabled || selectablePageOptions.length === 0"
          @change="toggleSelectAllPage"
        >
          全选本页
        </ElCheckbox>
        <ElButton
          size="small"
          :loading="allMatchedLoading"
          :disabled="disabled || total === 0"
          @click="selectAllMatched"
        >
          全选全部匹配（{{ total }}）
        </ElButton>
        <ElDropdown trigger="click" @command="handleInvertCommand">
          <ElButton size="small" :loading="invertAllLoading" :disabled="disabled">
            反选
            <Icon class="ml-2px" icon="ep:arrow-down" />
          </ElButton>
          <template #dropdown>
            <ElDropdownMenu>
              <ElDropdownItem command="page">反选本页</ElDropdownItem>
              <ElDropdownItem command="all">反选全部匹配</ElDropdownItem>
            </ElDropdownMenu>
          </template>
        </ElDropdown>
        <ElButton size="small" :disabled="disabled || selectedCount === 0" @click="clearAll">
          清空
        </ElButton>
      </div>
    </div>

    <!-- Checkbox 分栏网格 -->
    <div v-loading="loading" class="grid-wrapper">
      <ElSkeleton v-if="initialLoading" :rows="5" animated />
      <div v-else-if="loadError" class="state-block error-block">
        <ElEmpty description="选项数据加载失败">
          <ElButton type="primary" size="small" @click="loadPage">
            <Icon class="mr-4px" icon="ep:refresh-right" />
            重试
          </ElButton>
        </ElEmpty>
      </div>
      <ElEmpty v-else-if="optionList.length === 0" description="未查询到匹配资源" />
      <div v-else class="option-grid" :style="gridStyle">
        <ElCheckbox
          v-for="option in optionList"
          :key="String(option.value)"
          :model-value="isChecked(option)"
          :disabled="disabled || !!option.disabled"
          class="option-checkbox"
          @change="() => toggleOption(option)"
        >
          <span class="option-content">
            <span class="option-title">{{ option.label || `#${option.value}` }}</span>
            <span class="option-sub">
              {{ option.secondaryLabel || option.code || '' }}
              <ElTag v-if="option.disabled" size="small" type="info" effect="plain">
                已停用
              </ElTag>
            </span>
          </span>
        </ElCheckbox>
      </div>
    </div>

    <!-- 分页 -->
    <div v-if="total > 0" class="pagination-row">
      <ElPagination
        background
        small
        :current-page="pageNo"
        :page-size="currentPageSize"
        :page-sizes="[10, 20, 30, 50]"
        :total="total"
        layout="total, sizes, prev, pager, next, jumper"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
    </div>

    <!-- 已选清单（可折叠，默认收起） -->
    <ElCollapse v-model="selectedCollapse" class="selected-collapse">
      <ElCollapseItem name="selected">
        <template #title>
          <span class="collapse-title">
            已选清单
            <ElTag size="small" type="primary" effect="plain">{{ selectedMap.size }} 有效</ElTag>
            <ElTag v-if="missingIds.length > 0" size="small" type="danger" effect="plain">
              {{ missingIds.length }} 已失效
            </ElTag>
          </span>
        </template>

        <div v-if="missingIds.length > 0" class="missing-group">
          <div class="missing-group-title">以下资源已不存在或无权限（失效 ID 快照）：</div>
          <div class="tag-list">
            <ElTag
              v-for="id in missingIds"
              :key="`missing-${id}`"
              closable
              type="danger"
              effect="light"
              @close="removeMissing(id)"
            >
              #{{ id }} 已失效
            </ElTag>
          </div>
        </div>

        <div v-if="selectedEntries.length > 0" class="tag-list">
          <ElTag
            v-for="{ id, option } in selectedEntries"
            :key="`selected-${id}`"
            closable
            :type="option.disabled ? 'info' : 'primary'"
            effect="light"
            @close="removeSelected(id)"
          >
            {{ tagLabel(id, option) }}
            <span v-if="option.disabled" class="tag-disabled-mark">（已停用）</span>
          </ElTag>
        </div>
        <ElEmpty
          v-if="selectedEntries.length === 0 && missingIds.length === 0"
          :image-size="60"
          description="尚未选择任何资源"
        />
      </ElCollapseItem>
    </ElCollapse>
  </div>
</template>

<style lang="scss" scoped>
.resource-checkbox-widget {
  width: 100%;
  min-width: 0;
}

.query-form {
  margin-bottom: 4px;

  :deep(.el-form-item) {
    margin-bottom: 8px;
  }
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
  margin: 6px 0 10px;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 6px;
}

.toolbar-right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.selected-summary {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.snapshot-tip {
  font-size: 15px;
  color: var(--el-color-warning);
  cursor: help;
}

.grid-wrapper {
  min-height: 120px;
}

.option-grid {
  display: grid;
  grid-template-columns: repeat(var(--rc-columns, 3), minmax(0, 1fr));
  gap: 8px 16px;
}

.option-checkbox {
  align-items: flex-start;
  width: 100%;
  min-width: 0;
  margin-right: 0;
  height: auto;
  white-space: normal;

  :deep(.el-checkbox__label) {
    flex: 1;
    min-width: 0;
    white-space: normal;
    line-height: 1.35;
  }
}

.option-content {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.option-title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  color: var(--el-text-color-primary);
}

.option-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);

  .el-tag {
    transform: scale(0.9);
    transform-origin: left center;
  }
}

.state-block {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 160px;
}

.pagination-row {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.selected-collapse {
  margin-top: 10px;
  border-top: 1px dashed var(--el-border-color);

  :deep(.el-collapse-item__header) {
    height: 36px;
    font-size: 13px;
    font-weight: 600;
  }
}

.collapse-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.missing-group {
  margin-bottom: 8px;
  padding: 8px 10px;
  background: var(--el-color-danger-light-9);
  border-radius: 4px;
}

.missing-group-title {
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--el-color-danger);
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.tag-disabled-mark {
  color: var(--el-text-color-secondary);
}

/* 响应式降列：1280 -> 2 列，768 -> 1 列 */
@media (max-width: 1280px) {
  .option-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 768px) {
  .option-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .pagination-row {
    justify-content: center;
  }
}
</style>
