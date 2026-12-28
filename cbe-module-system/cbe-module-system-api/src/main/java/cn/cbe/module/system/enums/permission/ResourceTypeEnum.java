package cn.cbe.module.system.enums.permission;

import cn.cbe.module.system.api.permission.resource.ResourceTypeProvider;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 内建业务资源类型枚举
 *
 * 对应权限体系设计第 3.1 节的五类核心资源维度；业务模块可通过
 * {@link ResourceTypeProvider} 追加自定义类型，或用相同 type 覆盖内建元数据。
 */
@Getter
@AllArgsConstructor
public enum ResourceTypeEnum implements ResourceTypeProvider {

    PLATFORM("PLATFORM", "平台", false, true, 10),
    FACTORY("FACTORY", "工厂", false, true, 20),
    STORE("STORE", "店铺", false, true, 30),
    PERSONNEL("PERSONNEL", "人员", true, true, 40),
    PRODUCT("PRODUCT", "产品", false, true, 50);

    /**
     * 资源类型编码
     */
    private final String type;
    /**
     * 资源类型名称
     */
    private final String name;
    /**
     * 是否支持「仅本人」
     */
    private final boolean supportSelf;
    /**
     * 是否支持「全部」
     */
    private final boolean supportAll;
    /**
     * 排序
     */
    private final int sort;

    @Override
    public boolean supportSelf() {
        return supportSelf;
    }

    @Override
    public boolean supportAll() {
        return supportAll;
    }

}
