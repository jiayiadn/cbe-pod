<script lang="ts" setup>
import type { FormInstance, FormRules } from 'element-plus'

import type { ResourceQueryField } from '@/api/system/permission'
import type {
  ResourceTypeSaveReqVO,
  TableColumnRespVO
} from '@/api/system/resourceType'

import {
  createResourceType,
  getResourceType,
  getTableColumns,
  updateResourceType
} from '@/api/system/resourceType'
import { useUserStore } from '@/store/modules/user'

import OptionPreview from './option-preview.vue'

defineOptions({ name: 'SystemResourceTypeForm' })

const emit = defineEmits<{ success: [] }>()

const message = useMessage()
const userStore = useUserStore()
/** whereSql 仅超管可编辑（与后端保存校验一致） */
const canEditWhereSql = computed(() => userStore.roles.includes('super_admin'))

const dialogVisible = ref(false)
const formLoading = ref(false)
const saving = ref(false)
const activeTab = ref('base')
const formRef = ref<FormInstance>()
const previewRef = ref<InstanceType<typeof OptionPreview>>()

const WIDGET_TYPE_OPTIONS = [
  { label: '复选框分栏 CHECKBOX', value: 'CHECKBOX' },
  { label: '远程多选 SELECT', value: 'SELECT' },
  { label: '树选择 TREE_SELECT', value: 'TREE_SELECT' },
  { label: '穿梭框 TRANSFER', value: 'TRANSFER' },
  { label: '自定义 CUSTOM', value: 'CUSTOM' }
]
const SOURCE_TYPE_OPTIONS = [
  { label: '动态表 TABLE（JDBC 安全查询）', value: 1 },
  { label: 'HTTP 接口 API', value: 2 },
  { label: 'Bean（SPI 路由）', value: 3 }
]
const COMPONENT_OPTIONS = ['INPUT', 'SELECT', 'DATE']
const OPERATOR_OPTIONS = ['LIKE', 'EQ', 'IN']

function defaultWidgetProps(): Record<string, any> {
  return {
    columns: 3,
    pageSize: 30,
    showSelectAll: true,
    showInvert: true,
    crossPageSelect: true,
    selectAllLimit: 5000,
    allLoadThreshold: 200,
    treeCheckStrictly: true,
    placeholder: ''
  }
}

function defaultForm(): ResourceTypeSaveReqVO {
  return {
    id: undefined,
    code: '',
    name: '',
    status: 0,
    sort: 100,
    remark: '',
    sourceType: 1,
    resourceTable: '',
    valueColumn: 'id',
    labelColumn: 'name',
    labelTemplate: '',
    secondaryColumn: '',
    searchColumns: '',
    enabledColumn: '',
    enabledValue: '0',
    whereSql: '',
    widgetType: 'CHECKBOX',
    supportAll: false,
    supportSelf: false,
    supportCustom: true,
    defaultColumn: '',
    parentCode: '',
    parentColumn: '',
    treeEnabled: false,
    optionApi: '',
    dataScopeFilter: false,
    cacheTtlSeconds: 60
  }
}

const formData = reactive<ResourceTypeSaveReqVO>(defaultForm())
const widgetProps = reactive<Record<string, any>>(defaultWidgetProps())
const treeConfig = reactive<Record<string, any>>({})
const queryFields = ref<ResourceQueryField[]>([])

const widgetPropsJson = ref('')
const jsonError = ref('')
const jsonPlaceholder = '{ "columns": 3, "pageSize": 30 }'

const formRules = reactive<FormRules>({
  code: [
    { required: true, message: '编码不能为空', trigger: 'blur' },
    {
      pattern: /^[A-Z][A-Z0-9_]{1,63}$/,
      message: '大写字母开头，仅含大写字母/数字/下划线，长度 2~64',
      trigger: 'blur'
    }
  ],
  name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
  status: [{ required: true, message: '状态不能为空', trigger: 'change' }],
  sourceType: [{ required: true, message: '选项来源不能为空', trigger: 'change' }],
  widgetType: [{ required: true, message: '展示组件不能为空', trigger: 'change' }]
})

const isEdit = computed(() => !!formData.id)

