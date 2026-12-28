package cn.cbe.module.system.service.permission.resource;

import cn.cbe.module.system.api.permission.resource.ResourceTypeProvider;
import cn.cbe.module.system.enums.permission.ResourceTypeEnum;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 业务资源类型注册中心
 *
 * 合并内建 {@link ResourceTypeEnum} 与业务模块声明的 {@link ResourceTypeProvider} Spring Bean；
 * 相同 type 时，自定义 Provider 覆盖内建元数据。
 */
@Component
public class ResourceTypeRegistry {

    private final Map<String, ResourceTypeProvider> providers = new LinkedHashMap<>();

    public ResourceTypeRegistry(List<ResourceTypeProvider> customProviders) {
        // 1. 内建类型打底
        for (ResourceTypeEnum type : ResourceTypeEnum.values()) {
            providers.put(type.getType(), type);
        }
        // 2. 业务模块的 SPI 覆盖/追加；Spring 对 List 注入在无 Bean 时传入空集合
        if (customProviders != null) {
            for (ResourceTypeProvider provider : customProviders) {
                providers.put(provider.getType(), provider);
            }
        }
    }

    /**
     * 获取全部资源类型，按 sort 升序、type 升序排列
     */
    public List<ResourceTypeProvider> listAll() {
        List<ResourceTypeProvider> list = new ArrayList<>(providers.values());
        list.sort(Comparator.comparingInt(ResourceTypeProvider::getSort)
                .thenComparing(ResourceTypeProvider::getType));
        return list;
    }

    /**
     * 按类型编码获取 Provider；不存在返回 {@code null}
     */
    public ResourceTypeProvider get(String type) {
        return providers.get(type);
    }

}
