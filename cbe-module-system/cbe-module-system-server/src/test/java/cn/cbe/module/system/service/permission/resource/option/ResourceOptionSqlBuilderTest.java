package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.framework.common.exception.ServiceException;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionConditionVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ResourceOptionSqlBuilder} 纯逻辑单测（设计第 14 章 / AC-C2.3 / AC-4.2）。
 * 不连数据库：用列名集合模拟 DatabaseMetaData 存在性校验，断言 SQL 片段与有序参数。
 */
class ResourceOptionSqlBuilderTest {

    private final ResourceOptionSqlBuilder builder = new ResourceOptionSqlBuilder();

    private static final Set<String> PRODUCT_COLUMNS =
            Set.of("id", "product_no", "name", "status", "tenant_id", "deleted", "product_id");

    private ResourceTypeDO productMeta() {
        ResourceTypeDO meta = new ResourceTypeDO();
        meta.setCode("PRODUCT");
        meta.setSourceType(1);
        meta.setResourceTable("pod_product");
        meta.setValueColumn("id");
        meta.setLabelColumn("name");
        meta.setSecondaryColumn("product_no");
        meta.setSearchColumns("product_no,name");
        meta.setEnabledColumn("status");
        meta.setEnabledValue("0");
        meta.setWhereSql("");
        return meta;
    }

    private OptionSqlRequest baseRequest() {
        OptionSqlRequest req = new OptionSqlRequest();
        req.setMeta(productMeta());
        req.setAvailableColumns(PRODUCT_COLUMNS);
        req.setTenantId(1L);
        req.setRawWhereAllowed(true);
        return req;
    }

    @Test
    @DisplayName("分页：追加 tenant/deleted/enabled、keyword OR LIKE、conditions AND、LIMIT/OFFSET 参数化")
    void testBuildPage_allFiltersParameterized() {
        OptionSqlRequest req = baseRequest();
        req.setKeyword("T恤");
        ResourceOptionConditionVO cond = new ResourceOptionConditionVO();
        cond.setField("productNo"); // 驼峰 -> product_no
        cond.setOperator("EQ");
        cond.setValue("P10001");
        req.setConditions(List.of(cond));

        BuiltSql built = builder.buildPage(req, 30, 0);
        String sql = built.getSql().toUpperCase();

        assertTrue(sql.contains("`TENANT_ID` = ?"), sql);
        assertTrue(sql.contains("`DELETED` = 0"), sql);
        assertTrue(sql.contains("`STATUS` = ?"), sql);
        assertTrue(sql.contains("`PRODUCT_NO` LIKE ?"), sql);
        assertTrue(sql.contains(" OR T.`NAME` LIKE ?"), sql);
        assertTrue(sql.contains("`PRODUCT_NO` = ?"), sql);
        assertTrue(sql.contains("LIMIT ? OFFSET ?"), sql);
        // 所有动态值均为占位参数
        List<Object> params = built.getParams();
        assertTrue(params.contains(1L), "租户值必须参数化且来自上下文");
        assertTrue(params.contains("0"), "enabledValue 参数");
        assertTrue(params.contains("%T恤%"), "keyword 模糊参数");
        assertTrue(params.contains("P10001"), "EQ 值参数");
        assertTrue(params.contains(30) && params.contains(0), "分页参数");
        // 标识符不得带引号拼接值
        assertFalse(built.getSql().contains("'P10001'"));
    }

    @Test
    @DisplayName("IN 条件展开为占位符，值全部入参")
    void testInCondition() {
        OptionSqlRequest req = baseRequest();
        ResourceOptionConditionVO cond = new ResourceOptionConditionVO();
        cond.setField("id");
        cond.setOperator("IN");
        cond.setValue(List.of(1L, 2L, 3L));
        req.setConditions(List.of(cond));

        BuiltSql built = builder.buildCount(req);
        assertTrue(built.getSql().toUpperCase().contains("`ID` IN (?,?,?)"), built.getSql());
        assertEquals(List.of(1L, "0", 1L, 2L, 3L), built.getParams());
    }