// ==================== 表结构读取 ====================
const tableColumns = ref<TableColumnRespVO[]>([])
const columnsLoading = ref(false)
const columnOptions = computed(() =>
  tableColumns.value.map((column) => ({
    label: column.columnComment
      ? `${column.columnName}（${column.columnComment}）`
      : column.columnName,
    value: column.columnName
  }))
)
const hasTenantColumn = computed(() =>
  tableColumns.value.some((column) => column.columnName === 'tenant_id')
)
const hasDeletedColumn = computed(() =>
  tableColumns.value.some((column) => column.columnName === 'deleted')
)
const hasStatusColumn = computed(() =>
  tableColumns.value.some((column) => column.columnName === 'status')
)

async function handleLoadColumns() {
  const tableName = (formData.resourceTable || '').trim()
  if (!tableName) {
    message.warning('请先输入来源表名')
    return
  }
  columnsLoading.value = true
  try {
    tableColumns.value = await getTableColumns(tableName)
    const pk = tableColumns.value.find((column) => column.primaryKey)
    if (pk && !formData.valueColumn) {
      formData.valueColumn = pk.columnName
    }
    message.success(`读取到 ${tableColumns.value.length} 个列`)
  } finally {
    columnsLoading.value = false
  }
}

/** 搜索列多选 <-> 逗号分隔字符串 */
const searchColumnsArr = computed<string[]>({
  get() {
    return (formData.searchColumns || '')
      .split(',')
      .map((item) => item.trim())
      .filter(Boolean)
  },
  set(value: string[]) {
    formData.searchColumns = value.join(',')
  }
})

// ==================== queryFields 行编辑 ====================
function addQueryField() {
  queryFields.value.push({
    field: '',
    label: '',
    component: 'INPUT',
    operator: 'LIKE',
    placeholder: ''
  })
}

function removeQueryField(index: number) {
  queryFields.value.splice(index, 1)
}

// ==================== widgetProps JSON 高级编辑 ====================
function syncJsonFromProps() {
  widgetPropsJson.value = JSON.stringify({ ...widgetProps }, null, 2)
  jsonError.value = ''
}

function applyJson() {
  try {
    const parsed = JSON.parse(widgetPropsJson.value)
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      throw new Error('widgetProps 必须是 JSON 对象')
    }
    Object.keys(widgetProps).forEach((key) => delete widgetProps[key])
    Object.assign(widgetProps, parsed)
    widgetPropsJson.value = JSON.stringify({ ...widgetProps }, null, 2)
    jsonError.value = ''
    message.success('JSON 配置已应用')
  } catch (error) {
    jsonError.value = `JSON 解析失败：${error instanceof Error ? error.message : String(error)}`
  }
}

// ==================== 打开 / 回显 ====================
function resetAll() {
  Object.assign(formData, defaultForm())
  Object.keys(widgetProps).forEach((key) => delete widgetProps[key])
  Object.assign(widgetProps, defaultWidgetProps())
  Object.keys(treeConfig).forEach((key) => delete treeConfig[key])
  queryFields.value = []
  tableColumns.value = []
  widgetPropsJson.value = JSON.stringify(defaultWidgetProps(), null, 2)
  jsonError.value = ''
  activeTab.value = 'base'
  formRef.value?.clearValidate()
}

async function open(id?: number) {
  dialogVisible.value = true
  resetAll()
  if (id) {
    formLoading.value = true
    try {
      const data = await getResourceType(id)
      Object.assign(formData, defaultForm(), data)
      queryFields.value = Array.isArray(data.queryFields)
        ? data.queryFields.map((field) => ({ ...field, options: field.options ? [...field.options] : undefined }))
        : []
      Object.assign(widgetProps, defaultWidgetProps(), data.widgetProps ?? {})
      Object.assign(treeConfig, data.treeConfig ?? {})
      widgetPropsJson.value = JSON.stringify({ ...widgetProps }, null, 2)
      if (formData.resourceTable) {
        try {
          tableColumns.value = await getTableColumns(formData.resourceTable)
        } catch {
          // 表结构读取失败不阻塞编辑，用户可手动调整表名后重试
          tableColumns.value = []
        }
      }
    } finally {
      formLoading.value = false
    }
  }
}

/** 列表「预览选项」：打开编辑弹窗并切到展示方式 Tab 刷新预览 */
async function openPreview(id: number) {
  await open(id)
  activeTab.value = 'widget'
  await nextTick()
  previewRef.value?.refresh()
}

defineExpose({ open, openPreview })

