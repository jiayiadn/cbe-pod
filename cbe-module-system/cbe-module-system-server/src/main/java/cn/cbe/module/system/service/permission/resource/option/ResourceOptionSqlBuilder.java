package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionConditionVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.service.permission.resource.support.ResourceIdentifiers;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_COLUMN_NOT_EXISTS;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_WHERE_SQL_FORBIDDEN;

/**
 * 通用选项动态 SQL 构建器（设计 7.4.3 八步规则 / 第 10 章安全）。
 *
 * 纯逻辑、无 Spring 依赖（仅标注 @Component 便于注入），可直接 new 后对 SQL 字符串与参数做单测。
 * 安全底线：
 * <ul>
 *   <li>表名/列名全部匹配 {@link ResourceIdentifiers#IDENTIFIER_PATTERN} 且在 JDBC 元数据列集合中存在，
 *       才以反引号包裹拼入 SQL；</li>
 *   <li>所有值（tenant/deleted 字面量除外）使用 {@code ?} 占位，按序写入 params；</li>
 *   <li>whereSql 原生片段强制黑名单校验且仅超管可写；</li>
 *   <li>tenant_id 条件值由 Service 从 TenantContextHolder 注入，前端无法传入。</li>
 * </ul>
 */
@Component
public class ResourceOptionSqlBuilder {

    /**
     * labelTemplate 占位符 {column}
     */
    private static final Pattern TEMPLATE_VAR = Pattern.compile("\\{([a-z_][a-z0-9_]{0,63})}");

    /**
     * whereSql 危险片段黑名单（设计 10-3，大小写不敏感）
     */
    private static final String[] WHERE_SQL_BLACKLIST = {
            ";", "--", "/*", "*/", "union", "sleep(", "load_file", "into outfile"
    };

    private static final String ALIAS = "t";

    /**
     * count 语句
     */
    public BuiltSql buildCount(OptionSqlRequest req) {
        ResourceTypeDO meta = req.getMeta();
        String table = requireTable(meta, req.getAvailableColumns());
        List<Object> params = new ArrayList<>();
        String where = buildWhere(req, false, params);
        String sql = "SELECT COUNT(*) FROM " + ResourceIdentifiers.quote(table) + " " + ALIAS + where;
        return new BuiltSql(sql, params);
    }

    /**
     * 分页语句（MySQL LIMIT/OFFSET 方言隔离在本方法）
     */
    public BuiltSql buildPage(OptionSqlRequest req, int limit, int offset) {
        ResourceTypeDO meta = req.getMeta();
        Set<String> cols = req.getAvailableColumns();
        String table = requireTable(meta, cols);
        List<Object> params = new ArrayList<>();
        String selectColumns = buildPageSelectColumns(meta, cols);
        String where = buildWhere(req, false, params);
        String orderBy = " ORDER BY " + ALIAS + "." + quoteColumn(cols, meta.getValueColumn(), "id") + " DESC";
        String sql = "SELECT " + selectColumns + " FROM " + ResourceIdentifiers.quote(table) + " " + ALIAS
                + where + orderBy + " LIMIT ? OFFSET ?";
        params.add(limit);
        params.add(offset);
        return new BuiltSql(sql, params);
    }

    /**
     * ids 回显语句：忽略 keyword/conditions/parent/enabled，仅 tenant + deleted + ids。
     */
    public BuiltSql buildIds(OptionSqlRequest req) {
        ResourceTypeDO meta = req.getMeta();
        Set<String> cols = req.getAvailableColumns();
        String table = requireTable(meta, cols);
        List<Object> params = new ArrayList<>();
        String selectColumns = buildPageSelectColumns(meta, cols);
        String where = buildWhere(req, true, params);
        String orderBy = " ORDER BY " + ALIAS + "." + quoteColumn(cols, meta.getValueColumn(), "id") + " DESC";
        String sql = "SELECT " + selectColumns + " FROM " + ResourceIdentifiers.quote(table) + " " + ALIAS
                + where + orderBy;
        return new BuiltSql(sql, params);
    }

