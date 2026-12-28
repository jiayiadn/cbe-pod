package cn.cbe.module.system.dal.dataobject.resource;

import cn.cbe.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 资源类型-业务表列绑定 DO（设计 6.2.3，表 {@code system_resource_table_binding}）。
 * 驱动 {@code ResourceDataPermissionRule} 的 DB 动态绑定来源。
 */
@TableName("system_resource_table_binding")
@KeySequence("system_resource_table_binding_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class ResourceTableBindingDO extends TenantBaseDO {

    @TableId
    private Long id;

    /** 维度编码 code */
    private String resourceType;

    /** 受控业务表，如 pod_order_item */
    private String tableName;

    /** 归属列，如 product_id / owner_user_id */
    private String columnName;

    /** 匹配类型：1=归属列(IN) 2=归属人列(额外支持 SELF) */
    private Integer matchType;

    /** 是否启用 */
    private Boolean enabled;

}
