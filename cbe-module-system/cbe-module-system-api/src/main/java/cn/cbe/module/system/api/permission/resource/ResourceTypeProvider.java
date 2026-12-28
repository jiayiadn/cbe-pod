package cn.cbe.module.system.api.permission.resource;

/**
 * 业务资源类型 SPI
 *
 * 业务模块（如后续的 pod 平台/工厂/店铺/产品模块）可声明 Spring Bean 实现本接口，
 * 向 system 模块追加或覆盖资源类型元数据；规则层只识别类型字符串，不依赖本接口。
 */
public interface ResourceTypeProvider {

    /**
     * 资源类型编码，全局唯一，例如 PLATFORM / STORE
     */
    String getType();

    /**
     * 资源类型展示名称，例如「店铺」
     */
    String getName();

    /**
     * 是否支持「仅本人」授权方式（仅对存在归属人语义的类型开启，例如人员）
     */
    boolean supportSelf();

    /**
     * 是否支持「全部」授权方式，默认支持
     */
    default boolean supportAll() {
        return true;
    }

    /**
     * 展示排序，值小的在前
     */
    default int getSort() {
        return 100;
    }

}