    /**
     * selectAllMode：仅查 ID 列，limit 由 Service 按 selectAllLimit+1 传入用于超限探测。
     */
    public BuiltSql buildSelectAllIds(OptionSqlRequest req, int limit) {
        ResourceTypeDO meta = req.getMeta();
        Set<String> cols = req.getAvailableColumns();
        String table = requireTable(meta, cols);
        List<Object> params = new ArrayList<>();
        String valueCol = quoteColumn(cols, meta.getValueColumn(), "id");
        String where = buildWhere(req, false, params);
        String sql = "SELECT " + ALIAS + "." + valueCol + " AS _value FROM "
                + ResourceIdentifiers.quote(table) + " " + ALIAS + where
                + " ORDER BY " + ALIAS + "." + valueCol + " DESC LIMIT ?";
        params.add(limit);
        return new BuiltSql(sql, params);
    }

    /**
     * 树查询：value/label/parent 三列，一次查全表（行数上限由 Service 控制）。
     */
    public BuiltSql buildTree(OptionSqlRequest req, String parentColumn, int limit) {
        ResourceTypeDO meta = req.getMeta();
        Set<String> cols = req.getAvailableColumns();
        String table = requireTable(meta, cols);
        List<Object> params = new ArrayList<>();
        String valueCol = quoteColumn(cols, meta.getValueColumn(), "id");
        String labelCol = quoteColumn(cols, meta.getLabelColumn(), "name");
        String parentCol = quoteColumn(cols, parentColumn, parentColumn);
        String where = buildWhere(req, false, params);
        String sql = "SELECT " + ALIAS + "." + valueCol + " AS _value, "
                + ALIAS + "." + labelCol + " AS _label, "
                + ALIAS + "." + parentCol + " AS _parent FROM "
                + ResourceIdentifiers.quote(table) + " " + ALIAS + where
                + " ORDER BY " + ALIAS + "." + valueCol + " ASC LIMIT ?";
        params.add(limit);
        return new BuiltSql(sql, params);
    }

    // ==================== 内部构建 ====================

    private String buildPageSelectColumns(ResourceTypeDO meta, Set<String> cols) {
        StringBuilder sb = new StringBuilder();
        sb.append(ALIAS).append('.').append(quoteColumn(cols, meta.getValueColumn(), "id")).append(" AS _value, ");
        sb.append(ALIAS).append('.').append(quoteColumn(cols, meta.getLabelColumn(), "name")).append(" AS _label");
        String secondary = trimToNull(meta.getSecondaryColumn());
        if (secondary != null) {
            sb.append(", ").append(ALIAS).append('.').append(requireColumn(cols, secondary)).append(" AS _secondary");
        }
        // 启用状态列一并选出，用于 ids 回显时标记 disabled（不过滤，设计 9.3）
        String enabledCol = trimToNull(meta.getEnabledColumn());
        if (enabledCol != null && cols.contains(enabledCol.toLowerCase())) {
            sb.append(", ").append(ALIAS).append('.').append(ResourceIdentifiers.quote(enabledCol))
                    .append(" AS _enabled");
        }
        // labelTemplate 与 queryFields 引用列选出，供模板渲染与 extra
        Set<String> referenced = new LinkedHashSet<>();
        if (meta.getLabelTemplate() != null) {
            Matcher m = TEMPLATE_VAR.matcher(meta.getLabelTemplate());
            while (m.find()) {
                referenced.add(m.group(1));
            }
        }
        if (meta.getQueryFields() != null) {
            // 轻量提取 "field":"xxx"，避免在此强依赖 JSON 绑定
            Matcher fm = Pattern.compile("\"field\"\\s*:\\s*\"([A-Za-z0-9_]+)\"").matcher(meta.getQueryFields());
            while (fm.find()) {
                referenced.add(ResourceIdentifiers.camelToUnderscore(fm.group(1)));
            }
        }
        for (String ref : referenced) {
            if (cols.contains(ref.toLowerCase())) {
                sb.append(", ").append(ALIAS).append('.').append(ResourceIdentifiers.quote(ref));
            }
        }
        return sb.toString();
    }

