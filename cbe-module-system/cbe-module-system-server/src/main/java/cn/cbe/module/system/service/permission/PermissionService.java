package cn.cbe.module.system.service.permission;

import cn.cbe.framework.common.biz.system.permission.dto.DeptDataPermissionRespDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.ResourceGrantCleanupReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceByResourceRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeSaveReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeRespVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleDO;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static java.util.Collections.singleton;

/**
 * 权限 Service 接口
 * <p>
 * 提供用户-角色、角色-菜单、角色-部门的关联权限处理
 *
 * @author 芋道源码
 */
public interface PermissionService {

    /**
     * 判断是否有权限，任一一个即可
     *
     * @param userId      用户编号
     * @param permissions 权限
     * @return 是否
     */
    boolean hasAnyPermissions(Long userId, String... permissions);

    /**
     * 判断是否有角色，任一一个即可
     *
     * @param roles 角色数组
     * @return 是否
     */
    boolean hasAnyRoles(Long userId, String... roles);

    // ========== 角色-菜单的相关方法  ==========

    /**
     * 设置角色菜单
     *
     * @param roleId  角色编号
     * @param menuIds 菜单编号集合
     */
    void assignRoleMenu(Long roleId, Set<Long> menuIds);

    /**
     * 处理角色删除时，删除关联授权数据
     *
     * @param roleId 角色编号
     */
    void processRoleDeleted(Long roleId);

    /**
     * 处理菜单删除时，删除关联授权数据
     *
     * @param menuId 菜单编号
     */
    void processMenuDeleted(Long menuId);

    /**
     * 获得角色拥有的菜单编号集合
     *
     * @param roleId 角色编号
     * @return 菜单编号集合
     */
    default Set<Long> getRoleMenuListByRoleId(Long roleId) {
        return getRoleMenuListByRoleId(singleton(roleId));
    }

    /**
     * 获得角色们拥有的菜单编号集合
     *
     * @param roleIds 角色编号数组
     * @return 菜单编号集合
     */
    Set<Long> getRoleMenuListByRoleId(Collection<Long> roleIds);

    /**
     * 获得拥有指定菜单的角色编号数组，从缓存中获取
     *
     * @param menuId 菜单编号
     * @return 角色编号数组
     */
    Set<Long> getMenuRoleIdListByMenuIdFromCache(Long menuId);

    // ========== 用户-角色的相关方法  ==========

    /**
     * 设置用户角色
     *
     * @param userId  角色编号
     * @param roleIds 角色编号集合
     */
    void assignUserRole(Long userId, Set<Long> roleIds);

    /**
     * 处理用户删除时，删除关联授权数据
     *
     * @param userId 用户编号
     */
    void processUserDeleted(Long userId);

    /**
     * 获得拥有多个角色的用户编号集合
     *
     * @param roleIds 角色编号集合
     * @return 用户编号集合
     */
    Set<Long> getUserRoleIdListByRoleId(Collection<Long> roleIds);

    /**
     * 获得用户拥有的角色编号集合
     *
     * @param userId 用户编号
     * @return 角色编号集合
     */
    Set<Long> getUserRoleIdListByUserId(Long userId);

    /**
     * 获得用户拥有的角色编号集合，从缓存中获取
     *
     * @param userId 用户编号
     * @return 角色编号集合
     */
    Set<Long> getUserRoleIdListByUserIdFromCache(Long userId);

    /**
     * 获得用户拥有的角色，并且这些角色是开启状态的，从缓存中获取
     *
     * @param userId 用户编号
     * @return 用户拥有的角色
     */
    List<RoleDO> getEnableUserRoleListByUserIdFromCache(Long userId);

    // ========== 用户-部门的相关方法  ==========

    /**
     * 设置角色的数据权限
     *
     * @param roleId           角色编号
     * @param dataScope        数据范围
     * @param dataScopeDeptIds 部门编号数组
     */
    void assignRoleDataScope(Long roleId, Integer dataScope, Set<Long> dataScopeDeptIds);

    /**
     * 获得登陆用户的部门数据权限
     *
     * @param userId 用户编号
     * @return 部门数据权限
     */
    DeptDataPermissionRespDTO getDeptDataPermission(Long userId);

    // ========== 角色-业务资源权限的相关方法  ==========

    /**
     * 获得角色的业务资源权限配置（按资源类型分组组装）
     *
     * @param roleId 角色编号
     * @return 已存在配置的资源类型授权列表；零行类型不返回（前端用元数据补 NONE）
     */
    List<RoleResourceScopeRespVO> getRoleResourceScopeList(Long roleId);

    /**
     * 全量设置角色的业务资源权限（设计 7.1.2 完整版）。
     *
     * 全量替换语义：未出现在 {@code scopes} 中的<b>启用类型</b>视为未配置并删除旧授权；
     * 已停用且本次未提交的类型保留旧行（9.6）。内含类型启用/上限/ID 存在性/越权子集校验、
     * 行级 diff 落库与缓存失效。
     *
     * @param roleId             角色编号
     * @param scopes             各资源类型授权配置
     * @param expectedUpdateTime 前端打开面板时记录的角色 updateTime（可空；非空时做乐观锁比对，9.9）
     */
    void assignRoleResourceScope(Long roleId, List<RoleResourceScopeSaveReqVO> scopes,
                                 LocalDateTime expectedUpdateTime);

    /**
     * 按资源反查授权角色（设计 7.1.5）：CUSTOM 直接授予 + ALL 状态行分组返回。
     */
    RoleResourceByResourceRespVO listRoleIdsByResource(String resourceType, Long resourceId);

    /**
     * 资源删除/停用的授权清理（设计 7.1.6）：DELETE 逻辑删 CUSTOM 行并逐角色 evict；
     * DISABLE 仅审计不清理；不触碰 ALL/SELF。
     */
    void cleanupGrants(ResourceGrantCleanupReqVO reqVO);

    /**
     * 获得用户合并后的业务资源权限聚合结果（多角色并集；超管全部 ALL）
     *
     * @param userId 用户编号
     * @return 聚合结果；无任何授权时 grants 为空 Map（fail-closed，不是 ALL）
     */
    ResourceScopeRespDTO getUserResourceScope(Long userId);

}
