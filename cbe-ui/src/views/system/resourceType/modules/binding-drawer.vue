<script lang="ts" setup>
import type {
  ResourceTableBindingRespVO,
  TableColumnRespVO
} from '@/api/system/resourceType'

import {
  createBinding,
  deleteBinding,
  getBindingList,
  getTableColumns,
  scanTableBindings
} from '@/api/system/resourceType'

defineOptions({ name: 'SystemResourceTypeBindingDrawer' })

const message = useMessage()

const visible = ref(false)
const loading = ref(false)
const resourceType = ref('')
const defaultColumn = ref('')

const bindings = ref<ResourceTableBindingRespVO[]>([])

// 手动新增
const manualForm = reactive({
  tableName: '',
  columnName: '',
  matchType: 1,
  enabled: true
})
const manualSaving = ref(false)
const manualColumns = ref<TableColumnRespVO[]>([])
const manualColumnsLoading = ref(false)

// 扫描
const scanColumn = ref('')
const scanPrefix = ref('')
const scanning = ref(false)
const scanResults = ref<TableColumnRespVO[]>([])
const selectedScanRows = ref<TableColumnRespVO[]>([])
const batchSaving = ref(false)

const MATCH_TYPE_MAP: Record<number, { label: string; type: 'primary' | 'warning' }> = {
  1: { label: '归属列 IN', type: 'primary' },
  2: { label: '归属人列 SELF', type: 'warning' }
}

async function open(type: string, defaultCol?: string) {
  visible.value = true
  resourceType.value = type
  defaultColumn.value = defaultCol || ''
  scanColumn.value = defaultCol || ''
  resetManualForm()
  scanResults.value = []
  selectedScanRows.value = []
  scanPrefix.value = ''
  await loadBindings()
}

defineExpose({ open })

async function loadBindings() {
  loading.value = true
  try {
    bindings.value = await getBindingList(resourceType.value)
  } finally {
    loading.value = false
  }
}

function resetManualForm() {
  manualForm.tableName = ''
  manualForm.columnName = ''
  manualForm.matchType = 1
  manualForm.enabled = true
  manualColumns.value = []
}

async function loadManualColumns() {
  const tableName = manualForm.tableName.trim()
  if (!tableName) {
    message.warning('请先输入业务表名')
    return
  }
  manualColumnsLoading.value = true
  try {
    manualColumns.value = await getTableColumns(tableName)
  } finally {
    manualColumnsLoading.value = false
  }
}

async function submitManual() {
  if (!manualForm.tableName.trim() || !manualForm.columnName.trim()) {
    message.warning('业务表名与归属列名不能为空')
    return
  }
  manualSaving.value = true
  try {
    await createBinding({
      resourceType: resourceType.value,
      tableName: manualForm.tableName.trim(),
      columnName: manualForm.columnName.trim(),
      matchType: manualForm.matchType,
      enabled: manualForm.enabled
    })
    message.success('绑定新增成功')
    resetManualForm()
    await loadBindings()
  } finally {
    manualSaving.value = false
  }
}

async function handleScan() {
  if (!scanColumn.value.trim()) {
    message.warning('请输入要扫描的归属列名，如 product_id')
    return
  }
  scanning.value = true
  try {
    scanResults.value = await scanTableBindings({
      columnName: scanColumn.value.trim(),
      tablePrefix: scanPrefix.value.trim() || undefined
    })
    selectedScanRows.value = []
    if (scanResults.value.length === 0) {
      message.info('未扫描到包含该列的业务表')
    } else {
      message.success(`扫描到 ${scanResults.value.length} 张候选表，请勾选后批量生成绑定`)
    }
  } finally {
    scanning.value = false
  }
}

function handleScanSelectionChange(rows: TableColumnRespVO[]) {
  selectedScanRows.value = rows
}

async function submitScanBindings() {
  if (selectedScanRows.value.length === 0) {
    message.warning('请先勾选需要生成绑定的业务表')
    return
  }
  batchSaving.value = true
  const results = await Promise.allSettled(
    selectedScanRows.value.map((row) =>
      createBinding({
        resourceType: resourceType.value,
        tableName: row.tableName || '',
        columnName: row.columnName,
        matchType: 1,
        enabled: true
      })
    )
  )
  const fulfilled = results.filter((item) => item.status === 'fulfilled').length
  const rejected = results.length - fulfilled
  batchSaving.value = false
  if (rejected === 0) {
    message.success(`批量绑定成功，共 ${fulfilled} 条`)
  } else {
    message.warning(`完成 ${fulfilled} 条，失败 ${rejected} 条（可能已存在重复绑定，错误详情见全局提示）`)
  }
  scanResults.value = []
  selectedScanRows.value = []
  await loadBindings()
}

async function handleDelete(row: ResourceTableBindingRespVO) {
  try {
    await message.delConfirm(
      `确认删除绑定「${row.tableName}.${row.columnName}」？删除后该业务表不再按此资源类型追加 SQL 过滤条件。`
    )
  } catch {
    return
  }
  await deleteBinding(row.id)
  message.success('删除成功')
  await loadBindings()
}
</script>

