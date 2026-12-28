package cn.cbe.module.system.service.permission.resource.support;

import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeSaveReqVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import cn.cbe.module.system.dal.mysql.permission.RoleResourceGrantMapper;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 角色资源授权窄表的行级 diff 落库组件（设计 7.1.2-6 / 9.9）。
 *
 * 从事务 Service 中拆出，便于对「增删 diff / 状态行互斥 / 重复提交零增量 / 停用类型保留」
 * 做 Mock 单测。规则：
 * <ul>
 *   <li>提交类型按目标状态精确 reconcile（ALL/SELF 单行，CUSTOM 每 ID 一行）；</li>
 *   <li>未提交的<b>启用</b>类型视为 NONE，删除其全部旧行；未提交的<b>停用/未知</b>类型保留（9.6）；</li>
 *   <li>diff 为空时不调用任何写 SQL（重复提交幂等、减少自增消耗）；</li>
 *   <li>插入每批 {@value #BATCH_SIZE}。</li>
 * </ul>
 */
@Service
public class ResourceGrantPersistenceService {

    public static final int BATCH_SIZE = 500;

    @Resource
    private RoleResourceGrantMapper grantMapper;

    /**
     * 应用一个角色的全量资源授权配置。
     *
     * @param roleId           角色 ID
     * @param submitted        本次提交的类型配置（已通过校验、类型去重）
     * @param enabledTypeCodes 当前「启用中」的类型编码集合；未提交但不在此集合的旧类型保留
     * @return diff 行数（插入数、逻辑删除数）
     */
    @Transactional(rollbackFor = Exception.class)
    public GrantDiffResult applyRoleScopes(Long roleId,
                                           List<RoleResourceScopeSaveReqVO> submitted,
                                           Set<String> enabledTypeCodes) {
        List<RoleResourceGrantDO> existing = grantMapper.selectListByRoleId(roleId);
        Map<String, List<RoleResourceGrantDO>> existByType = groupByType(existing);
        Map<String, RoleResourceScopeSaveReqVO> submitByType = new LinkedHashMap<>();
        if (submitted != null) {
            for (RoleResourceScopeSaveReqVO scope : submitted) {
                submitByType.put(scope.getResourceType(), scope);
            }
        }
        Set<String> enabled = enabledTypeCodes == null ? Set.of() : enabledTypeCodes;

        List<Long> deleteRowIds = new ArrayList<>();
        List<RoleResourceGrantDO> insertRows = new ArrayList<>();

        // 1. 本次提交的类型：按目标状态 reconcile
        for (RoleResourceScopeSaveReqVO scope : submitByType.values()) {
            reconcileType(roleId, scope, existByType.get(scope.getResourceType()),
                    deleteRowIds, insertRows);
        }

        // 2. 未提交的既有类型：启用类型全量删除（NONE 语义）；停用/未知类型保留旧行（9.6）
        for (Map.Entry<String, List<RoleResourceGrantDO>> entry : existByType.entrySet()) {
            String type = entry.getKey();
            if (submitByType.containsKey(type)) {
                continue;
            }
            if (enabled.contains(type)) {
                entry.getValue().forEach(row -> deleteRowIds.add(row.getId()));
            }
        }

        // 3. 应用 diff（空 diff 零写 SQL）
        if (!deleteRowIds.isEmpty()) {
            grantMapper.deleteByIds(deleteRowIds);
        }
        if (!insertRows.isEmpty()) {
            grantMapper.insertBatch(insertRows, BATCH_SIZE);
        }
        return new GrantDiffResult(insertRows.size(), deleteRowIds.size());
    }

    private void reconcileType(Long roleId, RoleResourceScopeSaveReqVO scope,
                               List<RoleResourceGrantDO> oldRows,
                               List<Long> deleteRowIds, List<RoleResourceGrantDO> insertRows) {
        String type = scope.getResourceType();
        int targetScope = scope.getScopeType();
        List<RoleResourceGrantDO> rows = oldRows == null ? List.of() : oldRows;

        List<RoleResourceGrantDO> allRows = rows.stream()
                .filter(r -> Objects.equals(r.getScopeType(), ResourceScopeTypeEnum.ALL.getScope())).toList();
        List<RoleResourceGrantDO> selfRows = rows.stream()
                .filter(r -> Objects.equals(r.getScopeType(), ResourceScopeTypeEnum.SELF.getScope())).toList();
        List<RoleResourceGrantDO> customRows = rows.stream()
                .filter(r -> Objects.equals(r.getScopeType(), ResourceScopeTypeEnum.CUSTOM.getScope())).toList();

        if (targetScope == ResourceScopeTypeEnum.ALL.getScope()) {
            // 删除 SELF/CUSTOM 行；ALL 状态行保留恰好一条（重复脏数据删多余）
            selfRows.forEach(r -> deleteRowIds.add(r.getId()));
            customRows.forEach(r -> deleteRowIds.add(r.getId()));
            if (allRows.isEmpty()) {
                insertRows.add(statusRow(roleId, type, ResourceScopeTypeEnum.ALL.getScope()));
            } else {
                allRows.subList(1, allRows.size()).forEach(r -> deleteRowIds.add(r.getId()));
            }
            return;
        }
        if (targetScope == ResourceScopeTypeEnum.SELF.getScope()) {
            allRows.forEach(r -> deleteRowIds.add(r.getId()));
            customRows.forEach(r -> deleteRowIds.add(r.getId()));
            if (selfRows.isEmpty()) {
                insertRows.add(statusRow(roleId, type, ResourceScopeTypeEnum.SELF.getScope()));
            } else {
                selfRows.subList(1, selfRows.size()).forEach(r -> deleteRowIds.add(r.getId()));
            }
            return;
        }
        // CUSTOM：ALL/SELF 状态行全部删除；CUSTOM 按资源 ID 精确 diff
        allRows.forEach(r -> deleteRowIds.add(r.getId()));
        selfRows.forEach(r -> deleteRowIds.add(r.getId()));
        Set<Long> desiredIds = scope.getResourceIds() == null ? Set.of()
                : new LinkedHashSet<>(scope.getResourceIds());
        Map<Long, RoleResourceGrantDO> oldCustomById = new HashMap<>();
        for (RoleResourceGrantDO row : customRows) {
            if (row.getResourceId() != null) {
                oldCustomById.put(row.getResourceId(), row);
            } else {
                deleteRowIds.add(row.getId());
            }
        }
        // 删除旧集合 - 目标集合
        for (Map.Entry<Long, RoleResourceGrantDO> e : oldCustomById.entrySet()) {
            if (!desiredIds.contains(e.getKey())) {
                deleteRowIds.add(e.getValue().getId());
            }
        }
        // 插入目标集合 - 旧集合
        for (Long id : desiredIds) {
            if (id != null && id > 0 && !oldCustomById.containsKey(id)) {
                insertRows.add(customRow(roleId, type, id));
            }
        }
    }

    private Map<String, List<RoleResourceGrantDO>> groupByType(List<RoleResourceGrantDO> rows) {
        Map<String, List<RoleResourceGrantDO>> map = new LinkedHashMap<>();
        if (rows == null) {
            return map;
        }
        for (RoleResourceGrantDO row : rows) {
            map.computeIfAbsent(row.getResourceType(), k -> new ArrayList<>()).add(row);
        }
        return map;
    }

    private RoleResourceGrantDO statusRow(Long roleId, String type, Integer scopeType) {
        RoleResourceGrantDO row = new RoleResourceGrantDO();
        row.setRoleId(roleId);
        row.setResourceType(type);
        row.setScopeType(scopeType);
        row.setResourceId(null);
        return row;
    }

    private RoleResourceGrantDO customRow(Long roleId, String type, Long resourceId) {
        RoleResourceGrantDO row = new RoleResourceGrantDO();
        row.setRoleId(roleId);
        row.setResourceType(type);
        row.setScopeType(ResourceScopeTypeEnum.CUSTOM.getScope());
        row.setResourceId(resourceId);
        return row;
    }

    /**
     * diff 结果（便于日志/测试断言）。
     */
    public record GrantDiffResult(int inserted, int deleted) {
    }

}
