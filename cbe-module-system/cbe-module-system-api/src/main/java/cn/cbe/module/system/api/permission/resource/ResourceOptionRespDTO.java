package cn.cbe.module.system.api.permission.resource;

import lombok.Data;

import java.io.Serializable;
import java.util.Map;

/**
 * 通用资源选项 Response DTO（{@link ResourceOptionProvider} SPI 出参）。
 *
 * 与设计 7.4.4 TS {@code ResourceOptionVO} 对齐：
 * {@code { value, label, code?, secondaryLabel?, disabled?, extra? }}。
 */
@Data
public class ResourceOptionRespDTO implements Serializable {

    /**
     * 选项值（资源 ID，统一 Long；与 system_role_resource_grant.resource_id 一致）
     */
    private Long value;

    /**
     * 主展示文本（labelTemplate 渲染结果）
     */
    private String label;

    /**
     * 业务编码（可选），例如产品编号 P10001
     */
    private String code;

    /**
     * 副标题（可选）
     */
    private String secondaryLabel;

    /**
     * 是否停用（ids 回显已授权停用项时 disabled=true，仅标记不过滤）
     */
    private Boolean disabled;

    /**
     * 附加字段（仅放配置显式允许的列；一期可为空 Map）
     */
    private Map<String, Object> extra;

}
