import type {
  ResourceOptionPageReqVO,
  ResourceOptionPageRespVO,
  ResourceOptionVO
} from '@/api/system/permission'

import { getResourceOptionPage } from '@/api/system/permission'

/** 选项 ID（后端为 Long，前端统一按 number 处理；契约允许 number | string 入参） */
export type OptionId = number

/**
 * 选项分页数据获取器。
 *
 * 角色面板使用默认实现（走 /system/permission/resource-option/page）；
 * 配置中心「未保存配置预览」注入自定义 fetcher（改走 preview-options）。
 */
export type OptionPageFetcher = (
  data: ResourceOptionPageReqVO
) => Promise<ResourceOptionPageRespVO>

/** 默认选项分页获取器 */
export const defaultOptionPageFetcher: OptionPageFetcher = (data) =>
  getResourceOptionPage(data)

/** 后端 ids 回显模式单批上限 */
export const IDS_BATCH_SIZE = 500

/** 归一化 ID 集合：仅保留正整数、去重，返回 number[] */
export function normalizeOptionIds(
  rawIds?: Array<number | string> | null
): OptionId[] {
  if (!Array.isArray(rawIds)) {
    return []
  }
  const set = new Set<number>()
  for (const raw of rawIds) {
    const id = Number(String(raw).trim())
    if (Number.isInteger(id) && id > 0) {
      set.add(id)
    }
  }
  return Array.from(set)
}

/** 两个 ID 集合是否一致（忽略顺序） */
export function isSameIdSet(
  a: Array<number | string>,
  b: Array<number | string>
): boolean {
  const setA = new Set(normalizeOptionIds(a))
  const setB = new Set(normalizeOptionIds(b))
  if (setA.size !== setB.size) {
    return false
  }
  for (const id of setA) {
    if (!setB.has(id)) {
      return false
    }
  }
  return true
}

/** 数组按 size 分块 */
export function chunkIds(ids: OptionId[], size = IDS_BATCH_SIZE): OptionId[][] {
  const chunks: OptionId[][] = []
  for (let i = 0; i < ids.length; i += size) {
    chunks.push(ids.slice(i, i + size))
  }
  return chunks
}

/**
 * ids 模式分批回显选项 label（每批 ≤500）。
 * 返回命中的选项与未找到的 missingIds（不存在/已删/跨租户）。
 */
export async function fetchOptionsByIds(
  typeCode: string,
  ids: OptionId[],
  fetcher: OptionPageFetcher = defaultOptionPageFetcher
): Promise<{ options: ResourceOptionVO[]; missingIds: OptionId[] }> {
  if (ids.length === 0) {
    return { options: [], missingIds: [] }
  }
  const chunks = chunkIds(ids)
  const responses = await Promise.all(
    chunks.map((chunk) =>
      fetcher({
        typeCode,
        pageNo: 1,
        pageSize: IDS_BATCH_SIZE,
        ids: chunk
      })
    )
  )
  const options: ResourceOptionVO[] = []
  const missingIds: OptionId[] = []
  responses.forEach((res) => {
    if (res?.list?.length) {
      options.push(...res.list)
    }
    if (res?.missingIds?.length) {
      missingIds.push(...res.missingIds.map((id) => Number(id)))
    }
  })
  return { options, missingIds: Array.from(new Set(missingIds)) }
}

/** 从选项对象取数值 ID */
export function optionId(option: ResourceOptionVO): OptionId {
  return Number(option.value)
}
