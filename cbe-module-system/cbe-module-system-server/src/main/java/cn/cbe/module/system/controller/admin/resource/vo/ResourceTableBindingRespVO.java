package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

@Schema(description = "管理后台 - 资源类型业务表绑定 Response VO")
@Data
public class ResourceTableBindingRespVO {

    @Schema(description = "编号", example = "1")
    private Long id;

    @Schema(description = "资源类型编码", example = "PRODUCT")
    private String resourceType;

    @Schema(description = "受控业务表", example = "pod_order_item")
    private String tableName;

    @Schema(description = "归属列", example = "product_id")
    private String columnName;

    @Schema(description = "匹配类型：1=归属列 2=归属人列", example = "1")
    private Integer matchType;

    @Schema(description = "是否启用", example = "true")
    private Boolean enabled;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

}
