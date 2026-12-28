package cn.cbe.module.system.dal.dataobject.resource;

import cn.cbe.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 业务资源类型（权限 Tab）配置 DO（设计 6.2.2，表 {@code system_resource_type}）。
 *
 * JSON 列（queryFields/widgetProps/treeConfig）统一用 String 承载，
 * 由 Service 层用 Jackson 校验/反序列化，减少 TypeHandler 风险。
 */
@TableName("system_resource_type")
@KeySequence("system_resource_type_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class ResourceTypeDO extends TenantBaseDO {

    @TableId
    private Long id;

    /** 维度编码，如 PRODUCT；^[A-Z][A-Z0-9_]{1,63}$，租户内未删除范围唯一（应用层判重） */
    private String code;

    /** 维度名称（Tab 标题） */
    private String name;

    /** 状态：0 启用 1 停用（CommonStatusEnum） */
    private Integer status;

    /** 显示顺序 */
    private Integer sort;

    /** 备注/口径说明 */
    private String remark;

    /** 选项来源：1=动态表 2=HTTP接口 3=Bean */
    private Integer sourceType;

    /** 动态来源表，如 pod_product */
    private String resourceTable;

    /** 选项值列（数值型），默认 id */
    private String valueColumn;

    /** 主展示列 */
    private String labelColumn;

    /** 展示模板，如 {name}（{product_no}） */
    private String labelTemplate;

    /** 副标题列 */
    private String secondaryColumn;

    /** 关键字搜索列，逗号分隔 */
    private String searchColumns;

    /** 结构化查询字段 JSON 数组（String 承载） */
    private String queryFields;

    /** 启用状态列，如 status */
    private String enabledColumn;

    /** 启用状态值，如 0 */
    private String enabledValue;

    /** 固定过滤片段（受限，仅超管可写） */
    private String whereSql;

    /** CHECKBOX/SELECT/TREE_SELECT/TRANSFER/CUSTOM */
    private String widgetType;

    /** 组件属性 JSON（String 承载） */
    private String widgetProps;

    /** 是否允许「全部」 */
    private Boolean supportAll;

    /** 是否允许「仅本人」 */
    private Boolean supportSelf;

    /** 是否允许「指定资源」 */
    private Boolean supportCustom;

    /** 业务表默认归属列，如 product_id */
    private String defaultColumn;

    /** 上级维度编码 */
    private String parentCode;

    /** 来源表上级列，如 platform_id */
    private String parentColumn;

    /** 是否树模式 */
    private Boolean treeEnabled;

    /** 树配置 JSON（String 承载） */
    private String treeConfig;

    /** HTTP 选项接口路径或 Bean 名称 */
    private String optionApi;

    /** 选项是否按调用人资源范围裁剪 */
    private Boolean dataScopeFilter;

    /** 元数据缓存秒数，0 不缓存 */
    private Integer cacheTtlSeconds;

}
