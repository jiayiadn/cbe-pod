<script lang="ts" setup>
import type {
  ResourceTypeMetaVO,
  RoleResourceScopeSaveReqVO
} from '@/api/system/permission'
import type { RoleRespVO } from '@/api/system/role'

import {
  assignRoleResourceScope,
  getResourceTypeList,
  getRoleResourceScope,
  RESOURCE_SCOPE_TYPE
} from '@/api/system/permission'

import WidgetRenderer from '../components/resource-widgets/WidgetRenderer.vue'
import {
  isSameIdSet,
  normalizeOptionIds
} from '../components/resource-widgets/widget-utils'

defineOptions({ name: 'SystemRoleResourcePermissionForm' })

const emit = defineEmits<{ success: [] }>()

const message = useMessage()

const NONE = RESOURCE_SCOPE_TYPE.NONE
const ALL = RESOURCE_SCOPE_TYPE.ALL
const CUSTOM = RESOURCE_SCOPE_TYPE.CUSTOM
const SELF = RESOURCE_SCOPE_TYPE.SELF

/** 面板内每个资源类型 Tab 的编辑模型 */
interface TabModel {
  typeCode: string
  meta: ResourceTypeMetaVO
  scopeType: number
  resourceIds: number[]
}

/** 打开时快照（用于脏检查与重置） */
interface SnapshotItem {
  typeCode: string
  scopeType: number
  resourceIds: number[]
}

const visible = ref(false)
const pageLoading = ref(false)
const saving = ref(false)
const role = reactive<{
  id?: number
  name: string
  code: string
  type?: number
  status?: number
  updateTime?: string
}>({
  id: undefined,
  name: '',
  code: '',
  type: undefined,
  status: undefined,
  updateTime: undefined
})

const tabs = ref<TabModel[]>([])
const activeType = ref('')
const snapshot = ref<SnapshotItem[]>([])
/** 已挂载过 CUSTOM Widget 的 Tab（首次切到指定资源或回显为 CUSTOM 时挂载，之后 v-show 保活） */
const mountedCustom = ref<Set<string>>(new Set())
/** 各 Tab 失效 ID 数量（由 Widget 上报） */
const missingMap = reactive<Record<string, number>>({})

// 小屏（≤1280）使用 92vw，否则固定 1080px
const isCompact = ref(false)
function handleWindowResize() {
  isCompact.value = window.innerWidth <= 1280
}
onMounted(() => {
  handleWindowResize()
  window.addEventListener('resize', handleWindowResize)
})
onBeforeUnmount(() => window.removeEventListener('resize', handleWindowResize))
const dialogWidth = computed(() => (isCompact.value ? '92vw' : '1080px'))
const dialogTitle = computed(() => `资源权限配置 - ${role.name || ''}`)

/** 系统内建角色仅做提示：后端 assign 未禁止修改，保存校验以后端为准 */
const isBuiltinRole = computed(() => role.type === 1 || role.code === 'super_admin')

// ==================== 打开 / 合并模型 ====================
function cloneSnapshot(): SnapshotItem[] {
  return tabs.value.map((tab) => ({
    typeCode: tab.typeCode,
    scopeType: tab.scopeType,
    resourceIds: [...tab.resourceIds]
  }))
}

function resetState() {
  role.id = undefined
  role.name = ''
  role.code = ''
  role.type = undefined
  role.status = undefined
  role.updateTime = undefined
  tabs.value = []
  activeType.value = ''
  snapshot.value = []
  mountedCustom.value = new Set()
  Object.keys(missingMap).forEach((key) => delete missingMap[key])
}

