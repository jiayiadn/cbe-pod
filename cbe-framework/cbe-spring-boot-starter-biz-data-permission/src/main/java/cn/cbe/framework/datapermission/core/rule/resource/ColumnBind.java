package cn.cbe.framework.datapermission.core.rule.resource;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 业务资源权限在某张表上的列绑定
 *
 * 一个表可以绑定多个资源维度（例如业务单同时含 store_id 与 owner_user_id），
 * 多个绑定之间按 OR 组合，语义与权限设计文档第 3.4 节一致。
 */
@Data
@AllArgsConstructor
public class ColumnBind {

    /**
     * 资源类型，例如 STORE / PERSONNEL
     */
    private String resourceType;

    /**
     * 物理列名（由后端注册方保证正确，非用户输入）
     */
    private String column;

    /**
     * 是否为归属人列：true 时，SELF 授权会生成 {@code column = 当前用户ID}
     */
    private boolean owner;

}
