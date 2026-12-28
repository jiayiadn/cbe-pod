<script lang="ts" setup>
import type { ResourceOptionVO, ResourceTypeMetaVO } from '@/api/system/permission'

import type { OptionPageFetcher } from './widget-utils'

import { getResourcePicker } from '../../resource-picker-registry'
import CheckboxGridSelect from './CheckboxGridSelect.vue'
import RemoteMultiSelect from './RemoteMultiSelect.vue'
import TreeSelectWidget from './TreeSelectWidget.vue'

defineOptions({ name: 'ResourceWidgetRenderer' })

const props = withDefaults(
  defineProps<{
    /** v-model：已选资源 ID 集合 */
    modelValue: Array<number | string>
    /** 资源类型元数据 */
    meta: ResourceTypeMetaVO
    /** 回显上下文（预留，一般不需要） */
    roleId?: number
    disabled?: boolean
    /** 自定义分页获取器（配置中心预览注入） */
    pageFetcher?: OptionPageFetcher
    /** 精简模式（预览场景隐藏批量工具） */
    simple?: boolean
  }>(),
  {
    roleId: undefined,
    disabled: false,
    pageFetcher: undefined,
    simple: false
  }
)

const emit = defineEmits<{
  'update:modelValue': [ids: number[]]
  change: [ids: number[], optionsMap?: Map<number, ResourceOptionVO>]
  'missing-change': [count: number]
}>()

/** CUSTOM 类型可经 resource-picker-registry 注册业务专属组件 */
const registryPicker = computed(() => getResourcePicker(props.meta.type))

const widgetType = computed(() => props.meta.widgetType || 'CHECKBOX')

// 未知 widgetType 回落远程多选并告警，避免白屏
watch(
  widgetType,
  (type) => {
    const known = ['CHECKBOX', 'SELECT', 'TREE_SELECT', 'TRANSFER', 'CUSTOM']
    if (!known.includes(type)) {
      console.warn(
        `[WidgetRenderer] 未知的 widgetType="${type}"（资源类型 ${props.meta.type}），已回落为 RemoteMultiSelect`
      )
    }
  },
  { immediate: true }
)

function handleUpdate(ids: number[]) {
  emit('update:modelValue', ids)
}

function handleChange(ids: number[], optionsMap?: Map<number, ResourceOptionVO>) {
  emit('change', ids, optionsMap)
}

function handleMissingChange(count: number) {
  emit('missing-change', count)
}
</script>

<template>
  <!-- CHECKBOX：复选框分栏网格（产品样板） -->
  <CheckboxGridSelect
    v-if="widgetType === 'CHECKBOX'"
    :model-value="modelValue"
    :meta="meta"
    :disabled="disabled"
    :page-fetcher="pageFetcher"
    :simple="simple"
    @update:model-value="handleUpdate"
    @change="handleChange"
    @missing-change="handleMissingChange"
  />

  <!-- SELECT：远程多选下拉 -->
  <RemoteMultiSelect
    v-else-if="widgetType === 'SELECT'"
    :model-value="modelValue"
    :meta="meta"
    :disabled="disabled"
    :page-fetcher="pageFetcher"
    @update:model-value="handleUpdate"
    @change="handleChange"
  />

  <!-- TREE_SELECT：树多选 -->
  <TreeSelectWidget
    v-else-if="widgetType === 'TREE_SELECT'"
    :model-value="modelValue"
    :meta="meta"
    :disabled="disabled"
    @update:model-value="handleUpdate"
    @change="handleChange"
  />

  <!-- CUSTOM：优先使用 resource-picker-registry 注册组件（旧契约 v-model + resource-type） -->
  <component
    :is="registryPicker"
    v-else-if="widgetType === 'CUSTOM' && registryPicker"
    :model-value="modelValue"
    :resource-type="meta.type"
    :disabled="disabled"
    @update:model-value="handleUpdate"
  />

  <!-- TRANSFER / CUSTOM 无注册 / 未知类型：回落远程多选（不白屏） -->
  <RemoteMultiSelect
    v-else
    :model-value="modelValue"
    :meta="meta"
    :disabled="disabled"
    :page-fetcher="pageFetcher"
    @update:model-value="handleUpdate"
    @change="handleChange"
  />
</template>
