package cn.cbe.framework.common.biz.system.permission.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Schema(description = "RPC 服务 - 用户的业务资源权限聚合结果 Response DTO")
@Data
public class ResourceScopeRespDTO {

    /**
     * key = 资源类型，例如 PLATFORM / FACTORY / STORE / PERSONNEL / PRODUCT
     */
    @Schema(description = "各资源类型的授权结果，key 为资源类型编码")
    private Map<String, ResourceGrantDTO> grants;

    public ResourceScopeRespDTO() {
        this.grants = new HashMap<>();
    }

}
