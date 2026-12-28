<!-- 业务资源权限配置中心：资源类型元数据 CRUD + 业务表绑定 + 选项预览 -->
<script lang="ts" setup>
import type { FormInstance } from 'element-plus'

import type { ResourceTypeRespVO } from '@/api/system/resourceType'

import {
  deleteResourceType,
  getBindingList,
  getResourceTypePage,
  refreshResourceTypeCache,
  updateResourceTypeStatus
} from '@/api/system/resourceType'
import { dateTimeColumnFormatter } from '@/utils/date'

import BindingDrawer from './modules/binding-drawer.vue'
import ResourceTypeForm from './modules/resource-type-form.vue'

defineOptions({ name: 'SystemResourceType' })

const message = useMessage()

const WIDGET_TYPE_OPTIONS = [
  { label: 'CHECKBOX 复选框', value: 'CHECKBOX' },
  { label: 'SELECT 多选下拉', value: 'SELECT' },
  { label: 'TREE_SELECT 树选择', value: 'TREE_SELECT' },
  { label: 'TRANSFER 穿梭框', value: 'TRANSFER' },
  { label: 'CUSTOM 自定义', value: 'CUSTOM' }
]
const WIDGET_TAG_TYPE: Record<string, 'primary' | 'success' | 'warning' | 'info' | 'danger'> = {
  CHECKBOX: 'primary',
  SELECT: 'success',
  TREE_SELECT: 'warning',
  TRANSFER: 'info',
  CUSTOM: 'danger'
}
const SOURCE_TYPE_MAP: Record<number, string> = {
  1: '动态表 TABLE',
  2: 'HTTP API',
  3: 'Bean'
}

const loading = ref(true)
const total = ref(0)
const list = ref<ResourceTypeRespVO[]>([])
/** 当前页各类型的业务表绑定数量（后端分页 VO 不含计数字段，前端并行补拉） */
const bindingCountMap = reactive<Record<string, number>>({})
const queryParams = reactive({
  pageNo: 1,
  pageSize: 10,
  keyword: '',
  widgetType: '',
  status: undefined as number | undefined
})
const queryFormRef = ref<FormInstance>()
const formRef = ref<InstanceType<typeof ResourceTypeForm>>()
const bindingDrawerRef = ref<InstanceType<typeof BindingDrawer>>()
const cacheRefreshing = ref(false)

async function loadBindingCounts(rows: ResourceTypeRespVO[]) {
  const results = await Promise.allSettled(
    rows.map((row) => getBindingList(row.code || row.type || ''))
  )
  rows.forEach((row, index) => {
    const code = row.code || row.type || ''
    const result = results[index]
    bindingCountMap[code] = result.status === 'fulfilled' ? result.value.length : 0
  })
}

async function handleRefresh() {
  loading.value = true
  try {
    const data = await getResourceTypePage(queryParams)
    list.value = data.list
    total.value = data.total
    await loadBindingCounts(data.list)
  } finally {
    loading.value = false
  }
}

async function handleQuery() {
  queryParams.pageNo = 1
  await handleRefresh()
}

async function handleReset() {
  queryFormRef.value?.resetFields()
  queryParams.keyword = ''
  queryParams.widgetType = ''
  queryParams.status = undefined
  await handleQuery()
}

function handleCreate() {
  formRef.value?.open()
}

function handleEdit(row: ResourceTypeRespVO) {
  formRef.value?.open(row.id)
}

function handlePreview(row: ResourceTypeRespVO) {
  formRef.value?.openPreview(row.id)
}

function handleBinding(row: ResourceTypeRespVO) {
  bindingDrawerRef.value?.open(row.code || row.type || '', row.defaultColumn)
}

async function handleDelete(row: ResourceTypeRespVO) {
  try {
    await message.confirm(
      `确认删除资源类型「${row.name}（${row.code}）」？若已有角色配置该类型，后端将拒绝删除并提示引用数量。`
    )
  } catch {
    return
  }
  await deleteResourceType(row.id)
  message.success('删除成功')
  await handleRefresh()
}

/** 启停 switch 二次确认；取消/失败时刷新以还原受控状态 */
async function handleStatusChange(row: ResourceTypeRespVO, enabled: boolean) {
  const newStatus = enabled ? 0 : 1
  if (newStatus === 1) {
    try {
      await message.confirm(
        `停用后角色配置页不再显示「${row.name}」Tab；已有授权与已配置的 SQL 绑定默认继续生效，不会自动放开数据。确认停用？`
      )
    } catch {
      await handleRefresh()
      return
    }
  }
  try {
    await updateResourceTypeStatus(row.id, newStatus)
    row.status = newStatus
    message.success('操作成功')
  } catch {
    await handleRefresh()
  }
}

async function handleRefreshCache() {
  cacheRefreshing.value = true
  try {
    await refreshResourceTypeCache()
    message.success('元数据缓存已刷新')
  } finally {
    cacheRefreshing.value = false
  }
}

onMounted(handleQuery)
</script>

