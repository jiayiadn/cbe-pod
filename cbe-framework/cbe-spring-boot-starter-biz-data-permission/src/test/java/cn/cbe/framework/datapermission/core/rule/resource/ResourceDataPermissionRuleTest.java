package cn.cbe.framework.datapermission.core.rule.resource;

import cn.cbe.framework.common.biz.system.permission.ResourceScopeChecker;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import net.sf.jsqlparser.expression.Expression;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ResourceDataPermissionRule#buildTableExpression} 与 {@link ResourceScopeChecker} 的单元测试。
 *
 * 不依赖 Spring 容器 / 数据库 / 安全上下文：表达式构建被拆为包级纯函数，
 * {@code permissionApi} 在这些用例中不会被使用，故构造规则时传 {@code null}。
 */
class ResourceDataPermissionRuleTest {

    private static final String TABLE = "pod_order";
    private static final Long USER_ID = 100L;

    private final ResourceDataPermissionRule rule = new ResourceDataPermissionRule(null);

    private ResourceScopeRespDTO scopeWith(String type, ResourceGrantDTO grant) {
        ResourceScopeRespDTO scope = new ResourceScopeRespDTO();
        scope.getGrants().put(type, grant);
        return scope;
    }

    private ResourceGrantDTO grantAll() {
        ResourceGrantDTO grant = new ResourceGrantDTO();
        grant.setAll(true);
        grant.setScopeType(1);
        return grant;
    }

    private ResourceGrantDTO grantCustom(Long... ids) {
        ResourceGrantDTO grant = new ResourceGrantDTO();
        grant.setScopeType(2);
        grant.setResourceIds(Set.of(ids));
        return grant;
    }

    private ResourceGrantDTO grantSelf() {
        ResourceGrantDTO grant = new ResourceGrantDTO();
        grant.setScopeType(3);
        grant.setSelf(true);
        return grant;
    }

    @Test
    @DisplayName("ALL：本表绑定类型为 ALL 时不加条件")
    void testAll_returnsNull() {
        rule.addColumn(TABLE, "STORE", "store_id");
        Expression expression = rule.buildTableExpression(TABLE, null, scopeWith("STORE", grantAll()), USER_ID);
        assertNull(expression);
    }

    @Test
    @DisplayName("ALL 最小权限：其他无关类型的 ALL 不释放本表")
    void testUnrelatedAll_doesNotReleaseTable() {
        rule.addColumn(TABLE, "STORE", "store_id");
        // FACTORY 为 ALL，但本表只绑定 STORE 且 STORE 无授权 -> fail-closed
        Expression expression = rule.buildTableExpression(TABLE, null, scopeWith("FACTORY", grantAll()), USER_ID);
        assertEquals("NULL = NULL", expression.toString().toUpperCase());
    }

    @Test
    @DisplayName("CUSTOM：生成 col IN (ids) 条件")
    void testCustom_generatesInExpression() {
        rule.addColumn(TABLE, "STORE", "store_id");
        Expression expression = rule.buildTableExpression(TABLE, null,
                scopeWith("STORE", grantCustom(1001L, 1002L)), USER_ID);
        String sql = expression.toString().toUpperCase();
        assertTrue(sql.contains("IN"), "应包含 IN：" + sql);
        assertTrue(sql.contains("STORE_ID"), "应包含列名：" + sql);
        assertTrue(sql.contains("1001"), "应包含资源 ID 1001：" + sql);
        assertTrue(sql.contains("1002"), "应包含资源 ID 1002：" + sql);
    }

    @Test
    @DisplayName("SELF：仅 owner 绑定列生成 col = userId")
    void testSelf_onOwnerColumn_generatesEquals() {
        rule.addOwnerColumn(TABLE, "PERSONNEL", "owner_user_id");
        Expression expression = rule.buildTableExpression(TABLE, null,
                scopeWith("PERSONNEL", grantSelf()), USER_ID);
        String sql = expression.toString();
        assertTrue(sql.contains("owner_user_id = 100"), "应生成 owner_user_id = 100：" + sql);
    }

