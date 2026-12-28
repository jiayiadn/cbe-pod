package cn.cbe.module.system.service.permission.resource.support;

import java.util.regex.Pattern;

/**
 * 动态 SQL 标识符安全工具（设计 7.4.3-1 / 第 10 章）。
 *
 * 表名/列名只允许小写字母、数字、下划线且以字母或下划线开头，长度 ≤ 64。
 * 所有标识符在「正则白名单 + JDBC 元数据存在性」双校验通过后，才允许以反引号包裹拼入 SQL；
 * 值一律走占位符参数，绝不拼接。
 */
public final class ResourceIdentifiers {

    public static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[a-z_][a-z0-9_]{0,63}$");

    /**
     * 禁止 TABLE 来源配置的系统表前缀（设计 10-2）
     */
    private static final String[] FORBIDDEN_TABLE_PREFIXES = {"system_", "infra_"};

    private ResourceIdentifiers() {
    }

    public static boolean isSafeIdentifier(String identifier) {
        return identifier != null && IDENTIFIER_PATTERN.matcher(identifier).matches();
    }

    /**
     * 表名是否为禁止动态读取的系统表（system_/infra_ 前缀，大小写不敏感）。
     */
    public static boolean isForbiddenTable(String tableName) {
        if (tableName == null) {
            return false;
        }
        String lower = tableName.toLowerCase();
        for (String prefix : FORBIDDEN_TABLE_PREFIXES) {
            if (lower.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * MySQL 反引号包裹已通过白名单校验的标识符（白名单内不可能出现反引号，此处仅作统一转义入口）。
     */
    public static String quote(String identifier) {
        return "`" + identifier + "`";
    }

    /**
     * 驼峰字段名转下划线列名（productNo -> product_no）。
     */
    public static String camelToUnderscore(String camel) {
        if (camel == null || camel.isEmpty()) {
            return camel;
        }
        StringBuilder sb = new StringBuilder(camel.length() + 4);
        for (int i = 0; i < camel.length(); i++) {
            char ch = camel.charAt(i);
            if (Character.isUpperCase(ch)) {
                if (i > 0) {
                    sb.append('_');
                }
                sb.append(Character.toLowerCase(ch));
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

}
