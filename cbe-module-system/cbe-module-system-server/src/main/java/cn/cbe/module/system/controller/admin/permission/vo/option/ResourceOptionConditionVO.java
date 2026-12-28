package cn.cbe.module.system.controller.admin.permission.vo.option;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Schema(description = "管理后台 - 资源选项结构化查询条件 VO")
@Data
public class ResourceOptionConditionVO {

    @Schema(description = "驼峰字段名（须命中 queryFields.field 或 searchColumns 白名单）",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "productNo")
    private String field;

    @Schema(description = "条件值；operator=IN 时为数组")
    private Object value;

    @Schema(description = "操作符：EQ/LIKE/IN，默认 LIKE", example = "LIKE")
    private String operator;

}