<template>
  <!-- 搜索 -->
  <ContentWrap>
    <ElForm
      ref="queryFormRef"
      :inline="true"
      :model="queryParams"
      class="-mb-15px"
      label-width="82px"
    >
      <ElFormItem label="名称/编码" prop="keyword">
        <ElInput
          v-model="queryParams.keyword"
          class="!w-220px"
          clearable
          placeholder="维度名称或编码"
          @keyup.enter="handleQuery"
        />
      </ElFormItem>
      <ElFormItem label="组件类型" prop="widgetType">
        <ElSelect
          v-model="queryParams.widgetType"
          class="!w-200px"
          clearable
          placeholder="全部组件"
        >
          <ElOption
            v-for="opt in WIDGET_TYPE_OPTIONS"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </ElSelect>
      </ElFormItem>
      <ElFormItem label="状态" prop="status">
        <ElSelect v-model="queryParams.status" class="!w-160px" clearable placeholder="全部状态">
          <ElOption label="启用" :value="0" />
          <ElOption label="停用" :value="1" />
        </ElSelect>
      </ElFormItem>
      <ElFormItem>
        <ElButton type="primary" @click="handleQuery">
          <Icon class="mr-5px" icon="ep:search" />
          搜索
        </ElButton>
        <ElButton @click="handleReset">
          <Icon class="mr-5px" icon="ep:refresh" />
          重置
        </ElButton>
        <ElButton
          v-hasPermi="['system:resource-type:create']"
          plain
          type="primary"
          @click="handleCreate"
        >
          <Icon class="mr-5px" icon="ep:plus" />
          新增
        </ElButton>
        <ElButton
          v-hasPermi="['system:resource-type:update']"
          plain
          type="warning"
          :loading="cacheRefreshing"
          @click="handleRefreshCache"
        >
          <Icon class="mr-5px" icon="ep:refresh-right" />
          刷新缓存
        </ElButton>
      </ElFormItem>
    </ElForm>
  </ContentWrap>

  <!-- 列表 -->
  <ContentWrap>
    <ElTable v-loading="loading" :data="list">
      <ElTableColumn label="维度名称" min-width="130">
        <template #default="scope">
          <div class="name-cell">
            <span class="name-text">{{ scope.row.name }}</span>
            <span class="code-text">{{ scope.row.code }}</span>
          </div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="来源" min-width="130" align="center">
        <template #default="scope">
          {{ SOURCE_TYPE_MAP[scope.row.sourceType] ?? scope.row.sourceType }}
          <div v-if="scope.row.resourceTable" class="table-name-text">
            {{ scope.row.resourceTable }}
          </div>
        </template>
      </ElTableColumn>
      <ElTableColumn label="组件" width="130" align="center">
        <template #default="scope">
          <ElTag
            :type="WIDGET_TAG_TYPE[scope.row.widgetType] ?? 'info'"
            size="small"
            effect="light"
          >
            {{ scope.row.widgetType || '-' }}
          </ElTag>
        </template>
      </ElTableColumn>
      <ElTableColumn label="授权方式" width="150" align="center">
        <template #default="scope">
          <ElTag v-if="scope.row.supportAll" size="small" type="primary" class="mode-tag">全</ElTag>
          <ElTag v-if="scope.row.supportSelf" size="small" type="success" class="mode-tag">自</ElTag>
          <ElTag v-if="scope.row.supportCustom !== false" size="small" type="warning" class="mode-tag">指</ElTag>
          <span v-if="!scope.row.supportAll && !scope.row.supportSelf && scope.row.supportCustom === false">
            -
          </span>
        </template>
      </ElTableColumn>
      <ElTableColumn label="绑定表数" width="90" align="center">
        <template #default="scope">
          {{ bindingCountMap[scope.row.code || scope.row.type || ''] ?? 0 }}
        </template>
      </ElTableColumn>
      <ElTableColumn prop="sort" label="排序" width="70" align="center" />
      <ElTableColumn label="状态" width="90" align="center">
        <template #default="scope">
          <ElSwitch
            :model-value="scope.row.status === 0"
            v-hasPermi="['system:resource-type:update']"
            @change="(val) => handleStatusChange(scope.row, Boolean(val))"
          />
        </template>
      </ElTableColumn>
      <ElTableColumn
        prop="updateTime"
        label="更新时间"
        width="170"
        align="center"
        :formatter="dateTimeColumnFormatter"
      />
      <ElTableColumn label="操作" width="280" align="center" fixed="right">
        <template #default="scope">
          <ElButton
            v-hasPermi="['system:resource-type:update']"
            link
            type="primary"
            @click="handleEdit(scope.row)"
          >
            编辑
          </ElButton>
          <ElButton
            v-hasPermi="['system:resource-type:query']"
            link
            type="primary"
            @click="handleBinding(scope.row)"
          >
            业务表绑定
          </ElButton>
          <ElButton
            v-hasPermi="['system:resource-type:query']"
            link
            type="primary"
            @click="handlePreview(scope.row)"
          >
            预览选项
          </ElButton>
          <ElButton
            v-hasPermi="['system:resource-type:delete']"
            link
            type="danger"
            @click="handleDelete(scope.row)"
          >
            删除
          </ElButton>
        </template>
      </ElTableColumn>
    </ElTable>

    <Pagination
      v-model:limit="queryParams.pageSize"
      v-model:page="queryParams.pageNo"
      :total="total"
      @pagination="handleRefresh"
    />
  </ContentWrap>

  <!-- 新增 / 编辑 / 预览弹窗 -->
  <ResourceTypeForm ref="formRef" @success="handleRefresh" />
  <!-- 业务表绑定抽屉 -->
  <BindingDrawer ref="bindingDrawerRef" />
</template>

<style lang="scss" scoped>
.name-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  line-height: 1.4;
}

.name-text {
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.code-text {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.table-name-text {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.mode-tag {
  margin: 0 2px;
}
</style>
