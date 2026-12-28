package cn.cbe.framework.datapermission.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 业务资源权限（元数据驱动 v2）配置项。
 *
 * 对应设计文档 11.5 灰度开关与降级，前缀 {@code cbe.resource-permission}。
 * 同时被 data-permission 规则层与 system-server 授权/选项服务复用。
 */
@Data
@ConfigurationProperties(prefix = "cbe.resource-permission")
public class ResourcePermissionProperties {

    /**
     * 总开关。false 时 {@code ResourceDataPermissionRule} 不追加任何条件（紧急回滚到接入前行为）。
     */
    private boolean enabled = true;

    /**
     * 是否读取 DB 两张配置表（资源类型 / 表列绑定）。false 时仅用枚举/SPI 与代码 Customizer 绑定（P0 模式）。
     */
    private boolean metadataDbEnabled = true;

    /**
     * 授权保存时是否开启越权子集校验（设计 8.4）。
     */
    private boolean grantEscalationCheck = true;

    /**
     * 选项接口是否全局按调用人自身资源范围裁剪（设计 8.5）。类型级 dataScopeFilter 仍会单独生效。
     */
    private boolean optionScopeFilter = false;

    /**
     * 单个角色 × 单个资源类型 CUSTOM 授权 ID 数量上限（设计 9.8，默认 10000）。
     */
    private int maxIdsPerScope = 10000;

    /**
     * 选项分页 pageSize 硬上限（设计 7.4.3-8，默认 200）。
     */
    private int optionPageSizeMax = 200;

    /**
     * ids 回显模式单次 ID 数量上限（设计 7.4.1，默认 500）。
     */
    private int idsEchoLimit = 500;

    /**
     * 「全选全部匹配」返回 allMatchedIds 的数量上限（设计 9.7，默认 5000）。
     */
    private int selectAllLimit = 5000;

    /**
     * 树查询一次加载的最大行数（设计 7.4.2，默认 5000）。
     */
    private int treeMaxRows = 5000;

    /**
     * 动态选项查询语句超时秒数（设计 9.16，默认 3s）。
     */
    private int queryTimeoutSeconds = 3;

}
