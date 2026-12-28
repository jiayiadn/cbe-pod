package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.framework.tenant.core.context.TenantContextHolder;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataJdbcInspector;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 资源 ID 存在性校验器（设计 7.1.2-4 / 9.15）。
 *
 * 供授权保存与选项 ids 回显共用：对 TABLE 来源类型分批查询同租户、未删除的 ID；
 * API/BEAN/枚举兜底类型或来源表缺失时跳过 DB 存在性校验（返回空缺失列表），
 * 避免配置表/业务表未迁移时阻塞角色其它类型保存。
 */
@Component
public class ResourceExistenceChecker {

    /**
     * 授权保存时每批校验的 ID 数量（设计 7.1.2-4）
     */
    public static final int BATCH_SIZE = 500;

    @Resource
    private ResourceMetadataJdbcInspector inspector;
    @Resource
    private ResourceOptionSqlBuilder sqlBuilder;
    @Resource
    private JdbcResourceOptionProvider jdbcProvider;

    /**
     * 返回请求 ID 中「不存在 / 已逻辑删除 / 跨租户」的部分（保持去重后的输入顺序）。
     */
    public List<Long> findMissingIds(ResourceTypeDO meta, Collection<Long> ids) {
        if (meta == null || ids == null || ids.isEmpty()) {
            return List.of();
        }
        // 仅 TABLE 来源可做 DB 存在性校验
        if (meta.getSourceType() == null || meta.getSourceType() != 1
                || meta.getResourceTable() == null || meta.getResourceTable().isBlank()) {
            return List.of();
        }
        Set<String> columns = inspector.existingColumns(meta.getResourceTable());
        if (columns.isEmpty()) {
            // 9.15：业务表不存在时跳过存在性校验，不阻塞授权保存
            return List.of();
        }
        List<Long> distinctIds = new ArrayList<>(new LinkedHashSet<>(ids));
        List<Long> missing = new ArrayList<>();
        for (int i = 0; i < distinctIds.size(); i += BATCH_SIZE) {
            List<Long> batch = distinctIds.subList(i, Math.min(i + BATCH_SIZE, distinctIds.size()));
            OptionSqlRequest req = new OptionSqlRequest();
            req.setMeta(meta);
            req.setIds(batch);
            req.setAvailableColumns(columns);
            req.setTenantId(TenantContextHolder.getTenantId());
            req.setRawWhereAllowed(true);
            BuiltSql built = sqlBuilder.buildIds(req);
            List<Long> found = jdbcProvider.queryIds(built);
            Set<Long> foundSet = new LinkedHashSet<>(found);
            for (Long id : batch) {
                if (!foundSet.contains(id)) {
                    missing.add(id);
                }
            }
        }
        return missing;
    }

}
