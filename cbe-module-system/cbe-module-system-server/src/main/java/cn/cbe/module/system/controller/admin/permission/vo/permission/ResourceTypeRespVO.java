package cn.cbe.module.system.controller.admin.permission.vo.permission;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Schema(description = "管理后台 - 业务资源类型元数据 Response VO")
@Data
public class ResourceTypeRespVO {

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "STORE")
    private String type;

    @Schema(description = "资源类型名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "店铺")
    private String name;

    @Schema(description = "是否支持「全部」", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
    private Boolean supportAll;

    @Schema(description = "是否支持「仅本人」", requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
    private Boolean supportSelf;

    @Schema(description = "排序", requiredMode = Schema.RequiredMode.REQUIRED, example = "30")
    private Integer sort;

}
