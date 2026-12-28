package cn.cbe.module.system.service.permission.resource.support;

import cn.cbe.framework.security.core.util.SecurityFrameworkUtils;
import cn.cbe.module.system.dal.dataobject.permission.RoleDO;
import cn.cbe.module.system.dal.mysql.permission.UserRoleMapper;
import cn.cbe.module.system.enums.permission.RoleCodeEnum;
import cn.cbe.module.system.service.permission.RoleService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资源授权相关的当前操作人身份判定（设计 8.4-1 / 10-3）。
 *
 * 独立组件直接读 UserRoleMapper + RoleService，避免 PermissionService 与
 * 元数据/选项服务之间形成构造期循环依赖。
 */
@Component
public class ResourceGrantGuard {

    @Resource
    private UserRoleMapper userRoleMapper;
    @Resource
    private RoleService roleService;

    /**
     * 当前登录用户的角色 ID 集合；未登录返回空集合。
     */
    public Set<Long> currentRoleIds() {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        if (userId == null) {
            return Collections.emptySet();
        }
        return userRoleMapper.selectListByUserId(userId).stream()
                .map(ur -> ur.getRoleId())
                .collect(Collectors.toSet());
    }

    /**
     * 当前用户是否超级管理员（super_admin 角色）。
     */
    public boolean isCurrentSuperAdmin() {
        Set<Long> roleIds = currentRoleIds();
        return !roleIds.isEmpty() && roleService.hasAnySuperAdmin(roleIds);
    }

    /**
     * 当前用户是否租户管理员（tenant_admin 角色，设计 8.4-1）。
     */
    public boolean isCurrentTenantAdmin() {
        Set<Long> roleIds = currentRoleIds();
        if (roleIds.isEmpty()) {
            return false;
        }
        List<RoleDO> roles = roleService.getRoleListFromCache(roleIds);
        return roles.stream().anyMatch(r -> RoleCodeEnum.TENANT_ADMIN.getCode().equals(r.getCode()));
    }

    /**
     * 越权防护是否跳过：超级管理员或租户管理员（设计 8.4-1）。
     */
    public boolean skipGrantEscalationCheck() {
        return isCurrentSuperAdmin() || isCurrentTenantAdmin();
    }

}
