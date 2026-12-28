package cn.cbe.module.system.controller.admin.permission.vo.permission;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "管理后台 - 按资源反查授权角色 Response VO（设计 7.1.5）")
@Data
public class RoleResourceByResourceRespVO {

    @Schema(description = "通过 CUSTOM 行被直接授予该资源的角色 ID")
    private List<Long> customRoleIds = new ArrayList<>();

    @Schema(description = "对该资源类型拥有 ALL 状态行的角色 ID（天然包含该资源）")
    private List<Long> allGrantedRoleIds = new ArrayList<>();

}