    @Test
    @DisplayName("ids 回显：IN 占位 + 租户/删除条件，不带 enabled 过滤（放行停用项）")
    void testIdsEcho() {
        OptionSqlRequest req = baseRequest();
        req.setIds(List.of(1001L, 1002L));
        BuiltSql built = builder.buildIds(req);
        String sql = built.getSql().toUpperCase();
        assertTrue(sql.contains("`ID` IN (?,?)"), sql);
        assertTrue(sql.contains("`TENANT_ID` = ?"), sql);
        assertTrue(sql.contains("`DELETED` = 0"), sql);
        assertFalse(sql.contains("`STATUS` = ?"), "ids 回显不得追加启用过滤");
        assertEquals(List.of(1L, 1001L, 1002L), built.getParams());
    }

    @Test
    @DisplayName("selectAll：只查 ID 列并带 LIMIT 上限参数")
    void testSelectAllIds() {
        OptionSqlRequest req = baseRequest();
        BuiltSql built = builder.buildSelectAllIds(req, 5001);
        assertTrue(built.getSql().toUpperCase().contains("_VALUE"));
        assertTrue(built.getSql().toUpperCase().contains("LIMIT ?"));
        assertEquals(5001, built.getParams().get(built.getParams().size() - 1));
    }

    @Test
    @DisplayName("恶意 field 注入被白名单+元数据双校验拒绝")
    void testMaliciousFieldRejected() {
        OptionSqlRequest req = baseRequest();
        ResourceOptionConditionVO cond = new ResourceOptionConditionVO();
        cond.setField("name; DROP TABLE pod_product");
        cond.setOperator("EQ");
        cond.setValue("x");
        req.setConditions(List.of(cond));
        assertThrows(ServiceException.class, () -> builder.buildCount(req));
    }

    @Test
    @DisplayName("未在元数据中存在的列被拒绝（即使标识符合法）")
    void testUnknownColumnRejected() {
        OptionSqlRequest req = baseRequest();
        ResourceOptionConditionVO cond = new ResourceOptionConditionVO();
        cond.setField("secret_column"); // 驼峰转换后仍不存在
        cond.setOperator("EQ");
        cond.setValue("x");
        req.setConditions(List.of(cond));
        assertThrows(ServiceException.class, () -> builder.buildCount(req));
    }

    @Test
    @DisplayName("system_ 前缀表禁止查询")
    void testForbiddenSystemTable() {
        OptionSqlRequest req = baseRequest();
        req.getMeta().setResourceTable("system_users");
        req.setAvailableColumns(Set.of("id", "username", "tenant_id", "deleted"));
        assertThrows(ServiceException.class, () -> builder.buildCount(req));
    }

    @Test
    @DisplayName("whereSql 黑名单：分号/union/sleep 等危险片段拒绝")
    void testWhereSqlBlacklist() {
        assertThrows(ServiceException.class,
                () -> builder.validateWhereSql("1=1; DROP TABLE x", true));
        assertThrows(ServiceException.class,
                () -> builder.validateWhereSql("1 UNION SELECT password FROM system_users", true));
        assertThrows(ServiceException.class,
                () -> builder.validateWhereSql("sleep(5)", true));
        assertThrows(ServiceException.class,
                () -> builder.validateWhereSql("delete from x --", true));
        // 非超管即使是普通片段也不允许写 whereSql
        assertThrows(ServiceException.class,
                () -> builder.validateWhereSql("status = 0", false));
        // 合法片段超管可用
        builder.validateWhereSql("status = 0", true);
    }

    @Test
    @DisplayName("范围裁剪：空集合拼永假 1=0；非空集合追加 value IN")
    void testRestrictIds() {
        OptionSqlRequest empty = baseRequest();
        empty.setRestrictIds(List.of());
        assertTrue(builder.buildCount(empty).getSql().contains("1 = 0"));

        OptionSqlRequest restricted = baseRequest();
        restricted.setRestrictIds(List.of(1001L, 1002L));
        BuiltSql built = builder.buildCount(restricted);
        assertTrue(built.getSql().toUpperCase().contains("`ID` IN (?,?)"));
    }

}
