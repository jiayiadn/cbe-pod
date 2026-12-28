package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionConditionVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import lombok.Data;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 动态选项查询的内部请求上下文（Web VO / SPI DTO 最终都转换为本对象）。
 * 由 Service 组装（含租户 ID、列存在性集合、越权裁剪集合等服务端可信数据），
 * {@link ResourceOptionSqlBuilder} 只据此做纯 SQL 构建，不接触 Spring/安全上下文。
 */
@Data
public class OptionSqlRequest {

    /**
     * 已解析的资源类型配置（DB 行或预览临时 DO）
     */
    private ResourceTypeDO meta;

    private String keyword;

    private List<ResourceOptionConditionVO> conditions;

    private Long parentValue;

    /**
     * ids 回显模式的 ID 集合；非空时走 ids SQL（忽略分页/关键字/条件/enabled）
     */
    private List<Long> ids;

    /**
     * 来源表真实存在的列名集合（小写），由 JDBC 元数据检查器提供
     */
    private Set<String> availableColumns;

    /**
     * 当前租户 ID（取自 TenantContextHolder，禁止前端传入）；为 null 时不拼租户条件
     */
    private Long tenantId;

    /**
     * 是否允许拼接 meta.whereSql 原生片段（仅超管；黑名单仍强制校验）
     */
    private boolean rawWhereAllowed;

    /**
     * 调用人可见 ID 裁剪集合（设计 8.5）：
     * null=不裁剪（ALL/开关关闭）；空集合=无可见（拼 1=0）；非空=追加 value IN (...)
     */
    private Collection<Long> restrictIds;

}
