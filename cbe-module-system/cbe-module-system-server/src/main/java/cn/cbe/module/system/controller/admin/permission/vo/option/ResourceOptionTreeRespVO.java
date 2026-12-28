package cn.cbe.module.system.controller.admin.permission.vo.option;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "管理后台 - 资源选项树节点 Response VO（设计 7.4.2）")
@Data
public class ResourceOptionTreeRespVO {

    @Schema(description = "节点值（资源 ID）", example = "1")
    private Long value;

    @Schema(description = "节点文本", example = "服装")
    private String label;

    @Schema(description = "是否停用", example = "false")
    private Boolean disabled;

    @Schema(description = "子节点")
    private List<ResourceOptionTreeRespVO> children = new ArrayList<>();

}
