import type { Component } from 'vue'

/**
 * 业务资源选择器注册表
 *
 * P0 阶段仓库中还没有 pod 业务模块与候选查询接口，授权弹窗对「指定资源」
 * 统一使用数字 ID 标签输入兜底。后续业务模块（平台/工厂/店铺/人员/产品）
 * 就绪后，可在此登记 `资源类型 -> 选择器组件`，弹窗会优先渲染已注册组件。
 *
 * 约定：选择器组件通过 v-model 绑定 number[]（资源 ID 集合），并接收
 * `resource-type` 等必要 props。
 */
const pickers = new Map<string, Component>()

/** 注册（或覆盖）某个资源类型的专属选择器组件 */
export const registerResourcePicker = (type: string, component: Component): void => {
  pickers.set(type, component)
}

/** 获取某个资源类型已注册的选择器组件；未注册时返回 undefined（走 ID 标签输入兜底） */
export const getResourcePicker = (type: string): Component | undefined => {
  return pickers.get(type)
}
