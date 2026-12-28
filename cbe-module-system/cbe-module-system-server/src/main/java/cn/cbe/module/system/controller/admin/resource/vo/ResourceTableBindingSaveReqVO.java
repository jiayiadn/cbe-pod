package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Schema(description = "管理后台 - 资源类型业务表绑定新增 Request VO")
@Data
public class ResourceTableBindingSaveReqVO {

    @Schema(description = "编号（删除时使用）", example = "1")
    private Long id;

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "PRODUCT")
    @NotBlank(message = "资源类型编码不能为空")
    private String resourceType;

    @Schema(description = "受控业务表名", requiredMode = Schema.RequiredMode.REQUIRED, example = "pod_order_item")
    @NotBlank(message = "业务表名不能为空")
    private String tableName;

    @Schema(description = "归属列名", requiredMode = Schema.RequiredMode.REQUIRED, example = "product_id")
    @NotBlank(message = "归属列名不能为空")
    private String columnName;

    @Schema(description = "匹配类型：1=归属列(IN) 2=归属人列(SELF)", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "匹配类型不能为空")
    private Integer matchType;

    @Schema(description = "是否启用", example = "true")
    private Boolean enabled;

}
