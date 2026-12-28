package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionTreeRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePreviewReqVO;

import java.util.List;

/**
 * 通用资源选项服务（设计 5.3 / 7.4）：按 sourceType 路由 TABLE / BEAN / API 三来源。
 */
public interface ResourceOptionService {

    /**
     * 分页 / keyword / conditions / ids 回显 / selectAllMode。
     */
    ResourceOptionPageRespVO optionPage(ResourceOptionPageReqVO reqVO);

    /**
     * 树选项（同表自关联树走 TABLE；外部树走 BEAN）。
     */
    List<ResourceOptionTreeRespVO> optionTree(String typeCode, String keyword);

    /**
     * 配置页「预览选项」：用未保存的配置体直接查询前 N 条（不落库，设计 7.3）。
     */
    ResourceOptionPageRespVO previewOptions(ResourceTypePreviewReqVO reqVO);

}
