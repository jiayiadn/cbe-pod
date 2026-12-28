package cn.cbe.framework.datapermission.core.rule.resource;

import java.util.List;
import java.util.Map;

/**
 * 业务资源表列绑定的动态来源提供器（设计 8.2-1）。
 *
 * framework 层只定义接口；system-server 侧读取 {@code system_resource_table_binding}
 * 启用行并结合元数据缓存实现本接口（依赖方向保持 framework 不反向依赖 system）。
 *
 * 返回结构：tableName -> 该表全部启用的列绑定。实现方应自带缓存与异常兜底，
 * 规则侧对本接口抛出的异常会 catch 并安全降级为「仅静态 Customizer 绑定」。
 */
@FunctionalInterface
public interface ResourceBindingProvider {

    /**
     * 列出当前租户/当前上下文下全部启用的表列绑定。
     *
     * @return tableName（小写物理表名） -> 列绑定列表；无绑定时返回空 Map，禁止返回 {@code null}
     */
    Map<String, List<ColumnBind>> listActiveBindings();

}