// ==================== 保存 ====================
async function submitForm() {
  const valid = await formRef.value?.validate(() => undefined)
  if (!valid) {
    activeTab.value = 'base'
    return
  }
  if (!formData.supportCustom && !formData.supportAll && !formData.supportSelf) {
    message.warning('授权方式至少保留一种（指定资源 / 全部资源 / 仅本人）')
    activeTab.value = 'grant'
    return
  }
  for (let i = 0; i < queryFields.value.length; i++) {
    const field = queryFields.value[i]
    if (!field.field?.trim() || !field.label?.trim()) {
      message.warning(`查询字段第 ${i + 1} 行的「字段名」和「标签」必填`)
      activeTab.value = 'source'
      return
    }
  }

  const payload: ResourceTypeSaveReqVO = {
    ...formData,
    code: formData.code.trim(),
    name: formData.name.trim(),
    widgetProps: { ...widgetProps },
    treeConfig: formData.treeEnabled ? { ...treeConfig } : undefined,
    queryFields: queryFields.value.map((field) => ({ ...field }))
  }

  saving.value = true
  try {
    if (formData.id) {
      await updateResourceType(payload)
      message.success('修改成功')
    } else {
      await createResourceType(payload)
      message.success('新增成功')
    }
    dialogVisible.value = false
    emit('success')
  } finally {
    saving.value = false
  }
}

/** 传给内嵌预览的实时配置 */
const previewConfig = computed<ResourceTypeSaveReqVO>(() => ({
  ...formData,
  widgetProps: { ...widgetProps },
  treeConfig: { ...treeConfig },
  queryFields: queryFields.value
}))
</script>

