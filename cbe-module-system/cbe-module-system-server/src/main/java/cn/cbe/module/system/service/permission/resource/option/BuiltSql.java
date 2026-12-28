package cn.cbe.module.system.service.permission.resource.option;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * SQL 构建结果：参数化 SQL + 有序占位参数。
 */
@Data
@AllArgsConstructor
public class BuiltSql {

    private String sql;

    private List<Object> params;

}
