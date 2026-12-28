package cn.cbe.module.system.controller.admin.resource;

import cn.cbe.framework.common.pojo.CommonResult;
import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingSaveReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableScanReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePageReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePreviewReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeSaveReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.TableColumnRespVO;
import cn.cbe.module.system.service.permission.resource.meta.ResourceTableBindingService;
import cn.cbe.module.system.service.permission.resource.meta.ResourceTypeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.cbe.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 资源权限配置（元数据中心）")
@RestController
@RequestMapping("/system/resource-type")
@Validated
public class ResourceTypeController {

    @Resource
    private ResourceTypeService resourceTypeService;
    @Resource
    private ResourceTableBindingService resourceTableBindingService;

    @GetMapping("/page")
    @Operation(summary = "获得资源类型分页（含停用）")
    @PreAuthorize("@ss.hasPermission('system:resource-type:query')")
    public CommonResult<PageResult<ResourceTypeRespVO>> getResourceTypePage(@Valid ResourceTypePageReqVO reqVO) {
        return success(resourceTypeService.getResourceTypePage(reqVO));
    }

    @GetMapping("/get")
    @Operation(summary = "获得资源类型详情")
    @Parameter(name = "id", description = "配置编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('system:resource-type:query')")
    public CommonResult<ResourceTypeRespVO> getResourceType(@RequestParam("id") Long id) {
        return success(resourceTypeService.getResourceType(id));
    }

    @PostMapping("/create")
    @Operation(summary = "新增资源类型")
    @PreAuthorize("@ss.hasPermission('system:resource-type:create')")
    public CommonResult<Long> createResourceType(@Valid @RequestBody ResourceTypeSaveReqVO reqVO) {
        return success(resourceTypeService.createResourceType(reqVO));
    }

    @PutMapping("/update")
    @Operation(summary = "修改资源类型（code 不可变）")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<Boolean> updateResourceType(@Valid @RequestBody ResourceTypeSaveReqVO reqVO) {
        resourceTypeService.updateResourceType(reqVO);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除资源类型（引用保护，级联删绑定）")
    @Parameter(name = "id", description = "配置编号", required = true, example = "1024")
    @PreAuthorize("@ss.hasPermission('system:resource-type:delete')")
    public CommonResult<Boolean> deleteResourceType(@RequestParam("id") Long id) {
        resourceTypeService.deleteResourceType(id);
        return success(true);
    }

    @PutMapping("/update-status")
    @Operation(summary = "启停资源类型")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<Boolean> updateResourceTypeStatus(@RequestParam("id") Long id,
                                                          @RequestParam("status") Integer status) {
        resourceTypeService.updateResourceTypeStatus(id, status);
        return success(true);
    }

    @PostMapping("/refresh-cache")
    @Operation(summary = "主动失效本节点元数据缓存")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<Boolean> refreshCache() {
        resourceTypeService.refreshCache();
        return success(true);
    }

    @GetMapping("/table-columns")
    @Operation(summary = "JDBC 读取表列结构")
    @Parameter(name = "tableName", description = "物理表名", required = true, example = "pod_product")
    @PreAuthorize("@ss.hasPermission('system:resource-type:query')")
    public CommonResult<List<TableColumnRespVO>> getTableColumns(@RequestParam("tableName") String tableName) {
        return success(resourceTypeService.getTableColumns(tableName));
    }

    @PostMapping("/scan-bindings")
    @Operation(summary = "扫描含指定列的非系统业务表")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<List<TableColumnRespVO>> scanBindings(@Valid @RequestBody ResourceTableScanReqVO reqVO) {
        return success(resourceTypeService.scanBindings(reqVO));
    }

    @GetMapping("/binding-list")
    @Operation(summary = "获得某类型的业务表绑定列表")
    @Parameter(name = "resourceType", description = "资源类型编码", required = true, example = "PRODUCT")
    @PreAuthorize("@ss.hasPermission('system:resource-type:query')")
    public CommonResult<List<ResourceTableBindingRespVO>> getBindingList(
            @RequestParam("resourceType") String resourceType) {
        return success(resourceTableBindingService.getBindingList(resourceType));
    }

    @PostMapping("/binding-create")
    @Operation(summary = "新增业务表列绑定")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<Long> createBinding(@Valid @RequestBody ResourceTableBindingSaveReqVO reqVO) {
        return success(resourceTableBindingService.createBinding(reqVO));
    }

    @DeleteMapping("/binding-delete")
    @Operation(summary = "删除业务表列绑定")
    @Parameter(name = "id", description = "绑定编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('system:resource-type:update')")
    public CommonResult<Boolean> deleteBinding(@RequestParam("id") Long id) {
        resourceTableBindingService.deleteBinding(id);
        return success(true);
    }

    @PostMapping("/preview-options")
    @Operation(summary = "用未保存配置体预览选项（不落库）")
    @PreAuthorize("@ss.hasPermission('system:resource-type:query')")
    public CommonResult<ResourceOptionPageRespVO> previewOptions(
            @Valid @RequestBody ResourceTypePreviewReqVO reqVO) {
        return success(resourceTypeService.previewOptions(reqVO));
    }

}
