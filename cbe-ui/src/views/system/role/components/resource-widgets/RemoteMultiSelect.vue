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

defineOptions({ name: 'RemoteMultiSelect' })

const props = withDefaults(
  defineProps<{
    modelValue: Array<number | string>
    meta: ResourceTypeMetaVO
    disabled?: boolean
    pageFetcher?: OptionPageFetcher
    pageSize?: number
  }>(),
  {
    disabled: false,
    pageFetcher: undefined,
    pageSize: undefined
  }
)

const emit = defineEmits<{
  'update:modelValue': [ids: number[]]
  change: [ids: number[], optionsMap: Map<number, ResourceOptionVO>]
}>()

const fetcher = computed<OptionPageFetcher>(() => props.pageFetcher ?? defaultOptionPageFetcher)
const widgetProps = computed<Record<string, any>>(() => props.meta.widgetProps ?? {})
const innerPageSize = computed(
  () => props.pageSize ?? (Number(widgetProps.value.pageSize) || 20)
)

const keyword = ref('')
const pageNo = ref(1)
const total = ref(0)
const loading = ref(false)
const loadingMore = ref(false)
const optionList = ref<ResourceOptionVO[]>([])
/** 已选 label 缓存（跨页/跨搜索保留），也是回显数据源 */
const selectedMap = ref<Map<number, ResourceOptionVO>>(new Map())

const hasMore = computed(() => optionList.value.length < total.value)

/** 下拉选项 = 当前页结果 + 已选但不在当前页的选项（保证 Tag 有 label） */
const selectOptions = computed<ResourceOptionVO[]>(() => {
  const rows = [...optionList.value]
  const existed = new Set(rows.map((item) => String(item.value)))
  selectedMap.value.forEach((option) => {
    if (!existed.has(String(option.value))) {
      rows.unshift(option)
    }
  })
  return rows
})

const placeholder = computed(
  () =>
    widgetProps.value.placeholder ||
    `搜索并选择${props.meta.name}（支持编号/名称关键字）`
)

// ==================== 数据加载 ====================
async function loadOptions(reset = true) {
  if (reset) {
    pageNo.value = 1
    loading.value = true
  } else {
    if (!hasMore.value || loadingMore.value) {
      return
    }
    pageNo.value += 1
    loadingMore.value = true
  }
  try {
    const res = await fetcher.value({
      typeCode: props.meta.type,
      pageNo: pageNo.value,
      pageSize: innerPageSize.value,
      keyword: keyword.value || undefined
    })
    const list = res?.list ?? []
    if (reset) {
      optionList.value = list
    } else {
      const existed = new Set(optionList.value.map((item) => String(item.value)))
      list.forEach((item) => {
        if (!existed.has(String(item.value))) {
          optionList.value.push(item)
        }
      })
    }
    total.value = Number(res?.total ?? 0)
  } catch {
    if (!reset) {
      pageNo.value -= 1
    }
  } finally {
    loading.value = false
    loadingMore.value = false
  }
}

// 300ms 防抖远程搜索
let searchTimer: ReturnType<typeof setTimeout> | undefined
function handleRemoteSearch(value: string) {
  keyword.value = value ?? ''
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    loadOptions(true)
  }, 300)
}
onBeforeUnmount(() => clearTimeout(searchTimer))

// ==================== 滚动到底部加载下一页 ====================
const popperClass = `resource-remote-select-${Math.random().toString(36).slice(2, 10)}`
let scrollEl: HTMLElement | null = null

function handleScroll(event: Event) {
  const el = event.target as HTMLElement
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - 24) {
    if (hasMore.value && !loadingMore.value && !loading.value) {
      loadOptions(false)
    }
  }
}

function handleVisibleChange(visible: boolean) {
  if (!visible) {
    scrollEl?.removeEventListener('scroll', handleScroll)
    scrollEl = null
    return
  }
  nextTick(() => {
    scrollEl = document.querySelector<HTMLElement>(
      `.${popperClass} .el-select-dropdown__wrap`
    )
    scrollEl?.addEventListener('scroll', handleScroll)
  })
}

