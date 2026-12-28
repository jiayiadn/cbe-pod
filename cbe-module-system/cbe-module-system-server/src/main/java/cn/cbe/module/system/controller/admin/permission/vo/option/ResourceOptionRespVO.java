package cn.cbe.module.system.controller.admin.permission.vo.option;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Map;

@Schema(description = "管理后台 - 通用资源选项 Response VO（设计 7.4.4 ResourceOptionVO）")
@Data
public class ResourceOptionRespVO {

    @Schema(description = "选项值（资源 ID）", example = "10001")
    private Long value;

    @Schema(description = "主展示文本（模板渲染）", example = "纯棉T恤-白色M（P10001）")
    private String label;

    @Schema(description = "业务编码", example = "P10001")
    private String code;

    @Schema(description = "副标题", example = "P10001")
    private String secondaryLabel;

    @Schema(description = "是否停用（ids 回显停用项标记）", example = "false")
    private Boolean disabled;

    @Schema(description = "附加字段（仅显式允许的列）")
    private Map<String, Object> extra;

}
