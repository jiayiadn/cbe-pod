package cn.cbe.module.system.dal.mysql.resource;

import cn.cbe.framework.common.pojo.PageResult;
import cn.cbe.framework.mybatis.core.mapper.BaseMapperX;
import cn.cbe.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.cbe.module.system.controller.admin.resource.vo.ResourceTypePageReqVO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ResourceTypeMapper extends BaseMapperX<ResourceTypeDO> {

    default PageResult<ResourceTypeDO> selectPage(ResourceTypePageReqVO reqVO) {
        return selectPage(reqVO, new LambdaQueryWrapperX<ResourceTypeDO>()
                .and(reqVO.getKeyword() != null && !reqVO.getKeyword().isBlank(), w -> w
                        .like(ResourceTypeDO::getCode, reqVO.getKeyword())
                        .or().like(ResourceTypeDO::getName, reqVO.getKeyword()))
                .eqIfPresent(ResourceTypeDO::getWidgetType, reqVO.getWidgetType())
                .eqIfPresent(ResourceTypeDO::getStatus, reqVO.getStatus())
                .orderByAsc(ResourceTypeDO::getSort)
                .orderByDesc(ResourceTypeDO::getId));
    }

    default ResourceTypeDO selectByCode(String code) {
        return selectOne(ResourceTypeDO::getCode, code);
    }

    default List<ResourceTypeDO> selectListByStatus(Integer status) {
        return selectList(ResourceTypeDO::getStatus, status);
    }

}
