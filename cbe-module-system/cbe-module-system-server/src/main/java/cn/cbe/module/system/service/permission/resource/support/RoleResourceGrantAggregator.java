package cn.cbe.module.system.service.permission.resource.support;

import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeRespVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 窄表授权行 → 聚合结果 / 回显 VO 的纯函数组装器（设计 8.1 / 7.1.1）。
 *
 * 无 Spring/DB 依赖，可直接单测覆盖 ALL/CUSTOM/SELF/多角色并集/空配置。
 * 语义与 {@code ResourceDataPermissionRule} 消费的 {@link ResourceScopeRespDTO} 完全一致。
 */
public final class RoleResourceGrantAggregator {

    private RoleResourceGrantAggregator() {
    }

    /**
     * 将若干角色的全部有效窄表行（多角色并集）按类型聚合为 RPC/规则使用的 DTO。
     * ALL 优先并清空 ID 集合；CUSTOM 累积 ID；SELF 置位；零有效授权的类型不放入 grants（fail-closed）。
     */
    public static ResourceScopeRespDTO aggregateGrants(List<RoleResourceGrantDO> rows) {
        ResourceScopeRespDTO result = new ResourceScopeRespDTO();
        Map<String, TypeAccumulator> grouped = group(rows);
        grouped.forEach((type, acc) -> {
            if (!acc.hasAny()) {
                return;
            }
            ResourceGrantDTO grant = new ResourceGrantDTO();
            grant.setAll(acc.all);
            grant.setSelf(acc.self);
            if (acc.all) {
                // ALL 优先：清空 ID 减少传输
                grant.getResourceIds().clear();
                grant.setScopeType(ResourceScopeTypeEnum.ALL.getScope());
            } else if (!acc.resourceIds.isEmpty()) {
                grant.setResourceIds(acc.resourceIds);
                // CUSTOM 可能与 SELF 共存，代表性 scopeType 仍为 CUSTOM，判定以 all/self/ids 为准
                grant.setScopeType(ResourceScopeTypeEnum.CUSTOM.getScope());
            } else if (acc.self) {
                grant.setScopeType(ResourceScopeTypeEnum.SELF.getScope());
            }
            result.getGrants().put(type, grant);
        });
        return result;
    }

    /**
     * 将单个角色的窄表行组装为回显 VO 列表（设计 7.1.1），按行内出现顺序保持类型顺序。
     */
    public static List<RoleResourceScopeRespVO> buildScopeVOList(Long roleId, List<RoleResourceGrantDO> rows) {
        List<RoleResourceScopeRespVO> result = new ArrayList<>();
        Map<String, TypeAccumulator> grouped = group(rows);
        grouped.forEach((type, acc) -> {
            if (!acc.hasAny()) {
                return;
            }
            RoleResourceScopeRespVO vo = new RoleResourceScopeRespVO();
            vo.setRoleId(roleId);
            vo.setResourceType(type);
            if (acc.all) {
                vo.setScopeType(ResourceScopeTypeEnum.ALL.getScope());
                vo.setResourceIds(new LinkedHashSet<>());
            } else if (!acc.resourceIds.isEmpty()) {
                vo.setScopeType(ResourceScopeTypeEnum.CUSTOM.getScope());
                vo.setResourceIds(acc.resourceIds);
            } else if (acc.self) {
                vo.setScopeType(ResourceScopeTypeEnum.SELF.getScope());
                vo.setResourceIds(new LinkedHashSet<>());
            } else {
                return;
            }
            result.add(vo);
        });
        return result;
    }

    private static Map<String, TypeAccumulator> group(List<RoleResourceGrantDO> rows) {
        Map<String, TypeAccumulator> grouped = new LinkedHashMap<>();
        if (rows == null) {
            return grouped;
        }
        for (RoleResourceGrantDO row : rows) {
            if (row == null || row.getResourceType() == null) {
                continue;
            }
            TypeAccumulator acc = grouped.computeIfAbsent(row.getResourceType(), k -> new TypeAccumulator());
            if (Objects.equals(row.getScopeType(), ResourceScopeTypeEnum.ALL.getScope())) {
                acc.all = true;
            } else if (Objects.equals(row.getScopeType(), ResourceScopeTypeEnum.SELF.getScope())) {
                acc.self = true;
            } else if (Objects.equals(row.getScopeType(), ResourceScopeTypeEnum.CUSTOM.getScope())
                    && row.getResourceId() != null) {
                acc.resourceIds.add(row.getResourceId());
            }
        }
        return grouped;
    }

    private static final class TypeAccumulator {
        private boolean all;
        private boolean self;
        private final Set<Long> resourceIds = new LinkedHashSet<>();

        private boolean hasAny() {
            return all || self || !resourceIds.isEmpty();
        }
    }

}
