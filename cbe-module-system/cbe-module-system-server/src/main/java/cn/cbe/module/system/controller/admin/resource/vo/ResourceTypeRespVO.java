package cn.cbe.module.system.controller.admin.resource.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 资源类型 Response VO。
 *
 * 一个类同时服务：
 * <ul>
 *   <li>角色面板 {@code GET /system/permission/resource-type-list}（设计 7.2，字段只增不改，
 *       以 {@link #type} 作为编码键，对齐 TS ResourceTypeMetaVO）；</li>
 *   <li>配置中心详情/分页 {@code /system/resource-type/*}（额外使用 {@link #id}/{@link #code} 与原始列配置）。</li>
 * </ul>
 */
@Schema(description = "管理后台 - 资源类型 Response VO")
@Data
public class ResourceTypeRespVO {

    @Schema(description = "配置编号（配置中心）", example = "10")
    private Long id;

    @Schema(description = "维度编码（配置中心原始字段）", example = "PRODUCT")
    private String code;

    @Schema(description = "资源类型编码（角色面板契约键，= code）", example = "PRODUCT")
    private String type;

    @Schema(description = "维度名称", example = "产品")
    private String name;

    @Schema(description = "状态：0 启用 1 停用", example = "0")
    private Integer status;

    @Schema(description = "显示顺序", example = "50")
    private Integer sort;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "选项来源：1=TABLE 2=API 3=BEAN", example = "1")
    private Integer sourceType;

    @Schema(description = "动态来源表", example = "pod_product")
    private String resourceTable;

    @Schema(description = "值列", example = "id")
    private String valueColumn;

    @Schema(description = "主展示列", example = "name")
    private String labelColumn;

    @Schema(description = "展示模板")
    private String labelTemplate;

    @Schema(description = "副标题列", example = "product_no")
    private String secondaryColumn;

    @Schema(description = "搜索列（逗号分隔原始串）")
    private String searchColumns;

    @Schema(description = "结构化查询字段（解析后的数组）")
    private List<ResourceQueryFieldVO> queryFields;

    @Schema(description = "启用状态列")
    private String enabledColumn;

    @Schema(description = "启用状态值")
    private String enabledValue;

    @Schema(description = "固定过滤片段")
    private String whereSql;

    @Schema(description = "展示组件", example = "CHECKBOX")
    private String widgetType;

    @Schema(description = "组件属性（解析后的对象）")
    private Map<String, Object> widgetProps;

    @Schema(description = "是否支持「全部」")
    private Boolean supportAll;

    @Schema(description = "是否支持「仅本人」")
    private Boolean supportSelf;

    @Schema(description = "是否支持「指定资源」")
    private Boolean supportCustom;

    @Schema(description = "默认归属列")
    private String defaultColumn;

    @Schema(description = "上级维度编码")
    private String parentCode;

    @Schema(description = "上级列")
    private String parentColumn;

    @Schema(description = "是否树模式")
    private Boolean treeEnabled;

    @Schema(description = "树配置（解析后的对象）")
    private Map<String, Object> treeConfig;

    @Schema(description = "API 路径或 Bean 名称")
    private String optionApi;

    @Schema(description = "选项是否按调用人范围裁剪")
    private Boolean dataScopeFilter;

    @Schema(description = "缓存秒数")
    private Integer cacheTtlSeconds;

    @Schema(description = "更新时间（乐观锁/展示）")
    private LocalDateTime updateTime;

}
