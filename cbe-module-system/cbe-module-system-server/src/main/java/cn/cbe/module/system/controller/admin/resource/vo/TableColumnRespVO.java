package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Schema(description = "管理后台 - JDBC 表列元数据 / 扫描结果 Response VO")
@Data
public class TableColumnRespVO {

    @Schema(description = "表名（scan-bindings 场景返回）", example = "pod_product")
    private String tableName;

    @Schema(description = "列名", example = "product_no")
    private String columnName;

    @Schema(description = "JDBC/数据库类型名", example = "varchar")
    private String dataType;

    @Schema(description = "列注释", example = "产品编号")
    private String columnComment;

    @Schema(description = "表注释（scan-bindings 场景返回）", example = "产品表")
    private String tableComment;

    @Schema(description = "是否主键", example = "false")
    private Boolean primaryKey;

    public TableColumnRespVO() {
    }

    public TableColumnRespVO(String columnName, String dataType, String columnComment, Boolean primaryKey) {
        this.columnName = columnName;
        this.dataType = dataType;
        this.columnComment = columnComment;
        this.primaryKey = primaryKey;
    }

}
