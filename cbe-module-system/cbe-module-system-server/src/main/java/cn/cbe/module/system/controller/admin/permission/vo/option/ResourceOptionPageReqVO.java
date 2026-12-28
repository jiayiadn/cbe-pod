package cn.cbe.module.system.controller.admin.permission.vo.option;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 通用资源选项分页 Request VO（设计 7.4.1，TS ResourceOptionPageReqVO）。
 * 不继承 PageParam：pageNo/pageSize 给默认值且 pageSize 上限在 Service 按配置裁剪到 200。
 */
@Schema(description = "管理后台 - 通用资源选项分页 Request VO")
@Data
public class ResourceOptionPageReqVO {

    @Schema(description = "资源类型编码", requiredMode = Schema.RequiredMode.REQUIRED, example = "PRODUCT")
    @NotBlank(message = "资源类型编码不能为空")
    private String typeCode;

    @Schema(description = "页码，从 1 开始", example = "1")
    private Integer pageNo = 1;

    @Schema(description = "每页条数，最大 200", example = "30")
    private Integer pageSize = 30;

    @Schema(description = "关键字（searchColumns OR LIKE）")
    private String keyword;

    @Schema(description = "结构化条件（与 keyword 为 AND）")
    private List<ResourceOptionConditionVO> conditions;

    @Schema(description = "级联父值（parentColumn 等值过滤）")
    private Long parentValue;

    @Schema(description = "ids 回显模式：非空时按 ID 集合查询（≤500），忽略分页/其它条件")
    private List<Long> ids;

    @Schema(description = "全选模式：返回当前筛选下全部 ID（allMatchedIds，上限 5000）")
    private Boolean selectAllMode;

}