onBeforeUnmount(() => {
  scrollEl?.removeEventListener('scroll', handleScroll)
})

// ==================== 选择 / 回显 ====================
function emitSelection(ids: number[]) {
  emit('update:modelValue', ids)
  emit('change', ids, selectedMap.value)
}

async function echoIds(ids: number[]) {
  if (ids.length === 0) {
    selectedMap.value = new Map()
    return
  }
  const { options } = await fetchOptionsByIds(props.meta.type, ids, fetcher.value)
  const map = new Map<number, ResourceOptionVO>()
  options.forEach((option) => map.set(Number(option.value), option))
  // 接口未返回的 ID 先用 #id 占位，避免下拉展示裸 value
  ids.forEach((id) => {
    if (!map.has(id)) {
      map.set(id, { value: id, label: `#${id}` })
    }
  })
  selectedMap.value = map
}

function handleModelChange(values: Array<number | string>) {
  const ids = normalizeOptionIds(values)
  const idSet = new Set(ids)
  const map = new Map(selectedMap.value)
  Array.from(map.keys()).forEach((id) => {
    if (!idSet.has(id)) {
      map.delete(id)
    }
  })
  ids.forEach((id) => {
    if (!map.has(id)) {
      const hit = optionList.value.find((item) => Number(item.value) === id)
      if (hit) {
        map.set(id, hit)
      } else {
        map.set(id, { value: id, label: `#${id}` })
      }
    }
  })
  selectedMap.value = map
  emitSelection(ids)
}

onMounted(async () => {
  const ids = normalizeOptionIds(props.modelValue)
  if (ids.length > 0) {
    await echoIds(ids)
  }
  await loadOptions(true)
})

// 外部重置：快照恢复时重建 label 缓存
watch(
  () => props.modelValue,
  (raw) => {
    const next = normalizeOptionIds(raw)
    if (isSameIdSet(next, Array.from(selectedMap.value.keys()))) {
      return
    }
    void (async () => {
      await echoIds(next)
      emitSelection(next)
    })()
  },
  { deep: true }
)
</script>

<template>
  <ElSelect
    :model-value="modelValue"
    :disabled="disabled"
    :loading="loading"
    :popper-class="popperClass"
    class="resource-remote-select"
    multiple
    filterable
    remote
    collapse-tags
    collapse-tags-tooltip
    clearable
    :reserve-keyword="false"
    :placeholder="placeholder"
    :remote-method="handleRemoteSearch"
    @update:model-value="handleModelChange"
    @visible-change="handleVisibleChange"
  >
    <ElOption
      v-for="option in selectOptions"
      :key="String(option.value)"
      :label="option.label || `#${option.value}`"
      :value="Number(option.value)"
      :disabled="!!option.disabled"
    >
      <div class="option-row">
        <span class="option-row-label">{{ option.label || `#${option.value}` }}</span>
        <span class="option-row-sub">
          {{ option.secondaryLabel || option.code || '' }}
          <ElTag v-if="option.disabled" size="small" type="info" effect="plain">已停用</ElTag>
        </span>
      </div>
    </ElOption>
    <template #footer>
      <div class="select-footer">
        <span v-if="loadingMore">加载中...</span>
        <span v-else-if="!hasMore && optionList.length > 0">没有更多了</span>
        <span v-else>向下滚动加载更多</span>
      </div>
    </template>
  </ElSelect>
</template>

<style lang="scss" scoped>
.resource-remote-select {
  width: 100%;
}

.option-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-width: 0;
}

.option-row-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.option-row-sub {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.select-footer {
  padding: 4px 0;
  font-size: 12px;
  text-align: center;
  color: var(--el-text-color-secondary);
}
</style>
