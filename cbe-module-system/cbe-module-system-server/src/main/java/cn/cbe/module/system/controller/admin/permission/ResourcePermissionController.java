package cn.cbe.module.system.controller.admin.permission;

import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.framework.common.pojo.CommonResult;
import cn.cbe.module.system.controller.admin.permission.vo.permission.PermissionAssignRoleResourceScopeReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.ResourceGrantCleanupReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceByResourceRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeRespVO;
import cn.cbe.framework.security.core.util.SecurityFrameworkUtils;
import cn.cbe.module.system.service.permission.PermissionService;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.cbe.framework.common.pojo.CommonResult.success;
import static cn.cbe.framework.common.util.object.BeanUtils.toBean;

@Tag(name = "管理后台 - 业务资源权限")
@RestController
@RequestMapping("/system/permission")
@Validated
public class ResourcePermissionController {

    @Resource
    private PermissionService permissionService;
    @Resource
    private ResourceMetadataResolver resourceMetadataResolver;

    @Operation(summary = "获得角色的业务资源权限配置")
    @Parameter(name = "roleId", description = "角色编号", required = true, example = "2")
    @GetMapping("/get-role-resource-scope")
    @PreAuthorize("@ss.hasPermission('system:permission:assign-role-resource')")
    public CommonResult<List<RoleResourceScopeRespVO>> getRoleResourceScope(@RequestParam("roleId") Long roleId) {
        return success(toBean(permissionService.getRoleResourceScopeList(roleId), RoleResourceScopeRespVO.class));
    }

    @Operation(summary = "赋予角色业务资源权限（全量替换 + 行级 diff）")
    @PostMapping("/assign-role-resource-scope")
    @PreAuthorize("@ss.hasPermission('system:permission:assign-role-resource')")
    public CommonResult<Boolean> assignRoleResourceScope(
            @Valid @RequestBody PermissionAssignRoleResourceScopeReqVO reqVO) {
        permissionService.assignRoleResourceScope(reqVO.getRoleId(), reqVO.getScopes(),
                reqVO.getExpectedUpdateTime());
        return success(true);
    }

    @Operation(summary = "获得全部启用业务资源类型元数据（DB 配置 ∪ 内建枚举合并）")
    @GetMapping("/resource-type-list")
    @PreAuthorize("@ss.hasPermission('system:permission:assign-role-resource')")
    public CommonResult<List<ResourceTypeRespVO>> getResourceTypeList() {
        return success(resourceMetadataResolver.listEnabledMetaVO());
    }

    @Operation(summary = "获得当前登录用户的业务资源权限聚合结果")
    @GetMapping("/get-my-resource-scope")
    public CommonResult<ResourceScopeRespDTO> getMyResourceScope() {
        Long userId = SecurityFrameworkUtils.getLoginUserId();
        return success(permissionService.getUserResourceScope(userId));
    }

    @Operation(summary = "按资源反查授权角色（设计 7.1.5）")
    @GetMapping("/list-role-ids-by-resource")
    @PreAuthorize("@ss.hasPermission('system:permission:assign-role-resource')")
    public CommonResult<RoleResourceByResourceRespVO> listRoleIdsByResource(
            @RequestParam("resourceType") String resourceType,
            @RequestParam("resourceId") Long resourceId) {
        return success(permissionService.listRoleIdsByResource(resourceType, resourceId));
    }

    @Operation(summary = "资源删除/停用的授权清理（设计 7.1.6）")
    @PostMapping("/resource-grant/cleanup")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update') "
            + "or @ss.hasPermission('system:permission:assign-role-resource')")
    public CommonResult<Boolean> cleanupGrants(@Valid @RequestBody ResourceGrantCleanupReqVO reqVO) {
        permissionService.cleanupGrants(reqVO);
        return success(true);
    }

}