    @Test
    @DisplayName("SELF：非 owner 绑定列不生成条件，最终 fail-closed")
    void testSelf_onNonOwnerColumn_noExpression() {
        rule.addColumn(TABLE, "STORE", "store_id"); // owner=false
        Expression expression = rule.buildTableExpression(TABLE, null,
                scopeWith("STORE", grantSelf()), USER_ID);
        assertEquals("NULL = NULL", expression.toString().toUpperCase());
    }

    @Test
    @DisplayName("多维度：CUSTOM 与 SELF 表达式 OR 组合并加括号")
    void testMultipleBinds_orCombinedAndParenthesized() {
        rule.addColumn(TABLE, "STORE", "store_id");
        rule.addOwnerColumn(TABLE, "PERSONNEL", "owner_user_id");

        ResourceScopeRespDTO scope = new ResourceScopeRespDTO();
        scope.getGrants().put("STORE", grantCustom(2001L));
        scope.getGrants().put("PERSONNEL", grantSelf());

        Expression expression = rule.buildTableExpression(TABLE, null, scope, USER_ID);
        String sql = expression.toString();
        assertTrue(sql.startsWith("(") && sql.endsWith(")"), "整体应被括号包裹：" + sql);
        assertTrue(sql.toUpperCase().contains(" OR "), "应包含 OR：" + sql);
        assertTrue(sql.contains("store_id IN (2001)"), "应包含门店 IN 条件：" + sql);
        assertTrue(sql.contains("owner_user_id = 100"), "应包含归属人等值条件：" + sql);
    }

    @Test
    @DisplayName("无授权：空 grants 时返回 NULL = NULL 保证查不到数据")
    void testEmptyGrants_failClosed() {
        rule.addColumn(TABLE, "STORE", "store_id");
        Expression expression = rule.buildTableExpression(TABLE, null,
                new ResourceScopeRespDTO(), USER_ID);
        assertEquals("NULL = NULL", expression.toString().toUpperCase());
    }

    @Test
    @DisplayName("未注册表：getTableNames 只包含显式注册的表")
    void testTableNames_onlyRegisteredTables() {
        rule.addColumn("pod_store", "STORE", "id");
        rule.addOwnerColumn(TABLE, "PERSONNEL", "owner_user_id");
        // 重复注册同表同列同类型应去重
        rule.addOwnerColumn(TABLE, "PERSONNEL", "owner_user_id");

        assertEquals(Set.of("pod_store", TABLE), rule.getTableNames());
        // 未注册的表构建时没有任何绑定 -> null（规则工厂本来也不会调用未注册表）
        assertNull(rule.buildTableExpression("unregistered_table", null,
                scopeWith("STORE", grantAll()), USER_ID));
    }

    // ==================== DB Provider 双来源（设计 8.2 / AC-C2.7） ====================

    @Test
    @DisplayName("Provider 动态绑定：仅 provider 注册的表也能生成 IN 条件，且进入 getTableNames")
    void testProviderBinding_generatesExpressionAndTableName() {
        rule.setBindingProvider(() -> Map.of("pod_order",
                List.of(new ColumnBind("STORE", "store_id", false))));

        assertTrue(rule.getTableNames().contains("pod_order"));
        Expression expression = rule.buildTableExpression("pod_order", null,
                scopeWith("STORE", grantCustom(3001L)), USER_ID);
        String sql = expression.toString();
        assertTrue(sql.contains("store_id IN (3001)"), sql);
    }

    @Test
    @DisplayName("双来源合并去重：静态 + provider 相同 table/type/column/owner 不产生重复分支")
    void testStaticAndProviderMerged_dedup() {
        rule.addColumn(TABLE, "STORE", "store_id");
        rule.setBindingProvider(() -> Map.of(TABLE,
                List.of(new ColumnBind("STORE", "store_id", false))));

        assertEquals(Set.of(TABLE), rule.getTableNames());
        Expression expression = rule.buildTableExpression(TABLE, null,
                scopeWith("STORE", grantCustom(1001L)), USER_ID);
        String sql = expression.toString().toUpperCase();
        // 去重后只有一个 store_id IN 分支（无 OR）
        assertTrue(sql.contains("STORE_ID IN (1001)"), sql);
        assertFalse(sql.contains(" OR "), "重复绑定不应产生 OR 分支：" + sql);
    }

