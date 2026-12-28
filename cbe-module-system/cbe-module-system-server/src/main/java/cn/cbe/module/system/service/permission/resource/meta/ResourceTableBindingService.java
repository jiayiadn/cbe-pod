package cn.cbe.module.system.service.permission.resource.meta;

import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingRespVO;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTableBindingSaveReqVO;

import java.util.List;

/**
 * 资源类型-业务表列绑定 Service（设计 5.4-6 / 7.3）。
 */
public interface ResourceTableBindingService {

    List<ResourceTableBindingRespVO> getBindingList(String resourceType);

    Long createBinding(ResourceTableBindingSaveReqVO reqVO);

    void deleteBinding(Long id);

}
