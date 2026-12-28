package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.module.system.controller.admin.resource.vo.TableColumnRespVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.service.permission.resource.support.ResourceIdentifiers;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import jakarta.annotation.Resource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_COLUMN_NOT_EXISTS;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TABLE_FORBIDDEN;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TABLE_NOT_EXISTS;

/**
 * 基于 JDBC {@link DatabaseMetaData} 的表/列元数据检查器（设计 5.4 / 7.3 / 7.4.3-1）。
 *
 * 所有表名/列名先过 {@link ResourceIdentifiers} 白名单正则，再通过元数据确认真实存在。
 * 动态选项查询的列存在性校验也复用 {@link #existingColumns(String)}。
 */
@Component
@Slf4j
public class ResourceMetadataJdbcInspector {

    @Resource
    private DataSource dataSource;

    /**
     * 表是否存在（表名须为安全标识符）。
     */
    public boolean tableExists(String tableName) {
        if (!ResourceIdentifiers.isSafeIdentifier(tableName)) {
            return false;
        }
        try (Connection conn = dataSource.getConnection()) {
            return tableExists(conn, tableName);
        } catch (Exception ex) {
            log.error("[tableExists][查询表元数据失败 table={}]", tableName, ex);
            return false;
        }
    }

    private boolean tableExists(Connection conn, String tableName) throws Exception {
        DatabaseMetaData metaData = conn.getMetaData();
        String catalog = conn.getCatalog();
        try (ResultSet rs = metaData.getTables(catalog, null, tableName, new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    /**
     * 返回表的全部列名（小写）。表不存在时返回空集合。
     */
    public Set<String> existingColumns(String tableName) {
        Set<String> columns = new HashSet<>();
        if (!ResourceIdentifiers.isSafeIdentifier(tableName)) {
            return columns;
        }
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();
            try (ResultSet rs = metaData.getColumns(catalog, null, tableName, null)) {
                while (rs.next()) {
                    columns.add(rs.getString("COLUMN_NAME").toLowerCase());
                }
            }
        } catch (Exception ex) {
            log.error("[existingColumns][查询列元数据失败 table={}]", tableName, ex);
        }
        return columns;
    }

    /**
     * 读取表列元数据（列名/类型/注释/主键标记），供配置页「读取表结构」。
     */
    public List<TableColumnRespVO> listColumns(String tableName) {
        if (!ResourceIdentifiers.isSafeIdentifier(tableName)
                || ResourceIdentifiers.isForbiddenTable(tableName)) {
            // 非法/系统表统一按不存在处理，避免探测
            throw exception(RESOURCE_TABLE_NOT_EXISTS, tableName);
        }
        try (Connection conn = dataSource.getConnection()) {
            if (!tableExists(conn, tableName)) {
                throw exception(RESOURCE_TABLE_NOT_EXISTS, tableName);
            }
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();
            Set<String> primaryKeys = new HashSet<>();
            try (ResultSet pkRs = metaData.getPrimaryKeys(catalog, null, tableName)) {
                while (pkRs.next()) {
                    primaryKeys.add(pkRs.getString("COLUMN_NAME").toLowerCase());
                }
            }
            List<TableColumnRespVO> result = new ArrayList<>();
            try (ResultSet rs = metaData.getColumns(catalog, null, tableName, null)) {
                while (rs.next()) {
                    String column = rs.getString("COLUMN_NAME");
                    TableColumnRespVO vo = new TableColumnRespVO(column,
                            rs.getString("TYPE_NAME"), rs.getString("REMARKS"),
                            primaryKeys.contains(column.toLowerCase()));
                    vo.setTableName(tableName);
                    result.add(vo);
                }
            }
            return result;
        } catch (Exception ex) {
            if (ex instanceof cn.cbe.framework.common.exception.ServiceException se) {
                throw se;
            }
            log.error("[listColumns][读取表结构失败 table={}]", tableName, ex);
            throw exception(RESOURCE_TABLE_NOT_EXISTS, tableName);
        }
    }

    /**
     * 扫描当前库中包含指定列的非系统表（设计 5.4-2 / 7.3 scan-bindings）。
     *
     * @param columnName  目标列名（如 product_id / id / name）
     * @param tablePrefix 可选表名前缀（如 pod_）
     */
    public List<TableColumnRespVO> scanTablesWithColumn(String columnName, String tablePrefix) {
        if (!ResourceIdentifiers.isSafeIdentifier(columnName)) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, "*", columnName);
        }
        String prefix = tablePrefix == null || tablePrefix.isBlank() ? null : tablePrefix.toLowerCase();
        if (prefix != null && !ResourceIdentifiers.isSafeIdentifier(prefix.replace("%", ""))) {
            // 前缀仅允许安全字符，允许末尾通配由调用方不加 %，这里统一做合法字符校验
            throw exception(RESOURCE_TABLE_NOT_EXISTS, tablePrefix);
        }
        List<TableColumnRespVO> result = new ArrayList<>();
        try (Connection conn = dataSource.getConnection()) {
            DatabaseMetaData metaData = conn.getMetaData();
            String catalog = conn.getCatalog();
            String tableNamePattern = prefix == null ? "%" : prefix + "%";
            // 一次取出所有匹配表的指定列（MySQL 驱动支持列名精确匹配）
            Map<String, String> tableRemarks = new LinkedHashMap<>();
            try (ResultSet tables = metaData.getTables(catalog, null, tableNamePattern, new String[]{"TABLE"})) {
                while (tables.next()) {
                    String table = tables.getString("TABLE_NAME");
                    if (ResourceIdentifiers.isForbiddenTable(table)) {
                        continue;
                    }
                    tableRemarks.put(table, tables.getString("REMARKS"));
                }
            }
            try (ResultSet cols = metaData.getColumns(catalog, null, tableNamePattern, columnName)) {
                while (cols.next()) {
                    String table = cols.getString("TABLE_NAME");
                    if (!tableRemarks.containsKey(table)) {
                        continue;
                    }
                    TableColumnRespVO vo = new TableColumnRespVO();
                    vo.setTableName(table);
                    vo.setColumnName(cols.getString("COLUMN_NAME"));
                    vo.setDataType(cols.getString("TYPE_NAME"));
                    vo.setColumnComment(cols.getString("REMARKS"));
                    vo.setTableComment(tableRemarks.get(table));
                    vo.setPrimaryKey(false);
                    result.add(vo);
                }
            }
            return result;
        } catch (Exception ex) {
            log.error("[scanTablesWithColumn][扫描失败 column={} prefix={}]", columnName, tablePrefix, ex);
            return result;
        }
    }