async function open(row: RoleRespVO) {
  visible.value = true
  resetState()
  role.id = row.id
  role.name = row.name
  role.code = row.code
  role.type = row.type
  role.status = row.status
  role.updateTime = row.updateTime

  pageLoading.value = true
  try {
    const [types, scopes] = await Promise.all([
      getResourceTypeList(),
      getRoleResourceScope(row.id)
    ])
    const savedMap = new Map(scopes.map((scope) => [scope.resourceType, scope]))
    const sortedTypes = [...types].sort((a, b) => (a.sort ?? 0) - (b.sort ?? 0))
    tabs.value = sortedTypes.map((meta) => {
      const saved = savedMap.get(meta.type)
      return {
        typeCode: meta.type,
        meta,
        scopeType: saved?.scopeType ?? NONE,
        resourceIds: saved?.resourceIds ? normalizeOptionIds(saved.resourceIds) : []
      }
    })
    snapshot.value = cloneSnapshot()
    mountedCustom.value = new Set(
      tabs.value.filter((tab) => tab.scopeType === CUSTOM).map((tab) => tab.typeCode)
    )
    activeType.value = tabs.value[0]?.typeCode ?? ''
  } catch {
    // 业务错误 msg 已由 axios 全局拦截器提示；保留空面板与关闭入口
    tabs.value = []
  } finally {
    pageLoading.value = false
  }
}

defineExpose({ open })

// ==================== 脏检查 / 状态点 ====================
const dirtyMap = computed<Record<string, boolean>>(() => {
  const result: Record<string, boolean> = {}
  const snapMap = new Map(snapshot.value.map((item) => [item.typeCode, item]))
  tabs.value.forEach((tab) => {
    const snap = snapMap.get(tab.typeCode)
    const snapScope = snap?.scopeType ?? NONE
    const snapIds = normalizeOptionIds(snap?.resourceIds)
    result[tab.typeCode] =
      tab.scopeType !== snapScope || !isSameIdSet(tab.resourceIds, snapIds)
  })
  return result
})

const anyDirty = computed(() => Object.values(dirtyMap.value).some(Boolean))
const configuredCount = computed(
  () => tabs.value.filter((tab) => tab.scopeType !== NONE).length
)
const totalMissing = computed(() =>
  Object.values(missingMap).reduce((sum, count) => sum + count, 0)
)

function dotClass(scopeType: number): string {
  if (scopeType === ALL) {
    return 'dot-all'
  }
  if (scopeType === CUSTOM) {
    return 'dot-custom'
  }
  if (scopeType === SELF) {
    return 'dot-self'
  }
  return 'dot-none'
}

/** 切换授权方式：首次切到 CUSTOM 时登记挂载（ElTabPane lazy 保证 Tab 首次激活才渲染） */
function handleScopeChange(tab: TabModel) {
  if (tab.scopeType === CUSTOM) {
    mountedCustom.value.add(tab.typeCode)
  }
}

function handleMissingChange(typeCode: string, count: number) {
  missingMap[typeCode] = count
}

// ==================== 关闭守卫（X / ESC / 取消 / 遮罩） ====================
function confirmDiscard() {
  return message.confirm('有未保存的修改，确定放弃吗？')
}

/** Dialog 右上角关闭与 ESC：走 ElDialog before-close */
function handleBeforeClose(done: () => void) {
  if (saving.value || pageLoading.value) {
    return
  }
  if (!anyDirty.value) {
    done()
    return
  }
  confirmDiscard().then(() => done()).catch(() => undefined)
}

/** 取消按钮：显式守卫后关闭 */
async function requestCancel() {
  if (saving.value) {
    return
  }
  if (anyDirty.value) {
    try {
      await confirmDiscard()
    } catch {
      return
    }
  }
  visible.value = false
}

// 自定义 Dialog 未显式声明 beforeClose，通过 v-bind 对象透传给内部 ElDialog
const dialogPassthrough = { beforeClose: handleBeforeClose }

// ==================== 重置（恢复打开时快照） ====================
async function handleReset() {
  try {
    await message.confirm('确定放弃当前修改，恢复为打开面板时的授权配置吗？')
  } catch {
    return
  }
  const snapMap = new Map(snapshot.value.map((item) => [item.typeCode, item]))
  tabs.value.forEach((tab) => {
    const snap = snapMap.get(tab.typeCode)
    tab.scopeType = snap?.scopeType ?? NONE
    tab.resourceIds = snap?.resourceIds ? [...snap.resourceIds] : []
  })
  Object.keys(missingMap).forEach((key) => delete missingMap[key])
  mountedCustom.value = new Set(
    tabs.value.filter((tab) => tab.scopeType === CUSTOM).map((tab) => tab.typeCode)
  )
  message.success('已恢复为打开时的配置')
}

