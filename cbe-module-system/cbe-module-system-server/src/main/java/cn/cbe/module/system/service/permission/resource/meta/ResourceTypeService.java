package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableScanReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePageReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePreviewReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypeSaveReqVO;
import cn.cbe.module.system.controller.admin.resource.vo.TableColumnRespVO;

import java.util.List;

/**
 * 资源类型元数据配置 Service（设计 5.4 / 7.3）。
 */
public interface ResourceTypeService {

    PageResult<ResourceTypeRespVO> getResourceTypePage(ResourceTypePageReqVO reqVO);

    ResourceTypeRespVO getResourceType(Long id);

    Long createResourceType(ResourceTypeSaveReqVO createReqVO);

    void updateResourceType(ResourceTypeSaveReqVO updateReqVO);

    void deleteResourceType(Long id);

    void updateResourceTypeStatus(Long id, Integer status);

    /**
     * 主动失效本节点元数据缓存（集群 Pub/Sub 预留）。
     */
    void refreshCache();

    /**
     * JDBC 读取表列结构。
     */
    List<TableColumnRespVO> getTableColumns(String tableName);

    /**
     * 扫描含指定列的非系统业务表。
     */
    List<TableColumnRespVO> scanBindings(ResourceTableScanReqVO reqVO);

    /**
     * 用未保存配置体预览选项（委托选项引擎）。
     */
    ResourceOptionPageRespVO previewOptions(ResourceTypePreviewReqVO reqVO);

}