    @Test
    @DisplayName("Provider 抛异常：安全降级为静态绑定，不打断 SQL 表达式构建")
    void testProviderException_failSafeToStatic() {
        rule.addColumn(TABLE, "STORE", "store_id");
        rule.setBindingProvider(() -> {
            throw new RuntimeException("mock redis/db down");
        });

        // getTableNames 不抛异常，仍含静态表
        assertEquals(Set.of(TABLE), rule.getTableNames());
        Expression expression = rule.buildTableExpression(TABLE, null,
                scopeWith("STORE", grantCustom(1001L)), USER_ID);
        assertTrue(expression.toString().contains("store_id IN (1001)"));
    }

    @Test
    @DisplayName("总开关 enabled=false：getTableNames 为空集，规则对 SQL 零改写")
    void testDisabledRule_noTableNames() {
        rule.addColumn(TABLE, "STORE", "store_id");
        rule.setEnabled(false);
        assertEquals(Collections.emptySet(), rule.getTableNames());
        assertNull(rule.getExpression(TABLE, null));
    }

    // ==================== ResourceScopeChecker ====================

    @Test
    @DisplayName("Checker：null/缺类型/缺授权 全部 fail-closed")
    void testChecker_failClosedOnMissing() {
        assertFalse(ResourceScopeChecker.isVisible(null, "STORE", 1L, null, USER_ID));
        ResourceScopeRespDTO scope = new ResourceScopeRespDTO();
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", 1L, null, USER_ID));
        scope.getGrants().put("OTHER", grantAll());
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", 1L, null, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "", 1L, null, USER_ID));
    }

    @Test
    @DisplayName("Checker：ALL 放行任意对象")
    void testChecker_all() {
        ResourceScopeRespDTO scope = scopeWith("STORE", grantAll());
        assertTrue(ResourceScopeChecker.isVisible(scope, "STORE", 999L, null, USER_ID));
    }

    @Test
    @DisplayName("Checker：CUSTOM 按资源 ID 命中")
    void testChecker_custom() {
        ResourceScopeRespDTO scope = scopeWith("STORE", grantCustom(1001L));
        assertTrue(ResourceScopeChecker.isVisible(scope, "STORE", 1001L, null, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", 2002L, null, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", null, null, USER_ID));
    }

    @Test
    @DisplayName("Checker：SELF 仅归属人是当前用户时命中")
    void testChecker_self() {
        ResourceScopeRespDTO scope = scopeWith("PERSONNEL", grantSelf());
        assertTrue(ResourceScopeChecker.isVisible(scope, "PERSONNEL", null, USER_ID, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "PERSONNEL", null, 200L, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "PERSONNEL", null, null, USER_ID));
    }

    @Test
    @DisplayName("Checker：CUSTOM 与 SELF 可共存，任一命中即可见")
    void testChecker_combinedCustomAndSelf() {
        ResourceGrantDTO grant = new ResourceGrantDTO();
        grant.setSelf(true);
        grant.setResourceIds(Set.of(1001L));
        ResourceScopeRespDTO scope = scopeWith("STORE", grant);

        assertTrue(ResourceScopeChecker.isVisible(scope, "STORE", 1001L, null, USER_ID));
        assertTrue(ResourceScopeChecker.isVisible(scope, "STORE", 9999L, USER_ID, USER_ID));
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", 9999L, 200L, USER_ID));
        // 空集合安全
        grant.setResourceIds(Collections.emptySet());
        assertFalse(ResourceScopeChecker.isVisible(scope, "STORE", 1001L, null, USER_ID));
    }

}
