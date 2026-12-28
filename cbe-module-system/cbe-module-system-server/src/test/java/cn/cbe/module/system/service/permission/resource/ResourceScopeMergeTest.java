package cn.cbe.module.system.service.permission.resource;

import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeRespVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import cn.cbe.module.system.service.permission.resource.support.RoleResourceGrantAggregator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RoleResourceGrantAggregator} 纯函数单测（设计第 14 章 ResourceScopeMergeTest）。
 * 覆盖 ALL / CUSTOM / SELF / 多角色并集 / 空配置 / 脏行跳过。
 */
class ResourceScopeMergeTest {

    private RoleResourceGrantDO row(String type, int scopeType, Long resourceId) {
        RoleResourceGrantDO d = new RoleResourceGrantDO();
        d.setRoleId(10L);
        d.setResourceType(type);
        d.setScopeType(scopeType);
        d.setResourceId(resourceId);
        return d;
    }

    @Test
    @DisplayName("ALL 行：all=true 且清空 ID，scopeType=1")
    void testAll() {
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(
                List.of(row("PRODUCT", 1, null)));
        ResourceGrantDTO grant = scope.getGrants().get("PRODUCT");
        assertTrue(grant.getAll());
        assertEquals(1, grant.getScopeType());
        assertTrue(grant.getResourceIds().isEmpty());
    }

    @Test
    @DisplayName("CUSTOM 多行聚合为 ID 集合")
    void testCustom() {
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(
                List.of(row("PRODUCT", 2, 1001L), row("PRODUCT", 2, 1002L)));
        ResourceGrantDTO grant = scope.getGrants().get("PRODUCT");
        assertFalse(grant.getAll());
        assertEquals(Set.of(1001L, 1002L), grant.getResourceIds());
        assertEquals(2, grant.getScopeType());
    }

    @Test
    @DisplayName("SELF 行：self=true，scopeType=3")
    void testSelf() {
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(
                List.of(row("PERSONNEL", 3, null)));
        ResourceGrantDTO grant = scope.getGrants().get("PERSONNEL");
        assertTrue(grant.getSelf());
        assertEquals(3, grant.getScopeType());
    }

    @Test
    @DisplayName("多角色并集：同类型 CUSTOM ID 合并去重")
    void testMultiRoleUnion() {
        List<RoleResourceGrantDO> rows = List.of(
                row("STORE", 2, 1L), row("STORE", 2, 2L), row("STORE", 2, 2L), row("STORE", 2, 3L));
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(rows);
        assertEquals(Set.of(1L, 2L, 3L), scope.getGrants().get("STORE").getResourceIds());
    }

    @Test
    @DisplayName("ALL 优先于 CUSTOM/SELF（脏数据兜底）")
    void testAllWins() {
        List<RoleResourceGrantDO> rows = List.of(
                row("PRODUCT", 2, 1001L), row("PRODUCT", 1, null), row("PRODUCT", 3, null));
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(rows);
        ResourceGrantDTO grant = scope.getGrants().get("PRODUCT");
        assertTrue(grant.getAll());
        assertTrue(grant.getResourceIds().isEmpty());
    }

    @Test
    @DisplayName("空集合 / null / 无有效行：grants 为空（fail-closed）")
    void testEmpty() {
        assertTrue(RoleResourceGrantAggregator.aggregateGrants(null).getGrants().isEmpty());
        assertTrue(RoleResourceGrantAggregator.aggregateGrants(new ArrayList<>()).getGrants().isEmpty());
        // resourceId 为 null 的 CUSTOM 脏行 + 未知 scope 行不产生授权
        ResourceScopeRespDTO scope = RoleResourceGrantAggregator.aggregateGrants(
                List.of(row("PRODUCT", 2, null), row("X", 9, null)));
        assertTrue(scope.getGrants().isEmpty());
    }

    @Test
    @DisplayName("回显 VO 组装：只返回有效类型且携带 roleId")
    void testBuildScopeVOList() {
        List<RoleResourceScopeRespVO> vos = RoleResourceGrantAggregator.buildScopeVOList(10L,
                List.of(row("PRODUCT", 2, 1001L), row("PRODUCT", 2, 1002L), row("STORE", 1, null)));
        assertEquals(2, vos.size());
        RoleResourceScopeRespVO product = vos.stream()
                .filter(v -> "PRODUCT".equals(v.getResourceType())).findFirst().orElseThrow();
        assertEquals(10L, product.getRoleId());
        assertEquals(2, product.getScopeType());
        assertEquals(Set.of(1001L, 1002L), product.getResourceIds());
        RoleResourceScopeRespVO store = vos.stream()
                .filter(v -> "STORE".equals(v.getResourceType())).findFirst().orElseThrow();
        assertEquals(1, store.getScopeType());
        // ALL 回显为空 ID 集合而非 null
        assertNotNull(store.getResourceIds());
        assertTrue(store.getResourceIds().isEmpty());
    }

}