<template>
  <ElDrawer
    v-model="visible"
    :title="`业务表绑定 - ${resourceType}`"
    size="760px"
    destroy-on-close
  >
    <div v-loading="loading" class="binding-drawer">
      <ElAlert
        class="mb-12px"
        type="info"
        :closable="false"
        show-icon
        title="绑定业务表后，访问该表的列表 / 详情 SQL 会按角色授权自动追加资源过滤条件；不绑定业务表时，该 Tab 仅用于授权记录与前端范围，不会过滤任何业务 SQL。"
      />

      <!-- 已有绑定列表 -->
      <div class="section-title">已配置绑定（{{ bindings.length }}）</div>
      <ElTable :data="bindings" border size="small" class="mb-16px">
        <ElTableColumn label="业务表" prop="tableName" min-width="160" />
        <ElTableColumn label="归属列" prop="columnName" min-width="130" />
        <ElTableColumn label="匹配类型" width="140" align="center">
          <template #default="scope">
            <ElTag :type="MATCH_TYPE_MAP[scope.row.matchType]?.type ?? 'info'" size="small">
              {{ MATCH_TYPE_MAP[scope.row.matchType]?.label ?? scope.row.matchType }}
            </ElTag>
          </template>
        </ElTableColumn>
        <ElTableColumn label="启用" width="80" align="center">
          <template #default="scope">
            <ElTag :type="scope.row.enabled === false ? 'info' : 'success'" size="small">
              {{ scope.row.enabled === false ? '停用' : '启用' }}
            </ElTag>
          </template>
        </ElTableColumn>
        <ElTableColumn label="操作" width="80" align="center">
          <template #default="scope">
            <ElButton link type="danger" @click="handleDelete(scope.row)">删除</ElButton>
          </template>
        </ElTableColumn>
      </ElTable>

      <!-- 扫描业务表 -->
      <div class="section-title">扫描业务表（按归属列反查含该列的表）</div>
      <ElForm :inline="true" class="scan-form">
        <ElFormItem label="归属列名">
          <ElInput
            v-model="scanColumn"
            class="!w-180px"
            placeholder="如 product_id"
          />
        </ElFormItem>
        <ElFormItem label="表前缀">
          <ElInput
            v-model="scanPrefix"
            class="!w-150px"
            placeholder="可选，如 pod_"
          />
        </ElFormItem>
        <ElFormItem>
          <ElButton type="primary" :loading="scanning" @click="handleScan">
            <Icon class="mr-4px" icon="ep:search" />
            扫描
          </ElButton>
          <ElButton
            type="success"
            plain
            :disabled="selectedScanRows.length === 0"
            :loading="batchSaving"
            @click="submitScanBindings"
          >
            批量绑定选中（{{ selectedScanRows.length }}）
          </ElButton>
        </ElFormItem>
      </ElForm>

      <ElTable
        v-if="scanResults.length > 0"
        :data="scanResults"
        border
        size="small"
        max-height="280"
        class="mb-16px"
        @selection-change="handleScanSelectionChange"
      >
        <ElTableColumn type="selection" width="46" />
        <ElTableColumn label="表名" prop="tableName" min-width="170" />
        <ElTableColumn label="列名" prop="columnName" min-width="130" />
        <ElTableColumn label="表注释" prop="tableComment" min-width="160" />
        <ElTableColumn label="列注释" prop="columnComment" min-width="140" />
      </ElTable>

      <ElDivider />

      <!-- 手动新增 -->
      <div class="section-title">手动新增绑定</div>
      <ElForm label-width="92px">
        <ElFormItem label="业务表名">
          <ElInput
            v-model="manualForm.tableName"
            class="!w-260px"
            placeholder="如 pod_order_item"
            @blur="loadManualColumns"
          />
          <ElButton class="ml-8px" :loading="manualColumnsLoading" @click="loadManualColumns">
            读取列
          </ElButton>
        </ElFormItem>
        <ElFormItem label="归属列名">
          <ElSelect
            v-model="manualForm.columnName"
            class="!w-260px"
            filterable
            allow-create
            default-first-option
            placeholder="如 product_id"
          >
            <ElOption
              v-for="col in manualColumns"
              :key="col.columnName"
              :label="col.columnComment ? `${col.columnName}（${col.columnComment}）` : col.columnName"
              :value="col.columnName"
            />
          </ElSelect>
        </ElFormItem>
        <ElFormItem label="匹配类型">
          <ElRadioGroup v-model="manualForm.matchType">
            <ElRadio :value="1">归属列（IN 资源 ID）</ElRadio>
            <ElRadio :value="2">归属人列（SELF 本人）</ElRadio>
          </ElRadioGroup>
        </ElFormItem>
        <ElFormItem label="是否启用">
          <ElSwitch v-model="manualForm.enabled" />
        </ElFormItem>
        <ElFormItem>
          <ElButton type="primary" :loading="manualSaving" @click="submitManual">
            新增绑定
          </ElButton>
        </ElFormItem>
      </ElForm>
    </div>
  </ElDrawer>
</template>

<style lang="scss" scoped>
.binding-drawer {
  padding: 0 4px;
}

.section-title {
  margin-bottom: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.scan-form {
  margin-bottom: 8px;

  :deep(.el-form-item) {
    margin-bottom: 8px;
  }
}
</style>
