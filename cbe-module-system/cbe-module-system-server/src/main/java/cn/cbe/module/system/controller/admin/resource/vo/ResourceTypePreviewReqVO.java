package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用「未保存的配置体」直接预览选项 Request VO（设计 7.3 preview-options / 5.4-3）。
 * 继承 SaveReqVO 携带完整配置（不落库），再附分页/关键字参数。
 */
@Schema(description = "管理后台 - 资源类型预览选项 Request VO")
@Data
@EqualsAndHashCode(callSuper = true)
public class ResourceTypePreviewReqVO extends ResourceTypeSaveReqVO {

    @Schema(description = "页码，从 1 开始", example = "1")
    private Integer pageNo = 1;

    @Schema(description = "每页条数（预览默认 20，最大 200）", example = "20")
    private Integer pageSize = 20;

    @Schema(description = "关键字")
    private String keyword;

}