<template>
  <Dialog
    v-model="dialogVisible"
    :title="isEdit ? '编辑资源类型' : '新增资源类型'"
    width="980px"
    top="4vh"
  >
    <div v-loading="formLoading" class="resource-type-form-body">
      <ElForm ref="formRef" :model="formData" :rules="formRules" label-width="118px">
        <ElTabs v-model="activeTab">
          <!-- 1. 基本信息 -->
          <ElTabPane label="基本信息" name="base">
            <ElFormItem label="维度编码" prop="code">
              <ElInput
                v-model="formData.code"
                class="!w-320px"
                :disabled="isEdit"
                placeholder="大写字母开头，如 WAREHOUSE；保存后不可修改"
              />
            </ElFormItem>
            <ElFormItem label="维度名称" prop="name">
              <ElInput v-model="formData.name" class="!w-320px" placeholder="如 仓库" />
            </ElFormItem>
            <ElFormItem label="显示顺序" prop="sort">
              <ElInputNumber v-model="formData.sort" :min="0" :max="9999" />
            </ElFormItem>
            <ElFormItem label="状态" prop="status">
              <ElRadioGroup v-model="formData.status">
                <ElRadio :value="0">启用</ElRadio>
                <ElRadio :value="1">停用</ElRadio>
              </ElRadioGroup>
            </ElFormItem>
            <ElFormItem label="备注 / 口径">
              <ElInput
                v-model="formData.remark"
                type="textarea"
                :rows="3"
                maxlength="500"
                show-word-limit
                placeholder="说明该维度的业务口径、CUSTOM 快照语义等"
              />
            </ElFormItem>
          </ElTabPane>

          <!-- 2. 选项来源 -->
          <ElTabPane label="选项来源" name="source">
            <ElFormItem label="来源类型" prop="sourceType">
              <ElRadioGroup v-model="formData.sourceType">
                <ElRadio v-for="opt in SOURCE_TYPE_OPTIONS" :key="opt.value" :value="opt.value">
                  {{ opt.label }}
                </ElRadio>
              </ElRadioGroup>
            </ElFormItem>

            <!-- TABLE 动态表 -->
            <template v-if="formData.sourceType === 1">
              <ElFormItem label="来源表名">
                <ElInput
                  v-model="formData.resourceTable"
                  class="!w-320px"
                  placeholder="如 pod_product（system_ / infra_ 前缀禁止）"
                />
                <ElButton
                  class="ml-8px"
                  :loading="columnsLoading"
                  @click="handleLoadColumns"
                >
                  <Icon class="mr-4px" icon="ep:grid" />
                  读取表结构
                </ElButton>
              </ElFormItem>

              <ElFormItem v-if="tableColumns.length > 0" label="列探测">
                <div class="detect-tips">
                  <ElTag :type="hasTenantColumn ? 'success' : 'info'" size="small">
                    tenant_id {{ hasTenantColumn ? '存在，自动追加租户条件' : '不存在' }}
                  </ElTag>
                  <ElTag :type="hasDeletedColumn ? 'success' : 'info'" size="small">
                    deleted {{ hasDeletedColumn ? '存在，自动过滤已删除' : '不存在' }}
                  </ElTag>
                  <ElTag :type="hasStatusColumn ? 'warning' : 'info'" size="small">
                    status {{ hasStatusColumn ? '存在，可配置启用列过滤' : '不存在' }}
                  </ElTag>
                </div>
              </ElFormItem>

              <ElFormItem label="值列">
                <ElSelect
                  v-model="formData.valueColumn"
                  class="!w-260px"
                  filterable
                  allow-create
                  default-first-option
                  placeholder="资源 ID 列，通常为 id"
                >
                  <ElOption
                    v-for="col in columnOptions"
                    :key="col.value"
                    :label="col.label"
                    :value="col.value"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="主展示列">
                <ElSelect
                  v-model="formData.labelColumn"
                  class="!w-260px"
                  filterable
                  allow-create
                  default-first-option
                >
                  <ElOption
                    v-for="col in columnOptions"
                    :key="col.value"
                    :label="col.label"
                    :value="col.value"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="副标题列">
                <ElSelect
                  v-model="formData.secondaryColumn"
                  class="!w-260px"
                  clearable
                  filterable
                  allow-create
                  default-first-option
                >
                  <ElOption
                    v-for="col in columnOptions"
                    :key="col.value"
                    :label="col.label"
                    :value="col.value"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="搜索列">
                <ElSelect
                  v-model="searchColumnsArr"
                  class="!w-420px"
                  multiple
                  filterable
                  allow-create
                  default-first-option
                  collapse-tags
                  collapse-tags-tooltip
                  placeholder="关键字搜索覆盖的列，可多选"
                >
                  <ElOption
                    v-for="col in columnOptions"
                    :key="col.value"
                    :label="col.label"
                    :value="col.value"
                  />
                </ElSelect>
              </ElFormItem>
              <ElFormItem label="启用状态列">
                <ElSelect
                  v-model="formData.enabledColumn"
                  class="!w-200px"
                  clearable
                  filterable
                  allow-create
                  default-first-option
                  placeholder="如 status"
                >
                  <ElOption
                    v-for="col in columnOptions"
                    :key="col.value"
                    :label="col.label"
                    :value="col.value"
                  />
                </ElSelect>
                <ElInput
                  v-model="formData.enabledValue"
                  class="!w-140px ml-8px"
                  placeholder="启用值，如 0"
                />
              </ElFormItem>
              <ElFormItem label="展示模板">
                <ElInput
                  v-model="formData.labelTemplate"
                  class="!w-420px"
                  placeholder="如 {name}（{product_no}），留空则使用主展示列"
                />
              </ElFormItem>

              <ElFormItem label="查询字段">
                <div class="query-fields-editor">
                  <ElTable :data="queryFields" border size="small">
                    <ElTableColumn label="字段名" min-width="130">
                      <template #default="scope">
                        <ElInput v-model="scope.row.field" placeholder="驼峰，如 productNo" />
                      </template>
                    </ElTableColumn>
                    <ElTableColumn label="标签" min-width="110">
                      <template #default="scope">
                        <ElInput v-model="scope.row.label" placeholder="如 产品编号" />
                      </template>
                    </ElTableColumn>
                    <ElTableColumn label="组件" width="110">
                      <template #default="scope">
                        <ElSelect v-model="scope.row.component">
                          <ElOption
                            v-for="item in COMPONENT_OPTIONS"
                            :key="item"
                            :label="item"
                            :value="item"
                          />
                        </ElSelect>
                      </template>
                    </ElTableColumn>
                    <ElTableColumn label="操作符" width="100">
                      <template #default="scope">
                        <ElSelect v-model="scope.row.operator">
                          <ElOption
                            v-for="item in OPERATOR_OPTIONS"
                            :key="item"
                            :label="item"
                            :value="item"
                          />
                        </ElSelect>
                      </template>
                    </ElTableColumn>
                    <ElTableColumn label="占位提示" min-width="150">
                      <template #default="scope">
                        <ElInput v-model="scope.row.placeholder" placeholder="请输入..." />
                      </template>
                    </ElTableColumn>
                    <ElTableColumn label="操作" width="70" align="center">
                      <template #default="scope">
                        <ElButton link type="danger" @click="removeQueryField(scope.$index)">
                          删除
                        </ElButton>
                      </template>
                    </ElTableColumn>
                  </ElTable>
                  <ElButton class="mt-8px" size="small" @click="addQueryField">
                    <Icon class="mr-4px" icon="ep:plus" />
                    新增查询字段
                  </ElButton>
                </div>
              </ElFormItem>

              <ElFormItem v-if="canEditWhereSql" label="固定过滤 SQL">
                <ElInput
                  v-model="formData.whereSql"
                  type="textarea"
                  :rows="2"
                  placeholder="可选，受限片段，如 status = 0；仅超管可编辑，后端执行黑名单与列校验"
                />
              </ElFormItem>
              <ElFormItem v-else label="固定过滤 SQL">
                <ElText type="info" size="small">仅超级管理员可编辑该片段</ElText>
              </ElFormItem>
            </template>

            <!-- API / BEAN -->
            <template v-else>
              <ElFormItem :label="formData.sourceType === 2 ? '选项接口路径' : 'Bean 名称'">
                <ElInput
                  v-model="formData.optionApi"
                  class="!w-420px"
                  :placeholder="
                    formData.sourceType === 2 ? '如 /pod/api/xxx/options（本期 API 来源为预留占位）' : '如 productResourceOptionProvider'
                  "
                />
              </ElFormItem>
              <ElFormItem label="按调用人范围裁剪">
                <ElSwitch v-model="formData.dataScopeFilter" />
                <span class="form-tip ml-8px">开启后非超管调用选项接口时按其 CUSTOM 范围过滤</span>
              </ElFormItem>
            </template>
          </ElTabPane>

          <!-- 3. 展示方式 + 预览 -->
          <ElTabPane label="展示方式" name="widget">
            <ElFormItem label="展示组件" prop="widgetType">
              <ElRadioGroup v-model="formData.widgetType">
                <ElRadio
                  v-for="opt in WIDGET_TYPE_OPTIONS"
                  :key="opt.value"
                  :value="opt.value"
                  class="widget-radio"
                >
                  {{ opt.label }}
                </ElRadio>
              </ElRadioGroup>
            </ElFormItem>

            <ElFormItem label="列数（CHECKBOX）">
              <ElInputNumber v-model="widgetProps.columns" :min="1" :max="6" />
            </ElFormItem>
            <ElFormItem label="每页条数">
              <ElInputNumber v-model="widgetProps.pageSize" :min="10" :max="200" :step="10" />
            </ElFormItem>
            <ElFormItem label="全选上限">
              <ElInputNumber v-model="widgetProps.selectAllLimit" :min="100" :max="5000" :step="100" />
              <span class="form-tip ml-8px">「全选全部匹配」允许固化的最大 ID 数，后端同步强制</span>
            </ElFormItem>
            <ElFormItem label="一次加载阈值">
              <ElInputNumber v-model="widgetProps.allLoadThreshold" :min="0" :max="5000" :step="50" />
            </ElFormItem>
            <ElFormItem label="树父子联动">
              <ElSwitch v-model="widgetProps.treeCheckStrictly" />
              <span class="form-tip ml-8px">
                开启为 check-strictly（默认，父子不联动）；关闭后联动勾选并同时提交父子 ID
              </span>
            </ElFormItem>
            <ElFormItem label="工具条开关">
              <ElCheckbox v-model="widgetProps.showSelectAll">全选能力</ElCheckbox>
              <ElCheckbox v-model="widgetProps.showInvert">反选能力</ElCheckbox>
              <ElCheckbox v-model="widgetProps.crossPageSelect">跨页保留选择</ElCheckbox>
            </ElFormItem>
            <ElFormItem label="占位提示">
              <ElInput v-model="widgetProps.placeholder" class="!w-360px" placeholder="组件 placeholder（可选）" />
            </ElFormItem>

            <ElFormItem label="JSON 高级编辑">
              <ElCollapse class="w-full">
                <ElCollapseItem name="json" title="直接编辑 widgetProps JSON（应用后覆盖上方表单）">
                  <ElInput
                    v-model="widgetPropsJson"
                    type="textarea"
                    :rows="8"
                    class="json-editor"
                    :placeholder="jsonPlaceholder"
                  />
                  <div v-if="jsonError" class="json-error">{{ jsonError }}</div>
                  <ElButton class="mt-8px" size="small" type="primary" @click="applyJson">
                    应用 JSON
                  </ElButton>
                  <ElButton class="mt-8px ml-8px" size="small" @click="syncJsonFromProps">
                    从表单重置
                  </ElButton>
                </ElCollapseItem>
              </ElCollapse>
            </ElFormItem>

            <ElFormItem label="选项预览" class="preview-form-item">
              <OptionPreview ref="previewRef" :config="previewConfig" class="w-full" />
            </ElFormItem>
          </ElTabPane>

          <!-- 4. 授权方式 / 级联与树 / 其它 -->
          <ElTabPane label="授权与级联" name="grant">
            <ElFormItem label="授权方式">
              <ElCheckbox v-model="formData.supportCustom">指定资源（CUSTOM）</ElCheckbox>
              <ElCheckbox v-model="formData.supportAll">全部资源（ALL）</ElCheckbox>
              <ElCheckbox v-model="formData.supportSelf">仅本人（SELF）</ElCheckbox>
            </ElFormItem>
            <ElFormItem label=" ">
              <ElText type="warning" size="small">至少保留一种；开启「仅本人」需业务表配置归属人列（matchType=2）绑定。</ElText>
            </ElFormItem>

            <ElDivider content-position="left">级联与树（可选）</ElDivider>
            <ElFormItem label="上级维度编码">
              <ElInput v-model="formData.parentCode" class="!w-260px" placeholder="如 PLATFORM" />
            </ElFormItem>
            <ElFormItem label="来源表上级列">
              <ElInput v-model="formData.parentColumn" class="!w-260px" placeholder="如 platform_id" />
            </ElFormItem>
            <ElFormItem label="启用树模式">
              <ElSwitch v-model="formData.treeEnabled" />
            </ElFormItem>
            <template v-if="formData.treeEnabled">
              <ElFormItem label="树父列">
                <ElInput v-model="treeConfig.parentColumn" class="!w-260px" placeholder="如 parent_id" />
              </ElFormItem>
              <ElFormItem label="根节点值">
                <ElInput v-model="treeConfig.rootValue" class="!w-260px" placeholder="如 0（留空按后端默认）" />
              </ElFormItem>
              <ElFormItem label="树值列">
                <ElInput v-model="treeConfig.valueColumn" class="!w-260px" placeholder="如 id" />
              </ElFormItem>
              <ElFormItem label="树标签列">
                <ElInput v-model="treeConfig.labelColumn" class="!w-260px" placeholder="如 name" />
              </ElFormItem>
            </template>

            <ElDivider content-position="left">其它</ElDivider>
            <ElFormItem label="默认归属列">
              <ElInput
                v-model="formData.defaultColumn"
                class="!w-260px"
                placeholder="如 product_id，扫描业务表时作为默认列名"
              />
            </ElFormItem>
            <ElFormItem label="缓存秒数">
              <ElInputNumber v-model="formData.cacheTtlSeconds" :min="0" :max="3600" :step="10" />
              <span class="form-tip ml-8px">元数据 Guava 缓存，0 表示不缓存；写操作会主动失效</span>
            </ElFormItem>
          </ElTabPane>
        </ElTabs>
      </ElForm>
    </div>

    <template #footer>
      <ElButton :disabled="saving || formLoading" @click="dialogVisible = false">取 消</ElButton>
      <ElButton type="primary" :loading="saving" @click="submitForm">确 定</ElButton>
    </template>
  </Dialog>
</template>

<style lang="scss" scoped>
.resource-type-form-body {
  max-height: 74vh;
  padding-right: 6px;
  overflow-y: auto;
}

.detect-tips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.query-fields-editor {
  width: 100%;
}

.widget-radio {
  display: block;
  margin-bottom: 8px;
}

.json-editor {
  font-family: 'Consolas', 'Monaco', monospace;
  font-size: 12px;
}

.json-error {
  margin-top: 6px;
  font-size: 12px;
  color: var(--el-color-danger);
}

.preview-form-item {
  :deep(.el-form-item__content) {
    min-width: 0;
  }
}
</style>
