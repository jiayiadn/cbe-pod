package cn.cbe.module.system.api.permission;

import cn.cbe.framework.common.pojo.CommonResult;
import cn.cbe.framework.common.biz.system.permission.dto.DeptDataPermissionRespDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.module.system.dal.dataobject.permission.RoleDO;
import cn.cbe.module.system.service.permission.PermissionService;
import org.springframework.context.annotation.Primary;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.Set;

import static cn.cbe.framework.common.pojo.CommonResult.success;
import static cn.cbe.framework.common.util.collection.CollectionUtils.convertSet;

@RestController // 提供 RESTful API 接口，给 Feign 调用
@Validated
@Primary // 由于 PermissionCommonApi 的存在，必须声明为 @Primary Bean
public class PermissionApiImpl implements PermissionApi {

    @Resource
    private PermissionService permissionService;

    @Override
    public CommonResult<Set<Long>> getUserRoleIdListByRoleIds(Collection<Long> roleIds) {
        return success(permissionService.getUserRoleIdListByRoleId(roleIds));
    }

    @Override
    public CommonResult<Set<String>> getEnabledUserRoleCodeList(Long userId) {
        return success(convertSet(permissionService.getEnableUserRoleListByUserIdFromCache(userId), RoleDO::getCode));
    }

    @Override
    public CommonResult<Boolean> hasAnyPermissions(Long userId, String... permissions) {
        return success(permissionService.hasAnyPermissions(userId, permissions));
    }

    @Override
    public CommonResult<Boolean> hasAnyRoles(Long userId, String... roles) {
        return success(permissionService.hasAnyRoles(userId, roles));
    }

    @Override
    public CommonResult<DeptDataPermissionRespDTO> getDeptDataPermission(Long userId) {
        return success(permissionService.getDeptDataPermission(userId));
    }

    @Override
    public CommonResult<ResourceScopeRespDTO> getUserResourceScope(Long userId) {
        return success(permissionService.getUserResourceScope(userId));
    }

}
