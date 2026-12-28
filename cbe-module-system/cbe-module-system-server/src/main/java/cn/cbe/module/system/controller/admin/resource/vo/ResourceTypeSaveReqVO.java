package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 资源类型新增/修改共用 Request VO（设计 7.3 / 附录 A）。
 *
 * create/update 共用：update 时 code 不可变由 Service 校验；code 正则
 * {@code ^[A-Z][A-Z0-9_]{1,63}$}（总长度 2~64，与 DDL varchar(64) 对齐）。
 */
@Schema(description = "管理后台 - 资源类型新增/修改 Request VO")
@Data
public class ResourceTypeSaveReqVO {

    @Schema(description = "编号（修改时必填）", example = "1024")
    private Long id;

    @Schema(description = "维度编码，大写字母/数字/下划线，保存后不可修改",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "PRODUCT")
    @NotBlank(message = "资源类型编码不能为空")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,63}$",
            message = "编码必须以大写字母开头，仅含大写字母/数字/下划线，长度 2~64")
    private String code;

    @Schema(description = "维度名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "产品")
    @NotBlank(message = "维度名称不能为空")
    @Size(max = 64, message = "维度名称长度不能超过 64")
    private String name;

    @Schema(description = "状态：0 启用 1 停用", requiredMode = Schema.RequiredMode.REQUIRED, example = "0")
    @NotNull(message = "状态不能为空")
    private Integer status;

    @Schema(description = "显示顺序", example = "50")
    private Integer sort;

    @Schema(description = "备注/口径说明")
    @Size(max = 500, message = "备注长度不能超过 500")
    private String remark;

    @Schema(description = "选项来源：1=动态表 2=HTTP接口 3=Bean", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    @NotNull(message = "选项来源不能为空")
    private Integer sourceType;

    @Schema(description = "动态来源表", example = "pod_product")
    private String resourceTable;

    @Schema(description = "选项值列（数值型）", example = "id")
    private String valueColumn;

    @Schema(description = "主展示列", example = "name")
    private String labelColumn;

    @Schema(description = "展示模板", example = "{name}（{product_no}）")
    private String labelTemplate;

    @Schema(description = "副标题列", example = "product_no")
    private String secondaryColumn;

    @Schema(description = "关键字搜索列，逗号分隔", example = "product_no,name")
    private String searchColumns;

    @Schema(description = "结构化查询字段数组")
    private List<ResourceQueryFieldVO> queryFields;

    @Schema(description = "启用状态列", example = "status")
    private String enabledColumn;

    @Schema(description = "启用状态值", example = "0")
    private String enabledValue;

    @Schema(description = "固定过滤片段（受限，仅超管可编辑）")
    private String whereSql;

    @Schema(description = "展示组件：CHECKBOX/SELECT/TREE_SELECT/TRANSFER/CUSTOM",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "CHECKBOX")
    @NotBlank(message = "展示组件类型不能为空")
    private String widgetType;

    @Schema(description = "组件属性 JSON 对象")
    private Map<String, Object> widgetProps;

    @Schema(description = "是否允许「全部」", example = "true")
    private Boolean supportAll;

    @Schema(description = "是否允许「仅本人」", example = "false")
    private Boolean supportSelf;

    @Schema(description = "是否允许「指定资源」", example = "true")
    private Boolean supportCustom;

    @Schema(description = "业务表默认归属列", example = "product_id")
    private String defaultColumn;

    @Schema(description = "上级维度编码")
    private String parentCode;

    @Schema(description = "来源表上级列")
    private String parentColumn;

    @Schema(description = "是否树模式", example = "false")
    private Boolean treeEnabled;

    @Schema(description = "树配置 JSON 对象")
    private Map<String, Object> treeConfig;

    @Schema(description = "HTTP 选项接口路径或 Bean 名称")
    private String optionApi;

    @Schema(description = "选项是否按调用人范围裁剪", example = "false")
    private Boolean dataScopeFilter;

    @Schema(description = "元数据缓存秒数，0 不缓存", example = "60")
    private Integer cacheTtlSeconds;

}
