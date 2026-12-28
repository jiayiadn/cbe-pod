package cn.cbe.module.system.controller.admin.permission.vo.permission;

import cn.cbe.framework.common.validation.InEnum;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.Set;

@Schema(description = "管理后台 - 角色的单个业务资源类型授权 Request VO")
@Data
public class RoleResourceScopeSaveReqVO {

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "STORE")
    @NotBlank(message = "资源类型不能为空")
    private String resourceType;

    @Schema(description = "授权方式：1=全部 2=指定 3=仅本人", requiredMode = Schema.RequiredMode.REQUIRED, example = "2")
    @NotNull(message = "授权方式不能为空")
    @InEnum(value = ResourceScopeTypeEnum.class, message = "授权方式必须是 {value}")
    private Integer scopeType;

    @Schema(description = "指定资源编号集合，scopeType=2 时必填，元素必须为正整数", example = "1001,1002")
    private Set<@Positive(message = "资源编号必须为正整数") Long> resourceIds;

}
