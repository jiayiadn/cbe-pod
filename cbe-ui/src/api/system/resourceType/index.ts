import type {
  ResourceOptionPageRespVO,
  ResourceQueryField
} from '@/api/system/permission'

import request from '@/config/axios'

// ==================== 资源类型配置（配置中心） ====================
// 字段逐一对齐后端 controller.admin.resource.vo 下的 Java VO（camelCase JSON）

/** 资源类型分页 Request VO（ResourceTypePageReqVO，继承 PageParam） */
export interface ResourceTypePageReqVO extends PageParam {
  /** 维度名称/编码模糊 */
  keyword?: string
  /** 展示组件：CHECKBOX / SELECT / TREE_SELECT / TRANSFER / CUSTOM */
  widgetType?: string
  /** 状态：0 启用 1 停用 */
  status?: number
}

/** 资源类型新增/修改 Request VO（ResourceTypeSaveReqVO；create/update 共用） */
export interface ResourceTypeSaveReqVO {
  /** 修改时必填 */
  id?: number
  /** 维度编码，大写字母开头，仅含大写字母/数字/下划线，长度 2~64；保存后不可修改 */
  code: string
  name: string
  /** 状态：0 启用 1 停用 */
  status: number
  sort?: number
  remark?: string
  /** 选项来源：1=动态表 TABLE 2=HTTP 接口 API 3=Bean */
  sourceType: number
  resourceTable?: string
  valueColumn?: string
  labelColumn?: string
  labelTemplate?: string
  secondaryColumn?: string
  /** 关键字搜索列，逗号分隔 */
  searchColumns?: string
  queryFields?: ResourceQueryField[]
  enabledColumn?: string
  enabledValue?: string
  /** 固定过滤片段（受限，仅超管可编辑） */
  whereSql?: string
  /** 展示组件 */
  widgetType: string
  /** 组件属性 JSON 对象（后端已反序列化） */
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
}

/** 资源类型 Response VO（ResourceTypeRespVO，配置中心与角色面板共用同一后端类） */
export interface ResourceTypeRespVO extends ResourceTypeSaveReqVO {
  id: number
  /** 资源类型编码（= code，角色面板契约键） */
  type?: string
  /** 状态：0 启用 1 停用（SaveReqVO 中为必填，Resp 中同样返回） */
  status: number
  createTime?: string
  updateTime?: string
}

/** 业务表绑定 Response VO（ResourceTableBindingRespVO） */
export interface ResourceTableBindingRespVO {
  id: number
  resourceType: string
  tableName: string
  columnName: string
  /** 匹配类型：1=归属列(IN) 2=归属人列(SELF) */
  matchType: number
  enabled?: boolean
  createTime?: string
}

/** 业务表绑定新增 Request VO（ResourceTableBindingSaveReqVO） */
export interface ResourceTableBindingSaveReqVO {
  /** 编号（删除走独立端点；新增时不传） */
  id?: number
  resourceType: string
  tableName: string
  columnName: string
  /** 匹配类型：1=归属列(IN) 2=归属人列(SELF) */
  matchType: number
  enabled?: boolean
}

/** 业务表扫描 Request VO（ResourceTableScanReqVO） */
export interface ResourceTableScanReqVO {
  /** 要扫描的列名，如 product_id */
  columnName: string
  /** 可选表名前缀过滤，如 pod_ */
  tablePrefix?: string
}

/** JDBC 表列元数据 / 扫描结果 VO（TableColumnRespVO） */
export interface TableColumnRespVO {
  /** 表名（scan-bindings 场景返回） */
  tableName?: string
  columnName: string
  /** JDBC/数据库类型名 */
  dataType?: string
  /** 列注释 */
  columnComment?: string
  /** 表注释（scan-bindings 场景返回） */
  tableComment?: string
  /** 是否主键 */
  primaryKey?: boolean
}

/** 预览选项 Request VO（ResourceTypePreviewReqVO：继承 SaveReqVO 再加分页/关键字） */
export interface ResourceTypePreviewReqVO extends ResourceTypeSaveReqVO {
  pageNo?: number
  pageSize?: number
  keyword?: string
}

/** 获得资源类型分页（含停用） */
export const getResourceTypePage = async (params: ResourceTypePageReqVO) => {
  return await request.get<PageResult<ResourceTypeRespVO>>({
    url: '/system/resource-type/page',
    params
  })
}

/** 获得资源类型详情（编辑回显） */
export const getResourceType = async (id: number) => {
  return await request.get<ResourceTypeRespVO>({
    url: '/system/resource-type/get?id=' + id
  })
}

/** 新增资源类型 */
export const createResourceType = async (data: ResourceTypeSaveReqVO) => {
  return await request.post<number>({ url: '/system/resource-type/create', data })
}

/** 修改资源类型（code 不可变） */
export const updateResourceType = async (data: ResourceTypeSaveReqVO) => {
  return await request.put<boolean>({ url: '/system/resource-type/update', data })
}

/** 删除资源类型（引用保护，级联删绑定） */
export const deleteResourceType = async (id: number) => {
  return await request.delete<boolean>({ url: '/system/resource-type/delete?id=' + id })
}

/** 启停资源类型（status：0 启用 1 停用） */
export const updateResourceTypeStatus = async (id: number, status: number) => {
  return await request.put<boolean>({
    url: '/system/resource-type/update-status',
    params: { id, status }
  })
}

/** 主动失效本节点元数据缓存 */
export const refreshResourceTypeCache = async () => {
  return await request.post<boolean>({ url: '/system/resource-type/refresh-cache' })
}

/** JDBC 读取表列结构 */
export const getTableColumns = async (tableName: string) => {
  return await request.get<TableColumnRespVO[]>({
    url: '/system/resource-type/table-columns',
    params: { tableName }
  })
}

/** 扫描含指定列的非系统业务表 */
export const scanTableBindings = async (data: ResourceTableScanReqVO) => {
  return await request.post<TableColumnRespVO[]>({
    url: '/system/resource-type/scan-bindings',
    data
  })
}

/** 获得某类型的业务表绑定列表 */
export const getBindingList = async (resourceType: string) => {
  return await request.get<ResourceTableBindingRespVO[]>({
    url: '/system/resource-type/binding-list',
    params: { resourceType }
  })
}

/** 新增业务表列绑定 */
export const createBinding = async (data: ResourceTableBindingSaveReqVO) => {
  return await request.post<number>({
    url: '/system/resource-type/binding-create',
    data
  })
}

/** 删除业务表列绑定 */
export const deleteBinding = async (id: number) => {
  return await request.delete<boolean>({
    url: '/system/resource-type/binding-delete?id=' + id
  })
}

/** 用未保存配置体预览选项（不落库） */
export const previewResourceTypeOptions = async (data: ResourceTypePreviewReqVO) => {
  return await request.post<ResourceOptionPageRespVO>({
    url: '/system/resource-type/preview-options',
    data
  })
}
