package cn.cbe.module.system.controller.admin.permission;

import cn.cbe.framework.common.pojo.CommonResult;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionTreeRespVO;
import cn.cbe.module.system.service.permission.resource.option.ResourceOptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.cbe.framework.common.pojo.CommonResult.success;

/**
 * 通用资源选项接口（设计 7.4）。
 *
 * 路径固定在 {@code /system/permission/resource-option} 下以对齐前端 C3 契约；
 * 登录即可访问（授权面板本身另受 assign-role-resource 权限点保护），类型须存在且启用。
 */
@Tag(name = "管理后台 - 通用资源选项")
@RestController
@RequestMapping("/system/permission/resource-option")
@Validated
public class ResourceOptionController {

    @Resource
    private ResourceOptionService resourceOptionService;

    @PostMapping("/page")
    @Operation(summary = "分页/关键字/条件/ids 回显/全选模式 查询资源选项")
    public CommonResult<ResourceOptionPageRespVO> pageOptions(
            @Valid @RequestBody ResourceOptionPageReqVO reqVO) {
        return success(resourceOptionService.optionPage(reqVO));
    }

    @GetMapping("/tree")
    @Operation(summary = "树选项（同表自关联树/BEAN 外部树）")
    @Parameter(name = "typeCode", description = "资源类型编码", required = true, example = "PRODUCT")
    public CommonResult<List<ResourceOptionTreeRespVO>> treeOptions(
            @RequestParam("typeCode") String typeCode,
            @RequestParam(value = "keyword", required = false) String keyword) {
        return success(resourceOptionService.optionTree(typeCode, keyword));
    }

}
