package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Schema(description = "管理后台 - 业务表扫描 Request VO（设计 5.4）")
@Data
public class ResourceTableScanReqVO {

    @Schema(description = "要扫描的列名（如 product_id / id）",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "product_id")
    @NotBlank(message = "列名不能为空")
    private String columnName;

    @Schema(description = "可选表名前缀过滤", example = "pod_")
    private String tablePrefix;

}