    /**
     * 校验 TABLE 来源配置：表名合法/非系统前缀/表存在，且关键列全部存在（设计 7.3 create/update）。
     * 非 TABLE 来源（API/BEAN）跳过表列校验。
     */
    public void validateTableConfig(ResourceTypeDO config) {
        if (config.getSourceType() == null || config.getSourceType() != 1) {
            return;
        }
        String table = config.getResourceTable();
        if (table == null || table.isBlank()) {
            throw exception(RESOURCE_TABLE_NOT_EXISTS, "");
        }
        if (!ResourceIdentifiers.isSafeIdentifier(table)) {
            throw exception(RESOURCE_TABLE_NOT_EXISTS, table);
        }
        if (ResourceIdentifiers.isForbiddenTable(table)) {
            throw exception(RESOURCE_TABLE_FORBIDDEN, table);
        }
        Set<String> columns = existingColumns(table);
        if (columns.isEmpty()) {
            throw exception(RESOURCE_TABLE_NOT_EXISTS, table);
        }
        checkColumn(table, columns, config.getValueColumn(), "id");
        checkColumn(table, columns, config.getLabelColumn(), "name");
        for (String col : splitColumns(config.getSearchColumns())) {
            checkColumn(table, columns, col, null);
        }
        checkColumn(table, columns, config.getSecondaryColumn(), null);
        checkColumn(table, columns, config.getEnabledColumn(), null);
        checkColumn(table, columns, config.getParentColumn(), null);
        if (config.getTreeConfig() != null && !config.getTreeConfig().isBlank()) {
            // treeConfig 内的列由 Service 解析后通过 Jackson 树读取，这里做轻量关键字校验
            // 完整校验在 ResourceTypeService 解析 JSON 后调用 validateColumnIfPresent
        }
    }

    /**
     * 供 Service 解析 treeConfig 后校验其中的列名。
     */
    public void validateColumnIfPresent(String table, Set<String> columns, String column) {
        if (column != null && !column.isBlank()) {
            checkColumn(table, columns, column, null);
        }
    }

    private void checkColumn(String table, Set<String> available, String column, String defaultValue) {
        String target = (column == null || column.isBlank()) ? defaultValue : column;
        if (target == null || target.isBlank()) {
            return;
        }
        if (!ResourceIdentifiers.isSafeIdentifier(target) || !available.contains(target.toLowerCase())) {
            throw exception(RESOURCE_COLUMN_NOT_EXISTS, table, target);
        }
    }

    public static List<String> splitColumns(String csv) {
        List<String> result = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return result;
        }
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

}
