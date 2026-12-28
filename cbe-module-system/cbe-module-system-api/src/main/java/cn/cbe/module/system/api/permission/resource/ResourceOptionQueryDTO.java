package cn.cbe.module.system.api.permission.resource;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 通用资源选项查询 Request DTO（{@link ResourceOptionProvider} SPI 入参）。
 *
 * 字段与设计 7.4.1 的 {@code ResourceOptionPageReqVO} 对齐，但放在 system-api
 * 供业务模块实现 SPI 时引用，不依赖 system-server 的 Web VO。
 */
@Data
public class ResourceOptionQueryDTO implements Serializable {

    /**
     * 资源类型编码，例如 PRODUCT
     */
    private String typeCode;

    /**
     * 页码，从 1 开始
     */
    private Integer pageNo = 1;

    /**
     * 每页条数（服务端强制 ≤ 200）
     */
    private Integer pageSize = 30;

    /**
     * 关键字（对配置的 searchColumns OR LIKE）
     */
    private String keyword;

    /**
     * 结构化条件
     */
    private List<Condition> conditions;

    /**
     * 级联父值（按 parentColumn 过滤）
     */
    private Long parentValue;

    /**
     * ids 回显模式：非空时按 ID 集合查询（≤ 500）
     */
    private List<Long> ids;

    /**
     * 全选模式：仅返回当前筛选下的全部 ID
     */
    private Boolean selectAllMode;

    /**
     * 结构化查询条件
     */
    @Data
    public static class Condition implements Serializable {

        /**
         * 驼峰字段名（命中 queryFields.field 或 searchColumns 白名单）
         */
        private String field;

        /**
         * 条件值；operator=IN 时为集合
         */
        private Object value;

        /**
         * 操作符：EQ / LIKE / IN，默认 LIKE
         */
        private String operator;

    }

}
