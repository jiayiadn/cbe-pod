package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 资源类型结构化查询字段 VO（设计 5.2 / 附录 A）。
 * 对应 {@code query_fields} JSON 数组元素，也用于选项条件白名单映射。
 */
@Schema(description = "管理后台 - 资源类型查询字段 VO")
@Data
public class ResourceQueryFieldVO {

    @Schema(description = "驼峰字段名（条件入参 field）", requiredMode = Schema.RequiredMode.REQUIRED, example = "productNo")
    private String field;

    @Schema(description = "字段标签", example = "产品编号")
    private String label;

    @Schema(description = "组件：INPUT/SELECT/DATE", example = "INPUT")
    private String component;

    @Schema(description = "操作符：EQ/LIKE/IN", example = "LIKE")
    private String operator;

    @Schema(description = "占位提示", example = "请输入产品编号")
    private String placeholder;

    @Schema(description = "SELECT 可选项")
    private List<Option> options;

    @Schema(description = "查询字段可选项")
    @Data
    public static class Option {

        @Schema(description = "选项标签")
        private String label;

        @Schema(description = "选项值")
        private Object value;

    }

}
