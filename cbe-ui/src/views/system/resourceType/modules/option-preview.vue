<script lang="ts" setup>
import type { ResourceTypeMetaVO } from '@/api/system/permission'
import type { ResourceTypeSaveReqVO } from '@/api/system/resourceType'

import type { OptionPageFetcher } from '../../role/components/resource-widgets/widget-utils'

import { previewResourceTypeOptions } from '@/api/system/resourceType'
import CheckboxGridSelect from '../../role/components/resource-widgets/CheckboxGridSelect.vue'
import WidgetRenderer from '../../role/components/resource-widgets/WidgetRenderer.vue'

defineOptions({ name: 'ResourceTypeOptionPreview' })

const props = defineProps<{
  /** 父表单的实时配置（未保存） */
  config: ResourceTypeSaveReqVO
}>()

/** 预览端点仅支持 keyword 通道，用单一关键字字段承接网格查询区 */
const PREVIEW_KEYWORD_FIELD = '__preview_keyword__'

const previewKey = ref(0)
const selected = ref<number[]>([])

/** 未保存配置 -> 预览元数据 */
const previewMeta = computed<ResourceTypeMetaVO>(() => ({
  type: props.config.code || 'PREVIEW',
  code: props.config.code,
  name: props.config.name || '未命名类型',
  status: props.config.status ?? 0,
  sort: props.config.sort,
  sourceType: props.config.sourceType,
  widgetType: props.config.widgetType || 'CHECKBOX',
  widgetProps: props.config.widgetProps ?? {},
  queryFields: [
    {
      field: PREVIEW_KEYWORD_FIELD,
      label: '关键字',
      component: 'INPUT',
      operator: 'LIKE',
      placeholder: '按配置的搜索列 OR 模糊匹配（预览通道）'
    }
  ],
  supportAll: props.config.supportAll,
  supportSelf: props.config.supportSelf,
  supportCustom: props.config.supportCustom
}))

/** 将 Widget 的分页请求转换为 preview-options 请求体（完整未保存配置 + 分页/关键字） */
const previewFetcher: OptionPageFetcher = async (req) => {
  const keywordCondition = req.conditions?.find(
    (condition) => condition.field === PREVIEW_KEYWORD_FIELD
  )
  return await previewResourceTypeOptions({
    ...props.config,
    code: props.config.code || 'PREVIEW',
    name: props.config.name || '未命名类型',
    status: props.config.status ?? 0,
    sourceType: props.config.sourceType ?? 1,
    widgetType: props.config.widgetType || 'CHECKBOX',
    pageNo: req.pageNo ?? 1,
    pageSize: req.pageSize ?? 20,
    keyword:
      req.keyword ||
      (keywordCondition?.value !== undefined && keywordCondition?.value !== ''
        ? String(keywordCondition.value)
        : undefined)
  })
}

/** TREE_SELECT / TRANSFER / CUSTOM 的未保存预览：平铺分页列表兜底 */
const flatFallback = computed(
  () => !['CHECKBOX', 'SELECT'].includes(props.config.widgetType || 'CHECKBOX')
)

function refresh() {
  selected.value = []
  previewKey.value += 1
}

defineExpose({ refresh })
</script>

<template>
  <div class="option-preview">
    <div class="preview-header">
      <span class="preview-title">
        <Icon class="mr-4px" icon="ep:view" />
        选项预览（使用当前未保存配置实时查询，不落库）
      </span>
      <ElButton size="small" @click="refresh">
        <Icon class="mr-4px" icon="ep:refresh-right" />
        应用并刷新预览
      </ElButton>
    </div>

    <ElAlert
      v-if="flatFallback"
      class="mb-8px"
      type="info"
      :closable="false"
      title="树选择 / 穿梭框 / 自定义组件在未保存状态下以分页平铺列表预览；保存后可在角色授权面板查看对应形态。"
    />

    <div class="preview-body">
      <WidgetRenderer
        v-if="!flatFallback"
        :key="`widget-${previewKey}`"
        v-model="selected"
        :meta="previewMeta"
        :page-fetcher="previewFetcher"
        simple
      />
      <CheckboxGridSelect
        v-else
        :key="`flat-${previewKey}`"
        v-model="selected"
        :meta="previewMeta"
        :page-fetcher="previewFetcher"
        simple
      />
    </div>
  </div>
</template>

<style lang="scss" scoped>
.option-preview {
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
}

.preview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}

.preview-title {
  display: inline-flex;
  align-items: center;
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.preview-body {
  max-height: 420px;
  padding-right: 4px;
  overflow-y: auto;
}
</style>
