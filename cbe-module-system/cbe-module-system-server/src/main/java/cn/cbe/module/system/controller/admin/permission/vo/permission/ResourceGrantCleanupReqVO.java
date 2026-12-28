package cn.cbe.module.system.controller.admin.permission.vo.permission;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Schema(description = "管理后台 - 资源授权清理 Request VO（设计 7.1.6）")
@Data
public class ResourceGrantCleanupReqVO {

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "PRODUCT")
    @NotBlank(message = "资源类型不能为空")
    private String resourceType;

    @Schema(description = "待清理的资源 ID 集合", requiredMode = Schema.RequiredMode.REQUIRED, example = "[10001,10002]")
    @NotEmpty(message = "资源 ID 集合不能为空")
    private List<Long> resourceIds;

    @Schema(description = "模式：DELETE=逻辑删 CUSTOM 授权行；DISABLE=仅审计不清理（默认不清理）",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "DELETE")
    @NotBlank(message = "清理模式不能为空")
    private String mode;

}
