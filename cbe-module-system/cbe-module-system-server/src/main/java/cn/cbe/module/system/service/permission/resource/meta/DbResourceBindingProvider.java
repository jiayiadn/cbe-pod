package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.framework.datapermission.core.rule.resource.ColumnBind;
import cn.cbe.framework.datapermission.core.rule.resource.ResourceBindingProvider;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTableBindingDO;
import cn.cbe.module.system.dal.mysql.resource.ResourceTableBindingMapper;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * system-server 侧的 {@link ResourceBindingProvider} 实现（设计 8.2-1）。
 *
 * 读取 {@code system_resource_table_binding} 启用行（enabled=1，租户/逻辑删除由 MyBatis 插件追加），
 * 转换为 framework 层 {@link ColumnBind}：matchType=2 为归属人列（owner=true，支持 SELF）。
 *
 * 单体下规则与本 Bean 同 JVM，直接实现框架接口完成依赖倒置；微服务部署时可改为 RPC 实现。
 * 自带 30s 短缓存，绑定写操作会主动 {@link #invalidate()}。
 */
@Component
@Slf4j
public class DbResourceBindingProvider implements ResourceBindingProvider {

    private static final String KEY = "activeBindings";

    @Resource
    private ResourceTableBindingMapper bindingMapper;

    private final Cache<String, Map<String, List<ColumnBind>>> cache = CacheBuilder.newBuilder()
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .maximumSize(2)
            .build();

    @Override
    public Map<String, List<ColumnBind>> listActiveBindings() {
        try {
            return cache.get(KEY, this::load);
        } catch (Exception ex) {
            log.error("[listActiveBindings][加载 DB 绑定失败，返回空 Map 由规则 fail-closed 处理]", ex);
            return new HashMap<>();
        }
    }

    /**
     * 绑定增删后主动失效（配置类型删除级联删绑定也应调用）。
     */
    public void invalidate() {
        cache.invalidateAll();
    }

    private Map<String, List<ColumnBind>> load() {
        List<ResourceTableBindingDO> bindings = bindingMapper.selectListEnabled();
        Map<String, List<ColumnBind>> result = new HashMap<>();
        for (ResourceTableBindingDO binding : bindings) {
            if (binding.getTableName() == null || binding.getColumnName() == null
                    || Boolean.FALSE.equals(binding.getEnabled())) {
                continue;
            }
            String table = binding.getTableName().toLowerCase();
            boolean owner = binding.getMatchType() != null && binding.getMatchType() == 2;
            result.computeIfAbsent(table, k -> new ArrayList<>())
                    .add(new ColumnBind(binding.getResourceType(), binding.getColumnName().toLowerCase(), owner));
        }
        return result;
    }

}
