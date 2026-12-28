package cn.cbe.module.system.controller.admin.permission.vo.permission;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "管理后台 - 赋予角色业务资源权限 Request VO")
@Data
public class PermissionAssignRoleResourceScopeReqVO {

    @Schema(description = "角色编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "角色编号不能为空")
    private Long roleId;

    @Schema(description = "各资源类型的授权配置列表，全量替换；未出现的类型视为取消授权；传空列表表示清空该角色全部资源权限")
    @Valid
    private List<RoleResourceScopeSaveReqVO> scopes;

    @Schema(description = "打开面板时角色的 updateTime（乐观锁，设计 9.9；不传则跳过并发校验）",
            example = "2026-12-27 12:00:00")
    private LocalDateTime expectedUpdateTime;

}
