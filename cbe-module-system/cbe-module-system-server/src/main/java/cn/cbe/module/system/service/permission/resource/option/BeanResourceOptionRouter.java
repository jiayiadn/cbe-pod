package cn.cbe.module.system.service.permission.resource.option;

import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.module.system.api.permission.resource.ResourceOptionProvider;
import cn.cbe.module.system.api.permission.resource.ResourceOptionQueryDTO;
import cn.cbe.module.system.api.permission.resource.ResourceOptionRespDTO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionConditionVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionPageRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.option.ResourceOptionTreeRespVO;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * BEAN 来源路由（设计 5.3-3）：收集容器中全部 {@link ResourceOptionProvider} SPI，
 * 优先按 typeCode 匹配 {@link ResourceOptionProvider#getTypeCode()}，
 * 其次按配置 optionApi（Bean 名称）匹配 Spring Bean 名。
 */
@Component
public class BeanResourceOptionRouter {

    private final Map<String, ResourceOptionProvider> providers;

    public BeanResourceOptionRouter(Map<String, ResourceOptionProvider> providers) {
        this.providers = providers;
    }

    /**
     * 解析路由；未找到返回 {@code null}（调用方按 API/未启用处理）。
     */
    public ResourceOptionProvider route(String typeCode, String beanName) {
        if (providers == null || providers.isEmpty()) {
            return null;
        }
        // 1. 显式 Bean 名称
        if (beanName != null && !beanName.isBlank() && providers.containsKey(beanName)) {
            return providers.get(beanName);
        }
        // 2. 按 typeCode
        for (ResourceOptionProvider provider : providers.values()) {
            if (typeCode != null && typeCode.equals(provider.getTypeCode())) {
                return provider;
            }
        }
        return null;
    }

    public ResourceOptionPageRespVO queryPage(ResourceOptionProvider provider, ResourceOptionPageReqVO req) {
        ResourceOptionQueryDTO dto = toQueryDTO(req);
        PageResult<ResourceOptionRespDTO> page = provider.queryOptions(dto);
        ResourceOptionPageRespVO resp = new ResourceOptionPageRespVO();
        resp.setList(toVoList(page.getList()));
        resp.setTotal(page.getTotal());
        return resp;
    }

    public List<ResourceOptionTreeRespVO> listTree(ResourceOptionProvider provider, String typeCode, String keyword) {
        ResourceOptionQueryDTO dto = new ResourceOptionQueryDTO();
        dto.setTypeCode(typeCode);
        dto.setKeyword(keyword);
        List<ResourceOptionRespDTO> list = provider.listTree(dto);
        List<ResourceOptionTreeRespVO> tree = new ArrayList<>();
        if (list != null) {
            for (ResourceOptionRespDTO d : list) {
                ResourceOptionTreeRespVO node = new ResourceOptionTreeRespVO();
                node.setValue(d.getValue());
                node.setLabel(d.getLabel());
                node.setDisabled(d.getDisabled());
                tree.add(node);
            }
        }
        return tree;
    }

    private ResourceOptionQueryDTO toQueryDTO(ResourceOptionPageReqVO req) {
        ResourceOptionQueryDTO dto = new ResourceOptionQueryDTO();
        dto.setTypeCode(req.getTypeCode());
        dto.setPageNo(req.getPageNo());
        dto.setPageSize(req.getPageSize());
        dto.setKeyword(req.getKeyword());
        dto.setParentValue(req.getParentValue());
        dto.setIds(req.getIds());
        dto.setSelectAllMode(req.getSelectAllMode());
        if (req.getConditions() != null) {
            List<ResourceOptionQueryDTO.Condition> cs = new ArrayList<>();
            for (ResourceOptionConditionVO c : req.getConditions()) {
                ResourceOptionQueryDTO.Condition dc = new ResourceOptionQueryDTO.Condition();
                dc.setField(c.getField());
                dc.setValue(c.getValue());
                dc.setOperator(c.getOperator());
                cs.add(dc);
            }
            dto.setConditions(cs);
        }
        return dto;
    }

    private List<ResourceOptionRespVO> toVoList(List<ResourceOptionRespDTO> list) {
        List<ResourceOptionRespVO> result = new ArrayList<>();
        if (list == null) {
            return result;
        }
        for (ResourceOptionRespDTO d : list) {
            ResourceOptionRespVO vo = new ResourceOptionRespVO();
            vo.setValue(d.getValue());
            vo.setLabel(d.getLabel());
            vo.setCode(d.getCode());
            vo.setSecondaryLabel(d.getSecondaryLabel());
            vo.setDisabled(d.getDisabled());
            vo.setExtra(d.getExtra());
            result.add(vo);
        }
        return result;
    }

}
