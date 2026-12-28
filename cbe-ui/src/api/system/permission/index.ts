import request from '@/config/axios'

/** 赋予用户角色 Request VO */
export interface PermissionAssignUserRoleReqVO {
  userId: number // 用户编号
  roleIds?: number[] // 角色编号列表
}

/** 赋予角色菜单 Request VO */
export interface PermissionAssignRoleMenuReqVO {
  roleId: number // 角色编号
  menuIds?: number[] // 菜单编号列表
}

/** 赋予角色数据权限 Request VO */
export interface PermissionAssignRoleDataScopeReqVO {
  roleId: number // 角色编号
  dataScope: number // 数据范围，参见 DataScopeEnum 枚举
  dataScopeDeptIds?: number[] // 部门编号列表，只有范围类型为 DEPT_CUSTOM 时，该字段才需要
}

/** 查询角色拥有的菜单编号列表 */
export const getRoleMenuList = async (roleId: number) => {
  return await request.get<number[]>({
    url: '/system/permission/list-role-menus?roleId=' + roleId
  })
}

/** 赋予角色菜单 */
export const assignRoleMenu = async (data: PermissionAssignRoleMenuReqVO) => {
  return await request.post<boolean>({ url: '/system/permission/assign-role-menu', data })
}

/** 赋予角色数据权限 */
export const assignRoleDataScope = async (data: PermissionAssignRoleDataScopeReqVO) => {
  return await request.post<boolean>({ url: '/system/permission/assign-role-data-scope', data })
}

/** 查询用户拥有的角色编号列表 */
export const getUserRoleList = async (userId: number) => {
  return await request.get<number[]>({
    url: '/system/permission/list-user-roles?userId=' + userId
  })
}

/** 赋予用户角色 */
export const assignUserRole = async (data: PermissionAssignUserRoleReqVO) => {
  return await request.post<boolean>({ url: '/system/permission/assign-user-role', data })
}

// ==================== 业务资源权限 ====================

/**
 * 业务资源授权方式
 *
 * NONE(0) 仅为前端编辑态：表示未配置，保存时该类型不出现在 scopes 中；
 * 后端存储与契约中 scopeType 仅使用 ALL(1) / CUSTOM(2) / SELF(3)。
 */
export const RESOURCE_SCOPE_TYPE = {
  NONE: 0,
  ALL: 1,
  CUSTOM: 2,
  SELF: 3
} as const

/** 单个资源类型的授权配置（保存 Request VO） */
export interface RoleResourceScopeSaveReqVO {
  resourceType: string // 资源类型编码，如 PRODUCT
  scopeType: number // 1=全部 2=指定 3=仅本人
  resourceIds?: number[] // scopeType=2 时的资源 ID 集合
}

/** 给角色赋予业务资源权限 Request VO（全量替换） */
export interface PermissionAssignRoleResourceScopeReqVO {
  roleId: number
  scopes?: RoleResourceScopeSaveReqVO[]
  /** 打开面板时角色的 updateTime（乐观锁，yyyy-MM-dd HH:mm:ss）；不传跳过并发校验 */
  expectedUpdateTime?: string
}

/** 角色的单个资源类型授权 Response VO */
export interface RoleResourceScopeRespVO {
  roleId: number
  resourceType: string
  scopeType: number
  resourceIds?: number[]
}

/** 资源类型结构化查询字段可选项 */
export interface ResourceQueryFieldOption {
  label: string
  value: number | string | boolean
}

/** 资源类型结构化查询字段（对齐后端 ResourceQueryFieldVO） */
export interface ResourceQueryField {
  /** 驼峰字段名（条件入参 field），如 productNo */
  field: string
  label: string
  /** 组件：INPUT / SELECT / DATE */
  component?: string
  /** 操作符：EQ / LIKE / IN */
  operator?: string
  placeholder?: string
  options?: ResourceQueryFieldOption[]
}

/**
 * 业务资源类型元数据 VO（角色面板）
 *
 * 对齐后端 `controller.admin.resource.vo.ResourceTypeRespVO` 实际 JSON：
 * /system/permission/resource-type-list 返回启用元数据（DB ∪ 内建枚举合并），
 * 同时含 code 与 type（同值），widgetProps/treeConfig 为对象，queryFields 为数组。
 */
