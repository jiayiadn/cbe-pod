package cn.cbe.module.system.controller.admin.permission.vo.option;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 选项分页响应：在 {@code PageResult{list,total}} 契约上只增
 * {@code missingIds/allMatchedIds}（设计 7.4.1 / 7.4.4）。
 * C3 按 {@code res.data.list/res.data.total} 取分页，额外读两个数组。
 */
@Schema(description = "管理后台 - 资源选项分页 Response VO")
@Data
public class ResourceOptionPageRespVO {

    @Schema(description = "当前页选项")
    private List<ResourceOptionRespVO> list = new ArrayList<>();

    @Schema(description = "总量", example = "138")
    private Long total = 0L;

    @Schema(description = "ids 回显模式下未找到（不存在/已删/跨租户）的请求 ID")
    private List<Long> missingIds = new ArrayList<>();

    @Schema(description = "selectAllMode 下当前筛选的全部匹配 ID（上限 5000）；普通分页为 null")
    private List<Long> allMatchedIds;

}
