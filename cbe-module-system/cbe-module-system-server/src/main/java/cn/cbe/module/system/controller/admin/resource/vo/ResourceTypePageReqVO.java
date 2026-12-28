package cn.cbe.module.system.controller.admin.resource.vo;

import cn.cbe.framework.common.pojo.PageParam;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Schema(description = "管理后台 - 资源类型分页 Request VO")
@Data
@EqualsAndHashCode(callSuper = true)
public class ResourceTypePageReqVO extends PageParam {

    @Schema(description = "维度名称/编码模糊", example = "产品")
    private String keyword;

    @Schema(description = "展示组件", example = "CHECKBOX")
    private String widgetType;

    @Schema(description = "状态：0 启用 1 停用", example = "0")
    private Integer status;

}