export interface ResourceTypeMetaVO {
  /** 配置编号（配置中心来源时有值） */
  id?: number
  /** 维度编码（配置中心原始字段，与 type 同值） */
  code?: string
  /** 资源类型编码（角色面板契约键） */
  type: string
  name: string
  /** 状态：0 启用 1 停用 */
  status?: number
  sort?: number
  remark?: string
  /** 选项来源：1=TABLE 2=API 3=BEAN */
  sourceType?: number
  resourceTable?: string
  valueColumn?: string
  labelColumn?: string
  labelTemplate?: string
  secondaryColumn?: string
  /** 搜索列（逗号分隔原始串） */
  searchColumns?: string
  queryFields?: ResourceQueryField[]
  enabledColumn?: string
  enabledValue?: string
  whereSql?: string
  /** 展示组件：CHECKBOX / SELECT / TREE_SELECT / TRANSFER / CUSTOM */
  widgetType?: string
  widgetProps?: Record<string, any>
  supportAll?: boolean
  supportSelf?: boolean
  supportCustom?: boolean
  /** 业务表默认归属列 */
  defaultColumn?: string
  parentCode?: string
  parentColumn?: string
  treeEnabled?: boolean
  treeConfig?: Record<string, any>
  /** HTTP 选项接口路径或 Bean 名称 */
  optionApi?: string
  dataScopeFilter?: boolean
  cacheTtlSeconds?: number
  updateTime?: string
}

/** C1 命名保留：资源类型 Response VO 即完整元数据 */
export type ResourceTypeRespVO = ResourceTypeMetaVO

/** 通用资源选项 VO（对齐后端 ResourceOptionRespVO） */
export interface ResourceOptionVO {
  value: number | string
  label: string
  /** 业务编码 */
  code?: string
  secondaryLabel?: string
  /** 是否停用（ids 回显停用项标记） */
  disabled?: boolean
  extra?: Record<string, any>
}

/** 资源选项结构化查询条件 */
export interface ResourceOptionCondition {
  /** 驼峰字段名（须命中 queryFields.field 或 searchColumns 白名单） */
  field: string
  /** 条件值；operator=IN 时为数组 */
  value: any
  /** EQ / LIKE / IN，默认 LIKE */
  operator?: string
}

/** 通用资源选项分页 Request VO（对齐后端 ResourceOptionPageReqVO） */
export interface ResourceOptionPageReqVO {
  typeCode: string
  pageNo?: number
  pageSize?: number
  keyword?: string
  conditions?: ResourceOptionCondition[]
  parentValue?: number | string
  /** ids 回显模式：非空时按 ID 集合查询（≤500），忽略分页/其它条件 */
  ids?: Array<number | string>
  /** 全选模式：返回当前筛选下全部 ID（allMatchedIds，上限 5000） */
  selectAllMode?: boolean
}

/**
 * 资源选项分页 Response VO
 *
 * 注意 data 不是裸 PageResult：在 list/total 之外额外返回
 * missingIds（ids 回显未找到）与 allMatchedIds（selectAllMode 全匹配 ID）。
 */
export interface ResourceOptionPageRespVO {
  list: ResourceOptionVO[]
  total: number
  missingIds?: number[]
  allMatchedIds?: number[] | null
}

/** 资源选项树节点 VO（对齐后端 ResourceOptionTreeRespVO） */
export interface ResourceOptionTreeNodeVO {
  value: number | string
  label: string
  disabled?: boolean
  children?: ResourceOptionTreeNodeVO[]
}

/** 单个资源类型的用户聚合授权结果 */
export interface ResourceGrantDTO {
  scopeType?: number
  all?: boolean
  self?: boolean
  resourceIds?: number[]
}

/** 当前登录用户的业务资源权限聚合结果 */
export interface ResourceScopeRespDTO {
  grants: Record<string, ResourceGrantDTO>
}

/** 查询角色的业务资源权限配置（回显） */
export const getRoleResourceScope = async (roleId: number) => {
  return await request.get<RoleResourceScopeRespVO[]>({
    url: '/system/permission/get-role-resource-scope?roleId=' + roleId
  })
}

/** 全量保存角色的业务资源权限 */
export const assignRoleResourceScope = async (data: PermissionAssignRoleResourceScopeReqVO) => {
  return await request.post<boolean>({
    url: '/system/permission/assign-role-resource-scope',
    data
  })
}

/** 获得全部启用业务资源类型元数据（DB 配置 ∪ 内建枚举合并，字段只增） */
export const getResourceTypeList = async () => {
  return await request.get<ResourceTypeMetaVO[]>({
    url: '/system/permission/resource-type-list'
  })
}

/** 分页/关键字/条件/ids 回显/全选模式 查询资源选项 */
export const getResourceOptionPage = async (data: ResourceOptionPageReqVO) => {
  return await request.post<ResourceOptionPageRespVO>({
    url: '/system/permission/resource-option/page',
    data
  })
}

/** 树选项（同表自关联树 / BEAN 外部树） */
export const getResourceOptionTree = async (params: {
  typeCode: string
  keyword?: string
}) => {
  return await request.get<ResourceOptionTreeNodeVO[]>({
    url: '/system/permission/resource-option/tree',
    params
  })
}

/** 获得当前登录用户的业务资源权限聚合结果 */
export const getMyResourceScope = async () => {
  return await request.get<ResourceScopeRespDTO>({
    url: '/system/permission/get-my-resource-scope'
  })
}