// ==================== 保存 ====================
async function handleSave() {
  if (saving.value) {
    return
  }
  // 1. CUSTOM 至少 1 项，并定位到首个未通过校验的 Tab
  for (const tab of tabs.value) {
    if (tab.scopeType === CUSTOM) {
      const ids = normalizeOptionIds(tab.resourceIds)
      if (ids.length === 0) {
        activeType.value = tab.typeCode
        message.warning(
          `「${tab.meta.name}」选择了「指定资源」，请至少选择一项，或改为未配置 / 全部资源`
        )
        return
      }
    }
  }

  // 2. 构造 scopes：NONE 剔除；ALL/SELF 空数组；CUSTOM 归一化去重
  const scopes: RoleResourceScopeSaveReqVO[] = []
  for (const tab of tabs.value) {
    if (tab.scopeType === NONE) {
      continue
    }
    if (tab.scopeType === CUSTOM) {
      scopes.push({
        resourceType: tab.typeCode,
        scopeType: CUSTOM,
        resourceIds: normalizeOptionIds(tab.resourceIds)
      })
    } else {
      scopes.push({
        resourceType: tab.typeCode,
        scopeType: tab.scopeType,
        resourceIds: []
      })
    }
  }

  // 3. 全 NONE 二次确认（提交空列表 = 清空该角色全部业务资源权限）
  if (scopes.length === 0) {
    try {
      await message.confirm(
        '当前所有资源类型均为「未配置」，保存后将清空该角色的全部业务资源权限，是否继续？'
      )
    } catch {
      return
    }
  }

  // 4. 提交（expectedUpdateTime 透传角色行 updateTime 做乐观锁）
  saving.value = true
  try {
    await assignRoleResourceScope({
      roleId: role.id!,
      scopes,
      expectedUpdateTime: role.updateTime || undefined
    })
    message.success('保存成功')
    visible.value = false
    emit('success')
  } catch {
    // 失败保留现场；业务错误 msg 已由 axios 全局拦截器提示
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Dialog
    v-model="visible"
    :title="dialogTitle"
    :width="dialogWidth"
    top="5vh"
    v-bind="dialogPassthrough"
  >
    <div v-loading="pageLoading" class="resource-panel-body">
      <!-- 顶部角色信息条 -->
      <div class="role-bar">
        <ElTag type="primary" effect="dark">{{ role.name }}</ElTag>
        <ElTag>{{ role.code }}</ElTag>
        <ElTag :type="role.status === 0 ? 'success' : 'info'">
          {{ role.status === 0 ? '启用' : '停用' }}
        </ElTag>
        <ElTag v-if="isBuiltinRole" type="warning" effect="plain">系统内建角色</ElTag>
      </div>

      <ElAlert
        v-if="isBuiltinRole"
        class="mb-10px"
        title="该角色为系统内建角色，资源授权仍可按业务需要配置；如后端保存时返回限制提示，请以接口结果为准。"
        type="warning"
        :closable="false"
        show-icon
      />
      <ElAlert
        class="mb-10px"
        title="业务资源权限与菜单权限、部门数据权限正交，用于控制平台 / 工厂 / 店铺 / 人员 / 产品等业务数据的可见范围。未配置的类型默认不可见（fail-closed）。"
        type="info"
        :closable="false"
        show-icon
      />

      <ElEmpty
        v-if="!pageLoading && tabs.length === 0"
        description="暂无可配置的资源类型，请先在「系统管理 - 资源权限配置」中启用"
      />

      <ElTabs
        v-else
        v-model="activeType"
        tab-position="left"
        class="scope-tabs"
      >
        <ElTabPane
          v-for="tab in tabs"
          :key="tab.typeCode"
          :name="tab.typeCode"
          lazy
        >
          <template #label>
            <span class="tab-label">
              <span class="tab-dot" :class="dotClass(tab.scopeType)"></span>
              <span class="tab-name">{{ tab.meta.name }}</span>
              <span
                v-if="dirtyMap[tab.typeCode]"
                class="tab-dirty"
                title="有未保存修改"
              ></span>
            </span>
          </template>

          <div class="tab-content">
            <ElRadioGroup
              v-model="tab.scopeType"
              class="scope-radios"
              @change="handleScopeChange(tab)"
            >
              <ElRadio :value="NONE">未配置</ElRadio>
              <ElRadio v-if="tab.meta.supportAll !== false" :value="ALL">
                全部资源
              </ElRadio>
              <ElRadio v-if="tab.meta.supportCustom !== false" :value="CUSTOM">
                指定资源
              </ElRadio>
              <ElRadio v-if="tab.meta.supportSelf" :value="SELF">仅本人</ElRadio>
            </ElRadioGroup>

            <ElAlert
              v-if="tab.scopeType === NONE"
              class="scope-hint"
              title="未配置：该角色在此资源类型下不获得任何资源权限，业务数据默认不可见。"
              type="info"
              :closable="false"
              show-icon
            />
            <ElAlert
              v-else-if="tab.scopeType === ALL"
              class="scope-hint"
              title="全部资源：该角色可访问此类型下全部资源，包含未来新增资源。"
              type="success"
              :closable="false"
              show-icon
            />
            <ElAlert
              v-else-if="tab.scopeType === SELF"
              class="scope-hint"
              title="仅本人：仅可访问归属人为当前用户的资源，需业务表配置「归属人列」绑定后生效。"
              type="warning"
              :closable="false"
              show-icon
            />

            <!-- 首次进入 CUSTOM 后保持挂载，切换授权方式用 v-show 保活选择态 -->
            <div
              v-if="mountedCustom.has(tab.typeCode)"
              v-show="tab.scopeType === CUSTOM"
              class="widget-area"
            >
              <WidgetRenderer
                v-model="tab.resourceIds"
                :meta="tab.meta"
                :role-id="role.id"
                @missing-change="(count: number) => handleMissingChange(tab.typeCode, count)"
              />
            </div>
          </div>
        </ElTabPane>
      </ElTabs>
    </div>

    <template #footer>
      <div class="footer-bar">
        <div class="footer-left">
          <span class="configured-text">
            已配置 {{ configuredCount }} / {{ tabs.length }} 个维度
          </span>
          <ElTooltip
            v-if="totalMissing > 0"
            content="部分已选资源在当前租户下不存在、已删除或已停用，可在对应 Tab 的已选清单中移除后再保存。"
            placement="top"
          >
            <ElTag type="danger" effect="light">
              {{ totalMissing }} 个已选资源已失效
            </ElTag>
          </ElTooltip>
        </div>
        <div class="footer-right">
          <ElButton :disabled="saving || pageLoading" @click="handleReset">
            重 置
          </ElButton>
          <ElButton :disabled="saving" @click="requestCancel">取 消</ElButton>
          <ElButton type="primary" :loading="saving" @click="handleSave">
            保 存
          </ElButton>
        </div>
      </div>
    </template>
  </Dialog>
</template>

<style lang="scss" scoped>
.resource-panel-body {
  max-height: 72vh;
  padding-right: 6px;
  overflow-y: auto;
}

.role-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.scope-tabs {
  min-height: 380px;

  :deep(.el-tabs__header.is-left) {
    width: 168px;
    margin-right: 14px;
  }

  :deep(.el-tabs--left .el-tabs__nav-wrap) {
    width: 168px;
  }

  :deep(.el-tabs__item) {
    height: 40px;
    padding: 0 12px !important;
  }
}

.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  max-width: 140px;
}

.tab-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tab-dot {
  flex-shrink: 0;
  width: 8px;
  height: 8px;
  border-radius: 50%;

  &.dot-none {
    background: var(--el-color-info);
  }
  &.dot-all {
    background: var(--el-color-primary);
  }
  &.dot-custom {
    background: var(--el-color-warning);
  }
  &.dot-self {
    background: var(--el-color-success);
  }
}

.tab-dirty {
  flex-shrink: 0;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--el-color-danger);
}

.tab-content {
  min-width: 0;
  padding: 2px 4px 8px 0;
}

.scope-radios {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 20px;
  margin-bottom: 12px;
}

.scope-hint {
  margin-bottom: 10px;
}

.widget-area {
  width: 100%;
  min-width: 0;
}

.footer-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
}

.footer-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.configured-text {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.footer-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

@media (max-width: 768px) {
  .scope-tabs {
    :deep(.el-tabs__header.is-left),
    :deep(.el-tabs--left .el-tabs__nav-wrap) {
      width: 120px;
    }
  }
}
</style>
