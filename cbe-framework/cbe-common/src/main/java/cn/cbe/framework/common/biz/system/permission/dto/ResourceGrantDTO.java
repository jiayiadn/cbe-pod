package cn.cbe.framework.common.biz.system.permission.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.HashSet;
import java.util.Set;

@Schema(description = "RPC 服务 - 单个业务资源类型的授权结果 DTO")
@Data
public class ResourceGrantDTO {

    @Schema(description = "合并后的代表性授权方式：1=全部 2=指定 3=仅本人；判定以 all/self/resourceIds 为准", example = "2")
    private Integer scopeType;

    @Schema(description = "是否可查看该类型的全部资源", requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
    private Boolean all;

    @Schema(description = "是否可查看归属自己的资源", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
    private Boolean self;

    @Schema(description = "可查看的指定资源编号集合（CUSTOM 合并后的并集）", requiredMode = Schema.RequiredMode.REQUIRED, example = "[1001, 1002]")
    private Set<Long> resourceIds;

    public ResourceGrantDTO() {
        this.all = false;
        this.self = false;
        this.resourceIds = new HashSet<>();
    }

}
