<script lang="ts" setup>
import type {
  ResourceOptionTreeNodeVO,
  ResourceTypeMetaVO
} from '@/api/system/permission'

import { getResourceOptionTree } from '@/api/system/permission'

import { isSameIdSet, normalizeOptionIds } from './widget-utils'

defineOptions({ name: 'TreeSelectWidget' })

const props = withDefaults(
  defineProps<{
    modelValue: Array<number | string>
    meta: ResourceTypeMetaVO
    disabled?: boolean
  }>(),
  { disabled: false }
)

const emit = defineEmits<{
  'update:modelValue': [ids: number[]]
  change: [ids: number[]]
}>()

const treeData = ref<ResourceOptionTreeNodeVO[]>([])
const keyword = ref('')
const loading = ref(false)

/** 默认父子不联动（授权以节点 ID 为准），可由 widgetProps.treeCheckStrictly=false 开启联动 */
const checkStrictly = computed(
  () => props.meta.widgetProps?.treeCheckStrictly ?? true
)
const placeholder = computed(
  () => props.meta.widgetProps?.placeholder || `请选择${props.meta.name}`
)

async function loadTree() {
  loading.value = true
  try {
    treeData.value = await getResourceOptionTree({
      typeCode: props.meta.type,
      keyword: keyword.value || undefined
    })
  } catch {
    treeData.value = []
  } finally {
    loading.value = false
  }
}

let searchTimer: ReturnType<typeof setTimeout> | undefined
watch(keyword, () => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(loadTree, 300)
})
onBeforeUnmount(() => clearTimeout(searchTimer))

function handleChange(values: Array<number | string>) {
  const ids = normalizeOptionIds(values)
  emit('update:modelValue', ids)
  emit('change', ids)
}

onMounted(loadTree)

// 外部重置（快照恢复）：ElTreeSelect 直接以 modelValue 受控，无需额外回显请求；
// 仅在模型被外部替换且与当前不一致时触发一次同步事件，保持父级归一化
watch(
  () => props.modelValue,
  (raw) => {
    const ids = normalizeOptionIds(raw)
    if (!isSameIdSet(ids, props.modelValue)) {
      emit('update:modelValue', ids)
    }
  }
)
</script>

<template>
  <div class="tree-select-widget">
    <ElInput
      v-model="keyword"
      class="tree-search"
      clearable
      placeholder="输入关键字搜索树节点"
    >
      <template #prefix>
        <Icon icon="ep:search" />
      </template>
    </ElInput>
    <ElTreeSelect
      :model-value="modelValue"
      :data="treeData"
      :props="{ label: 'label', children: 'children', disabled: 'disabled' }"
      :disabled="disabled"
      :loading="loading"
      :multiple="true"
      :show-checkbox="true"
      :check-strictly="checkStrictly"
      :render-after-expand="false"
      node-key="value"
      filterable
      collapse-tags
      collapse-tags-tooltip
      clearable
      :placeholder="placeholder"
      class="!w-full"
      @update:model-value="handleChange"
    />
    <div class="tree-tip">
      <Icon icon="ep:info-filled" />
      <span>
        {{ checkStrictly ? '父子节点不联动，仅提交勾选的节点 ID。' : '父子节点联动勾选，保存时同时提交父与子 ID。' }}
      </span>
    </div>
  </div>
</template>

<style lang="scss" scoped>
.tree-select-widget {
  width: 100%;
  min-width: 0;
}

.tree-search {
  margin-bottom: 8px;
}

.tree-tip {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
