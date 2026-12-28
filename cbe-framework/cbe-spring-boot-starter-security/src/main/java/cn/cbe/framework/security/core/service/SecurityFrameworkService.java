package cn.cbe.framework.security.core.service;

/**
 * Security 框架 Service 接口，定义权限相关的校验操作
 *
 * @author 芋道源码
 */
public interface SecurityFrameworkService {

    /**
     * 判断是否有权限
     *
     * @param permission 权限
     * @return 是否
     */
    boolean hasPermission(String permission);

    /**
     * 判断是否有权限，任一一个即可
     *
     * @param permissions 权限
     * @return 是否
     */
    boolean hasAnyPermissions(String... permissions);

    /**
     * 判断是否有角色
     *
     * 注意，角色使用的是 SysRoleDO 的 code 标识
     *
     * @param role 角色
     * @return 是否
     */
    boolean hasRole(String role);

    /**
     * 判断是否有角色，任一一个即可
     *
     * @param roles 角色数组
     * @return 是否
     */
    boolean hasAnyRoles(String... roles);

    /**
     * 判断是否有授权
     *
     * @param scope 授权
     * @return 是否
     */
    boolean hasScope(String scope);

    /**
     * 判断是否有授权范围，任一一个即可
     *
     * @param scope 授权范围数组
     * @return 是否
     */
    boolean hasAnyScopes(String... scope);

    /**
     * 业务资源权限的单对象校验（设计 8.3 / AC-C2.8），供 SpEL
     * {@code @ss.hasResourcePermission('PRODUCT', #id, #ownerUserId)} 使用。
     *
     * 语义与 {@code ResourceDataPermissionRule} 一致：ALL 放行 / CUSTOM 命中资源 ID /
     * SELF 命中归属人 / 其余拒绝；未登录或获取范围异常时 fail-closed 返回 false，不抛 NPE。
     *
     * @param resourceType 资源类型编码，例如 PRODUCT
     * @param resourceId   被访问对象的资源编号（CUSTOM 判定），可为 {@code null}
     * @param ownerUserId  被访问对象的归属人编号（SELF 判定），可为 {@code null}
     * @return 是否可见
     */
    boolean hasResourcePermission(String resourceType, Long resourceId, Long ownerUserId);
}
