package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.framework.common.util.json.JsonUtils;
import cn.cbe.framework.datapermission.config.ResourcePermissionProperties;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionTreeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceQueryFieldVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.service.permission.resource.support.ResourceIdentifiers;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TABLE_NOT_EXISTS;

/**
 * TABLE 来源选项的 JDBC 执行器（设计 5.3-1 / 7.4.3）。
 *
 * 只负责执行 {@link ResourceOptionSqlBuilder} 产出的参数化语句并映射结果；
 * 语句超时 {@code cbe.resource-permission.query-timeout-seconds}（默认 3s，设计 9.16）。
 * 动态查询走原生 JdbcTemplate，不经过 MyBatis 租户/数据权限拦截器，租户条件由 Builder 手工补齐。
 */
@Component
@Slf4j
public class JdbcResourceOptionProvider {

    private static final Pattern TEMPLATE_VAR = Pattern.compile("\\{([a-z_][a-z0-9_]{0,63})}");

    private final JdbcTemplate jdbcTemplate;

    @Resource
    private ResourcePermissionProperties properties;

    public JdbcResourceOptionProvider(DataSource dataSource, ResourcePermissionProperties properties) {
        this.properties = properties;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
        this.jdbcTemplate.setQueryTimeout(properties.getQueryTimeoutSeconds());
        this.jdbcTemplate.setMaxRows(20_000); // 硬保护，正常上限由各查询 limit 控制
    }

    public long count(BuiltSql built) {
        try {
            Long total = jdbcTemplate.queryForObject(built.getSql(), Long.class, built.getParams().toArray());
            return total == null ? 0L : total;
        } catch (BadSqlGrammarException ex) {
            throw translateMissingTable(ex);
        }
    }

    public List<ResourceOptionRespVO> queryOptions(ResourceTypeDO meta, BuiltSql built) {
        try {
            return jdbcTemplate.query(built.getSql(), built.getParams().toArray(), optionRowMapper(meta));
        } catch (BadSqlGrammarException ex) {
            throw translateMissingTable(ex);
        }
    }

    public List<Long> queryIds(BuiltSql built) {
        try {
            return jdbcTemplate.query(built.getSql(), built.getParams().toArray(),
                    (rs, rowNum) -> rs.getLong("_value"));
        } catch (BadSqlGrammarException ex) {
            throw translateMissingTable(ex);
        }
    }

    public List<ResourceOptionTreeRespVO> queryTree(BuiltSql built) {
        try {
            List<ResourceOptionTreeRespVO> flat = jdbcTemplate.query(built.getSql(),
                    built.getParams().toArray(), (rs, rowNum) -> {
                        ResourceOptionTreeRespVO node = new ResourceOptionTreeRespVO();
                        node.setValue(rs.getLong("_value"));
                        node.setLabel(rs.getString("_label"));
                        return node;
                    });
            return flat;
        } catch (BadSqlGrammarException ex) {
            throw translateMissingTable(ex);
        }
    }

    /**
     * 组树：按 _parent 内存组装（builder 已按 value 排序、限制最大行数）。
     */
    public List<ResourceOptionTreeRespVO> assembleTree(List<TreeRow> rows, Long rootValue) {
        Map<Long, ResourceOptionTreeRespVO> nodeMap = new LinkedHashMap<>();
        Map<Long, Long> parentMap = new LinkedHashMap<>();
        for (TreeRow row : rows) {
            ResourceOptionTreeRespVO node = new ResourceOptionTreeRespVO();
            node.setValue(row.value());
            node.setLabel(row.label());
            nodeMap.put(row.value(), node);
            parentMap.put(row.value(), row.parent());
        }
        List<ResourceOptionTreeRespVO> roots = new ArrayList<>();
        for (Map.Entry<Long, ResourceOptionTreeRespVO> e : nodeMap.entrySet()) {
            Long parent = parentMap.get(e.getKey());
            if (parent != null && nodeMap.containsKey(parent) && !parent.equals(e.getKey())
                    && (rootValue == null || !parent.equals(rootValue))) {
                nodeMap.get(parent).getChildren().add(e.getValue());
            } else {
                roots.add(e.getValue());
            }
        }
        return roots;
    }

