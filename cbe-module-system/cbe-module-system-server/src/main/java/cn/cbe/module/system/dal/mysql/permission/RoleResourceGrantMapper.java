package cn.cbe.module.system.dal.mysql.permission;

import cn.cbe.framework.mybatis.core.mapper.BaseMapperX;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface RoleResourceGrantMapper extends BaseMapperX<RoleResourceGrantDO> {

    default List<RoleResourceGrantDO> selectListByRoleId(Long roleId) {
        return selectList(RoleResourceGrantDO::getRoleId, roleId);
    }

    default List<RoleResourceGrantDO> selectListByRoleIds(Collection<Long> roleIds) {
        return selectList(RoleResourceGrantDO::getRoleId, roleIds);
    }

    default List<RoleResourceGrantDO> selectListByRoleIdAndType(Long roleId, String resourceType) {
        return selectList(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getRoleId, roleId)
                .eq(RoleResourceGrantDO::getResourceType, resourceType));
    }

    /**
     * 统计某资源类型的有效授权行数（删除引用保护，设计 5.4）。
     * 租户/逻辑删除条件由插件自动追加。
     */
    default Long selectCountByResourceType(String resourceType) {
        return selectCount(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getResourceType, resourceType));
    }

    /**
     * 反查（设计 7.1.5）：被直接 CUSTOM 授予指定资源 ID 的去重角色 ID。
     */
    default List<Long> selectCustomRoleIdsByResource(String resourceType, Long resourceId) {
        return selectList(new LambdaQueryWrapper<RoleResourceGrantDO>()
                        .select(RoleResourceGrantDO::getRoleId)
                        .eq(RoleResourceGrantDO::getResourceType, resourceType)
                        .eq(RoleResourceGrantDO::getScopeType, 2)
                        .eq(RoleResourceGrantDO::getResourceId, resourceId))
                .stream().map(RoleResourceGrantDO::getRoleId).distinct().toList();
    }

    /**
     * 反查（设计 7.1.5）：对该类型拥有 ALL 状态行（scope_type=1, resource_id IS NULL）的角色 ID。
     */
    default List<Long> selectAllRoleIdsByType(String resourceType) {
        return selectList(new LambdaQueryWrapper<RoleResourceGrantDO>()
                        .select(RoleResourceGrantDO::getRoleId)
                        .eq(RoleResourceGrantDO::getResourceType, resourceType)
                        .eq(RoleResourceGrantDO::getScopeType, 1)
                        .isNull(RoleResourceGrantDO::getResourceId))
                .stream().map(RoleResourceGrantDO::getRoleId).distinct().toList();
    }

    /**
     * 治理清理（设计 7.1.6）：按 type + resourceIds 逻辑删 CUSTOM 行。
     * 调用方负责先 distinct roleId 用于缓存 evict；本方法不触碰 ALL/SELF 状态行。
     */
    default void deleteCustomByTypeAndResourceIds(String resourceType, Collection<Long> resourceIds) {
        delete(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getResourceType, resourceType)
                .eq(RoleResourceGrantDO::getScopeType, 2)
                .in(RoleResourceGrantDO::getResourceId, resourceIds));
    }

    /**
     * 治理清理前先查出受影响的去重角色 ID（设计 7.1.6：先 SELECT DISTINCT role_id 再删）。
     */
    default List<Long> selectCustomRoleIdsByTypeAndResourceIds(String resourceType,
                                                               Collection<Long> resourceIds) {
        return selectList(new LambdaQueryWrapper<RoleResourceGrantDO>()
                        .select(RoleResourceGrantDO::getRoleId)
                        .eq(RoleResourceGrantDO::getResourceType, resourceType)
                        .eq(RoleResourceGrantDO::getScopeType, 2)
                        .in(RoleResourceGrantDO::getResourceId, resourceIds))
                .stream().map(RoleResourceGrantDO::getRoleId).distinct().toList();
    }

    /**
     * 行级 diff（设计 7.1.2-6）：精确逻辑删某角色某类型下指定资源 ID 的 CUSTOM 行。
     */
    default void deleteCustomByRoleTypeAndResourceIds(Long roleId, String resourceType,
                                                      Collection<Long> resourceIds) {
        delete(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getRoleId, roleId)
                .eq(RoleResourceGrantDO::getResourceType, resourceType)
                .eq(RoleResourceGrantDO::getScopeType, 2)
                .in(RoleResourceGrantDO::getResourceId, resourceIds));
    }

    /**
     * 物理删除条件由逻辑删除插件接管（update deleted=1）
     */
    default void deleteByRoleId(Long roleId) {
        delete(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getRoleId, roleId));
    }

    default void deleteByRoleIdAndType(Long roleId, String resourceType) {
        delete(new LambdaQueryWrapper<RoleResourceGrantDO>()
                .eq(RoleResourceGrantDO::getRoleId, roleId)
                .eq(RoleResourceGrantDO::getResourceType, resourceType));
    }

}
