package cn.cbe.module.system.dal.mysql.resource;

import cn.cbe.framework.mybatis.core.mapper.BaseMapperX;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTableBindingDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ResourceTableBindingMapper extends BaseMapperX<ResourceTableBindingDO> {

    default List<ResourceTableBindingDO> selectListByResourceType(String resourceType) {
        return selectList(new LambdaQueryWrapper<ResourceTableBindingDO>()
                .eq(ResourceTableBindingDO::getResourceType, resourceType)
                .orderByAsc(ResourceTableBindingDO::getTableName)
                .orderByAsc(ResourceTableBindingDO::getColumnName));
    }

    default List<ResourceTableBindingDO> selectListEnabled() {
        return selectList(new LambdaQueryWrapper<ResourceTableBindingDO>()
                .eq(ResourceTableBindingDO::getEnabled, true));
    }

    default ResourceTableBindingDO selectByTypeTableColumn(String resourceType, String tableName, String columnName) {
        return selectOne(new LambdaQueryWrapper<ResourceTableBindingDO>()
                .eq(ResourceTableBindingDO::getResourceType, resourceType)
                .eq(ResourceTableBindingDO::getTableName, tableName)
                .eq(ResourceTableBindingDO::getColumnName, columnName)
                .last("LIMIT 1"));
    }

    /**
     * 逻辑删除由 MyBatis-Plus 逻辑删除插件接管（update deleted=1）
     */
    default void deleteByResourceType(String resourceType) {
        delete(new LambdaQueryWrapper<ResourceTableBindingDO>()
                .eq(ResourceTableBindingDO::getResourceType, resourceType));
    }

}
