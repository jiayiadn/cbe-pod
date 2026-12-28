package cn.cbe.module.system.controller.admin.permission.vo.permission;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Set;

@Schema(description = "管理后台 - 角色业务资源权限 Response VO")
@Data
public class RoleResourceScopeRespVO {

    @Schema(description = "角色编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    private Long roleId;

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "STORE")
    private String resourceType;

    @Schema(description = "授权方式：1=全部 2=指定 3=仅本人", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    private Integer scopeType;

    @Schema(description = "指定资源编号集合", example = "1001,1002")
    private Set<Long> resourceIds;

}
