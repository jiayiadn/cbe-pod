package cn.cbe.module.system.api.permission.resource;

import cn.cbe.framework.common.pojo.PageResult;

import java.util.List;

/**
 * 业务资源选项来源 SPI（设计 5.3 BEAN 模式）。
 *
 * 业务模块（如后续 pod / 用户选择器）声明 Spring Bean 实现本接口，
 * system-server 的 {@code BeanResourceOptionProvider} 按 {@link #getTypeCode()}
 * 或 Bean 名称（配置 {@code optionApi}）路由。
 *
 * 安全敏感来源（system_users）必须使用本 SPI，禁止走 TABLE 动态表模式。
 */
public interface ResourceOptionProvider {

    /**
     * 该 Provider 负责的资源类型编码，例如 PERSONNEL
     */
    String getTypeCode();

    /**
     * 分页/条件/ids/全选 查询
     */
    PageResult<ResourceOptionRespDTO> queryOptions(ResourceOptionQueryDTO query);

    /**
     * 树查询（同表自关联树由 TABLE 模式内置实现；外部树走本方法）
     */
    List<ResourceOptionRespDTO> listTree(ResourceOptionQueryDTO query);

}
