package cn.cbe.module.system.dal.dataobject.permission;

import cn.cbe.framework.tenant.core.db.TenantBaseDO;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色业务资源授权窄表 DO（B′ 方案）
 *
 * 一行一个授权项：
 * <ul>
 *     <li>{@link ResourceScopeTypeEnum#ALL} / {@link ResourceScopeTypeEnum#SELF}：
 *     每个角色 × 资源类型恰好一行状态记录，{@link #resourceId} 为 {@code null}；</li>
 *     <li>{@link ResourceScopeTypeEnum#CUSTOM}：每个资源 ID 一行，{@link #resourceId} 非空。</li>
 * </ul>
 *
 * 一个角色 × 一个类型零行 = 未配置 = fail-closed 无权限。
 * 设计文档 6.2.1。
 */
@TableName("system_role_resource_grant")
@KeySequence("system_role_resource_grant_seq") // 用于 Oracle、PostgreSQL、Kingbase、DB2、H2 数据库的主键自增。MySQL 可不写。
@Data
@EqualsAndHashCode(callSuper = true)
public class RoleResourceGrantDO extends TenantBaseDO {

    /**
     * 编号
     */
    @TableId
    private Long id;
    /**
     * 角色编号（唯一授权主体；本期仅角色侧配置，不做用户直配）
     */
    private Long roleId;
    /**
     * 资源类型编码
     *
     * 例如 PLATFORM / FACTORY / STORE / PERSONNEL / PRODUCT
     */
    private String resourceType;
    /**
     * 授权方式
     *
     * 枚举 {@link ResourceScopeTypeEnum}：1=全部 2=指定 3=仅本人
     */
    private Integer scopeType;
    /**
     * 资源编号
     *
     * 仅 {@link ResourceScopeTypeEnum#CUSTOM} 时每行一个非空 ID；ALL / SELF 为 {@code null}
     */
    private Long resourceId;

}