    /**
     * 构造 WHERE 子句（以 " WHERE " 开头，无条件时返回空串），并按顺序填充 params。
     *
     * @param echoMode ids 回显模式：仅租户/删除/ids（放行已停用项，设计 9.3）
     */
    private String buildWhere(OptionSqlRequest req, boolean echoMode, List<Object> params) {
        ResourceTypeDO meta = req.getMeta();
        Set<String> cols = req.getAvailableColumns();
        List<String> clauses = new ArrayList<>();

        // 1. 租户列（存在才追加；值来自服务端上下文）
        if (cols.contains("tenant_id") && req.getTenantId() != null) {
            clauses.add(ALIAS + ".`tenant_id` = ?");
            params.add(req.getTenantId());
        }
        // 2. 逻辑删除列
        if (cols.contains("deleted")) {
            clauses.add(ALIAS + ".`deleted` = 0");
        }
        // 3. 启用状态列（ids 回显模式放行停用项，仅在结果标记 disabled）
        if (!echoMode) {
            String enabledCol = trimToNull(meta.getEnabledColumn());
            if (enabledCol != null) {
                clauses.add(ALIAS + "." + requireColumn(cols, enabledCol) + " = ?");
                params.add(meta.getEnabledValue());
            }
        }
        // 4. 固定原生条件（黑名单 + 仅超管）
        String rawWhere = trimToNull(meta.getWhereSql());
        if (rawWhere != null) {
            validateWhereSql(rawWhere, req.isRawWhereAllowed());
            clauses.add("(" + rawWhere + ")");
        }
        if (echoMode) {
            // 6. ids 回显
            List<Long> ids = req.getIds();
            if (ids == null || ids.isEmpty()) {
                clauses.add("1 = 0");
            } else {
                appendInClause(clauses, params, ALIAS + "." + quoteColumn(cols, meta.getValueColumn(), "id"), ids);
            }
            return joinWhere(clauses);
        }
        // 5. keyword OR LIKE
        String keyword = trimToNull(req.getKeyword());
        if (keyword != null) {
            List<String> searchCols = new ArrayList<>();
            if (meta.getSearchColumns() != null) {
                for (String c : meta.getSearchColumns().split(",")) {
                    String t = trimToNull(c);
                    if (t != null && cols.contains(t.toLowerCase())) {
                        searchCols.add(t);
                    }
                }
            }
            if (!searchCols.isEmpty()) {
                List<String> ors = new ArrayList<>();
                for (String c : searchCols) {
                    ors.add(ALIAS + "." + ResourceIdentifiers.quote(c) + " LIKE ?");
                    params.add("%" + escapeLike(keyword) + "%");
                }
                clauses.add("(" + String.join(" OR ", ors) + ")");
            }
        }
        // 6. 结构化 conditions（AND）
        if (req.getConditions() != null) {
            for (ResourceOptionConditionVO condition : req.getConditions()) {
                appendCondition(req, cols, clauses, params, condition);
            }
        }
        // 7. parentValue 级联
        if (req.getParentValue() != null) {
            String parentCol = trimToNull(meta.getParentColumn());
            if (parentCol != null) {
                clauses.add(ALIAS + "." + requireColumn(cols, parentCol) + " = ?");
                params.add(req.getParentValue());
            }
        }
        // 8. 调用者范围裁剪（8.5）：null 不裁剪；空集合永假；非空 IN
        Collection<Long> restrict = req.getRestrictIds();
        if (restrict != null) {
            String valueCol = ALIAS + "." + quoteColumn(cols, meta.getValueColumn(), "id");
            if (restrict.isEmpty()) {
                clauses.add("1 = 0");
            } else {
                appendInClause(clauses, params, valueCol, restrict);
            }
        }
        return joinWhere(clauses);
    }