    /**
     * 树查询返回 value/label/parent 三元组。
     */
    public List<TreeRow> queryTreeRows(BuiltSql built) {
        try {
            return jdbcTemplate.query(built.getSql(), built.getParams().toArray(),
                    (rs, rowNum) -> new TreeRow(rs.getLong("_value"), rs.getString("_label"),
                            readNullableLong(rs, "_parent")));
        } catch (BadSqlGrammarException ex) {
            throw translateMissingTable(ex);
        }
    }

    public record TreeRow(Long value, String label, Long parent) {
    }

    private RowMapper<ResourceOptionRespVO> optionRowMapper(ResourceTypeDO meta) {
        List<ResourceQueryFieldVO> queryFields = parseQueryFields(meta);
        return (rs, rowNum) -> {
            ResourceOptionRespVO vo = new ResourceOptionRespVO();
            vo.setValue(rs.getLong("_value"));
            String rawLabel = safeGetString(rs, "_label");
            String secondary = safeGetString(rs, "_secondary");
            vo.setSecondaryLabel(secondary);
            vo.setCode(secondary);
            // labelTemplate 渲染，否则用主展示列
            String template = meta.getLabelTemplate();
            if (template != null && !template.isBlank()) {
                vo.setLabel(renderTemplate(template, rs));
            } else {
                vo.setLabel(rawLabel);
            }
            // 启用状态：ids 回显时标记停用（不过滤）
            String enabledValue = safeGetString(rs, "_enabled");
            if (meta.getEnabledColumn() != null && enabledValue != null && meta.getEnabledValue() != null) {
                vo.setDisabled(!meta.getEnabledValue().equals(enabledValue));
            } else {
                vo.setDisabled(false);
            }
            // extra 仅放 queryFields 显式声明的字段（设计 10-9）
            if (!queryFields.isEmpty()) {
                Map<String, Object> extra = new LinkedHashMap<>();
                for (ResourceQueryFieldVO f : queryFields) {
                    String column = ResourceIdentifiers.camelToUnderscore(f.getField());
                    String v = safeGetString(rs, column);
                    if (v != null) {
                        extra.put(f.getField(), v);
                    }
                }
                vo.setExtra(extra);
            }
            return vo;
        };
    }

    private String renderTemplate(String template, ResultSet rs) {
        Matcher m = TEMPLATE_VAR.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String col = m.group(1);
            String val = safeGetString(rs, col);
            m.appendReplacement(sb, Matcher.quoteReplacement(val == null ? "" : val));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String safeGetString(ResultSet rs, String column) {
        try {
            int idx = rs.findColumn(column);
            return rs.getString(idx);
        } catch (SQLException ex) {
            return null;
        }
    }

    private static Long readNullableLong(ResultSet rs, String column) {
        try {
            long v = rs.getLong(column);
            return rs.wasNull() ? null : v;
        } catch (SQLException ex) {
            return null;
        }
    }

    private List<ResourceQueryFieldVO> parseQueryFields(ResourceTypeDO meta) {
        if (meta.getQueryFields() == null || meta.getQueryFields().isBlank()) {
            return List.of();
        }
        try {
            return JsonUtils.parseArray(meta.getQueryFields(), ResourceQueryFieldVO.class);
        } catch (Exception ex) {
            return List.of();
        }
    }

    private RuntimeException translateMissingTable(BadSqlGrammarException ex) {
        log.warn("[translateMissingTable][动态选项 SQL 执行失败: {}]", ex.getMessage());
        String table = "?";
        return exception(RESOURCE_TABLE_NOT_EXISTS, table);
    }

}