    private void appendCondition(OptionSqlRequest req, Set<String> cols, List<String> clauses,
                                 List<Object> params, ResourceOptionConditionVO condition) {
        if (condition == null || trimToNull(condition.getField()) == null) {
            return;
        }
        String field = condition.getField().trim();
        // 驼峰转下划线；若本身就是合法列名（下划线）则保持
        String column = ResourceIdentifiers.camelToUnderscore(field);
        if (!cols.contains(column.toLowerCase()) && cols.contains(field.toLowerCase())) {
            column = field;
        }
        // 白名单 + 元数据双校验，拒绝篡改 field
        String quoted = requireColumn(cols, column);
        String operator = condition.getOperator() == null || condition.getOperator().isBlank()
                ? "LIKE" : condition.getOperator().trim().toUpperCase();
        Object value = condition.getValue();
        switch (operator) {
            case "EQ" -> {
                clauses.add(ALIAS + "." + quoted + " = ?");
                params.add(value);
            }
            case "IN" -> {
                Collection<?> values = toCollection(value);
                if (values.isEmpty()) {
                    clauses.add("1 = 0");
                } else {
                    appendInClause(clauses, params, ALIAS + "." + quoted, values);
                }
            }
            case "LIKE" -> {
                clauses.add(ALIAS + "." + quoted + " LIKE ?");
                params.add("%" + escapeLike(value == null ? "" : value.toString()) + "%");
            }
            default -> throw exception(RESOURCE_COLUMN_NOT_EXISTS, req.getMeta().getResourceTable(),
                    field + "?operator=" + operator);
        }
    }

    private void appendInClause(List<String> clauses, List<Object> params, String columnExpr,
                                Collection<?> values) {
        String placeholders = String.join(",", java.util.Collections.nCopies(values.size(), "?"));
        clauses.add(columnExpr + " IN (" + placeholders + ")");
        params.addAll(values);
    }

    @SuppressWarnings("unchecked")
    private Collection<?> toCollection(Object value) {
        if (value instanceof Collection<?> c) {
            return c;
        }
        if (value instanceof Object[] arr) {
            return List.of(arr);
        }
        return value == null ? List.of() : List.of(value);
    }

    private String joinWhere(List<String> clauses) {
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
    }

    private String requireTable(ResourceTypeDO meta, Set<String> cols) {
        String table = trimToNull(meta.getResourceTable());
        if (table == null || !ResourceIdentifiers.isSafeIdentifier(table)
                || ResourceIdentifiers.isForbiddenTable(table)
                || cols == null || cols.isEmpty()) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, table == null ? "" : table, "*");
        }
        return table;
    }

    private String quoteColumn(Set<String> cols, String column, String defaultColumn) {
        String target = trimToNull(column);
        if (target == null) {
            target = defaultColumn;
        }
        return requireColumn(cols, target);
    }

    private String requireColumn(Set<String> cols, String column) {
        if (!ResourceIdentifiers.isSafeIdentifier(column) || cols == null
                || !cols.contains(column.toLowerCase())) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, "*", column);
        }
        return ResourceIdentifiers.quote(column);
    }

    /**
     * whereSql 黑名单校验；非超管（rawAllowed=false）一律拒绝（设计 10-3 / 7.4.3-3）。
     */
    public void validateWhereSql(String whereSql, boolean rawAllowed) {
        if (whereSql == null || whereSql.isBlank()) {
            return;
        }
        if (!rawAllowed) {
            throw exception(RESOURCE_WHERE_SQL_FORBIDDEN);
        }
        String lower = whereSql.toLowerCase();
        for (String bad : WHERE_SQL_BLACKLIST) {
            if (lower.contains(bad)) {
                throw exception(RESOURCE_WHERE_SQL_FORBIDDEN);
            }
        }
    }

    private static String escapeLike(String input) {
        return input.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

}
