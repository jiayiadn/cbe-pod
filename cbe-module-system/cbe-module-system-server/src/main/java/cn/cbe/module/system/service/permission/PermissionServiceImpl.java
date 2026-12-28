package cn.cbe.module.system.service.permission;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.cbe.framework.common.enums.CommonStatusEnum;
import cn.cbe.framework.common.util.collection.CollectionUtils;
import cn.cbe.framework.datapermission.core.annotation.DataPermission;
import cn.cbe.framework.common.biz.system.permission.dto.DeptDataPermissionRespDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.framework.datapermission.config.ResourcePermissionProperties;
import cn.cbe.framework.security.core.util.SecurityFrameworkUtils;
import cn.cbe.module.system.api.permission.resource.ResourceTypeProvider;
import cn.cbe.module.system.controller.admin.permission.vo.permission.ResourceGrantCleanupReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceByResourceRespVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeSaveReqVO;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeRespVO;
import cn.cbe.module.system.dal.dataobject.permission.MenuDO;
import cn.cbe.module.system.dal.dataobject.permission.RoleDO;
import cn.cbe.module.system.dal.dataobject.permission.RoleMenuDO;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import cn.cbe.module.system.dal.dataobject.permission.UserRoleDO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.dal.mysql.permission.RoleMenuMapper;
import cn.cbe.module.system.dal.mysql.permission.RoleResourceGrantMapper;
import cn.cbe.module.system.dal.mysql.permission.UserRoleMapper;
import cn.cbe.module.system.dal.mysql.resource.ResourceTypeMapper;
import cn.cbe.module.system.dal.redis.RedisKeyConstants;
import cn.cbe.module.system.enums.permission.DataScopeEnum;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import cn.cbe.module.system.service.permission.resource.ResourceTypeRegistry;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataResolver;
import cn.cbe.module.system.service.permission.resource.option.ResourceExistenceChecker;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantGuard;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantPersistenceService;
import cn.cbe.module.system.service.permission.resource.support.RoleResourceGrantAggregator;
import cn.cbe.module.system.service.dept.DeptService;
import cn.cbe.module.system.service.user.AdminUserService;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import com.google.common.base.Suppliers;
import com.google.common.collect.Sets;
import com.mzt.logapi.starter.annotation.LogRecord;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.cbe.framework.common.util.json.JsonUtils.toJsonString;
import static cn.cbe.module.system.enums.ErrorCodeConstants.GRANT_RESOURCE_EXCEED_OWN_SCOPE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_GRANT_CONCURRENT_MODIFIED;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_GRANT_MODE_INVALID;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_IDS_NOT_EXIST;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_IDS_EMPTY;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_IDS_EXCEED_LIMIT;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_SELF_NOT_SUPPORTED;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_TYPE_DUPLICATE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_TYPE_INVALID;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_NOT_EXISTS;
import static cn.cbe.module.system.enums.ErrorCodeConstants.ROLE_NOT_EXISTS;

/**
 * 权限 Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Slf4j
public class PermissionServiceImpl implements PermissionService {

    @Resource
    private RoleMenuMapper roleMenuMapper;
    @Resource
    private UserRoleMapper userRoleMapper;
    @Resource
    private RoleResourceGrantMapper roleResourceGrantMapper;

    @Resource
    private RoleService roleService;
    @Resource
    private MenuService menuService;
    @Resource
    private DeptService deptService;
    @Resource
    private AdminUserService userService;
    @Resource
    private ResourceTypeRegistry resourceTypeRegistry;
    @Resource
    private ResourceMetadataResolver resourceMetadataResolver;
    @Resource
    private ResourceTypeMapper resourceTypeMapper;
    @Resource
    private ResourceGrantPersistenceService resourceGrantPersistence;
    @Resource
    private ResourceExistenceChecker resourceExistenceChecker;
    @Resource
    private ResourceGrantGuard resourceGrantGuard;
    @Resource
    private ResourcePermissionProperties resourcePermissionProperties;

    @Override
    public boolean hasAnyPermissions(Long userId, String... permissions) {
        // 如果为空，说明已经有权限
        if (ArrayUtil.isEmpty(permissions)) {
            return true;
        }

        // 获得当前登录的角色。如果为空，说明没有权限
        List<RoleDO> roles = getEnableUserRoleListByUserIdFromCache(userId);
        if (CollUtil.isEmpty(roles)) {
            return false;
        }

        // 情况一：遍历判断每个权限，如果有一满足，说明有权限
        for (String permission : permissions) {
            if (hasAnyPermission(roles, permission)) {
                return true;
            }
        }

        // 情况二：如果是超管，也说明有权限
        return roleService.hasAnySuperAdmin(convertSet(roles, RoleDO::getId));
    }

    /**
     * 判断指定角色，是否拥有该 permission 权限
     *
     * @param roles 指定角色数组
     * @param permission 权限标识
     * @return 是否拥有
     */
    private boolean hasAnyPermission(List<RoleDO> roles, String permission) {
        List<Long> menuIds = menuService.getMenuIdListByPermissionFromCache(permission);
        // 采用严格模式，如果权限找不到对应的 Menu 的话，也认为没有权限
        if (CollUtil.isEmpty(menuIds)) {
            return false;
        }

        // 判断是否有权限
        Set<Long> roleIds = convertSet(roles, RoleDO::getId);
        for (Long menuId : menuIds) {
            // 获得拥有该菜单的角色编号集合
            Set<Long> menuRoleIds = getSelf().getMenuRoleIdListByMenuIdFromCache(menuId);
            // 如果有交集，说明有权限
            if (CollUtil.containsAny(menuRoleIds, roleIds)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean hasAnyRoles(Long userId, String... roles) {
        // 如果为空，说明已经有权限
        if (ArrayUtil.isEmpty(roles)) {
            return true;
        }

        // 获得当前登录的角色。如果为空，说明没有权限
        List<RoleDO> roleList = getEnableUserRoleListByUserIdFromCache(userId);
        if (CollUtil.isEmpty(roleList)) {
            return false;
        }

        // 判断是否有角色
        Set<String> userRoles = convertSet(roleList, RoleDO::getCode);
        return CollUtil.containsAny(userRoles, Sets.newHashSet(roles));
    }

    // ========== 角色-菜单的相关方法  ==========

    @Override
    @DSTransactional // 多数据源，使用 @DSTransactional 保证本地事务，以及数据源的切换
    @Caching(evict = {
            @CacheEvict(value = RedisKeyConstants.MENU_ROLE_ID_LIST,
            allEntries = true),
            @CacheEvict(value = RedisKeyConstants.PERMISSION_MENU_ID_LIST,
            allEntries = true) // allEntries 清空所有缓存，主要一次更新涉及到的 menuIds 较多，反倒批量会更快
    })
    public void assignRoleMenu(Long roleId, Set<Long> menuIds) {
        // 获得角色拥有菜单编号
        Set<Long> dbMenuIds = convertSet(roleMenuMapper.selectListByRoleId(roleId), RoleMenuDO::getMenuId);
        // 计算新增和删除的菜单编号
        Set<Long> menuIdList = CollUtil.emptyIfNull(menuIds);
        Collection<Long> createMenuIds = CollUtil.subtract(menuIdList, dbMenuIds);
        Collection<Long> deleteMenuIds = CollUtil.subtract(dbMenuIds, menuIdList);
        // 执行新增和删除。对于已经授权的菜单，不用做任何处理
        if (CollUtil.isNotEmpty(createMenuIds)) {
            roleMenuMapper.insertBatch(CollectionUtils.convertList(createMenuIds, menuId -> {
                RoleMenuDO entity = new RoleMenuDO();
                entity.setRoleId(roleId);
                entity.setMenuId(menuId);
                return entity;
            }));
        }
        if (CollUtil.isNotEmpty(deleteMenuIds)) {
            roleMenuMapper.deleteListByRoleIdAndMenuIds(roleId, deleteMenuIds);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Caching(evict = {
            @CacheEvict(value = RedisKeyConstants.MENU_ROLE_ID_LIST,
                    allEntries = true), // allEntries 清空所有缓存，此处无法方便获得 roleId 对应的 menu 缓存们
            @CacheEvict(value = RedisKeyConstants.USER_ROLE_ID_LIST,
                    allEntries = true) // allEntries 清空所有缓存，此处无法方便获得 roleId 对应的 user 缓存们
    })
    public void processRoleDeleted(Long roleId) {
        // 标记删除 UserRole
        userRoleMapper.deleteListByRoleId(roleId);
        // 标记删除 RoleMenu
        roleMenuMapper.deleteListByRoleId(roleId);
        // 标记删除角色业务资源授权（设计 9.11）
        roleResourceGrantMapper.deleteByRoleId(roleId);
    }

    @Override
    @CacheEvict(value = RedisKeyConstants.MENU_ROLE_ID_LIST, key = "#menuId")
    public void processMenuDeleted(Long menuId) {
        roleMenuMapper.deleteListByMenuId(menuId);
    }

    @Override
    public Set<Long> getRoleMenuListByRoleId(Collection<Long> roleIds) {
        if (CollUtil.isEmpty(roleIds)) {
            return Collections.emptySet();
        }

        // 如果是管理员的情况下，获取全部菜单编号
        if (roleService.hasAnySuperAdmin(roleIds)) {
            return convertSet(menuService.getMenuList(), MenuDO::getId);
        }
        // 如果是非管理员的情况下，获得拥有的菜单编号
        return convertSet(roleMenuMapper.selectListByRoleId(roleIds), RoleMenuDO::getMenuId);
    }

    @Override
    @Cacheable(value = RedisKeyConstants.MENU_ROLE_ID_LIST, key = "#menuId")
    public Set<Long> getMenuRoleIdListByMenuIdFromCache(Long menuId) {
        return convertSet(roleMenuMapper.selectListByMenuId(menuId), RoleMenuDO::getRoleId);
    }

    // ========== 用户-角色的相关方法  ==========

    @Override
    @DSTransactional // 多数据源，使用 @DSTransactional 保证本地事务，以及数据源的切换
    @CacheEvict(value = RedisKeyConstants.USER_ROLE_ID_LIST, key = "#userId")
    public void assignUserRole(Long userId, Set<Long> roleIds) {
        // 获得角色拥有角色编号
        Set<Long> dbRoleIds = convertSet(userRoleMapper.selectListByUserId(userId),
                UserRoleDO::getRoleId);
        // 计算新增和删除的角色编号
        Set<Long> roleIdList = CollUtil.emptyIfNull(roleIds);
        Collection<Long> createRoleIds = CollUtil.subtract(roleIdList, dbRoleIds);
        Collection<Long> deleteMenuIds = CollUtil.subtract(dbRoleIds, roleIdList);
        // 执行新增和删除。对于已经授权的角色，不用做任何处理
        if (!CollectionUtil.isEmpty(createRoleIds)) {
            userRoleMapper.insertBatch(CollectionUtils.convertList(createRoleIds, roleId -> {
                UserRoleDO entity = new UserRoleDO();
                entity.setUserId(userId);
                entity.setRoleId(roleId);
                return entity;
            }));
        }
        if (!CollectionUtil.isEmpty(deleteMenuIds)) {
            userRoleMapper.deleteListByUserIdAndRoleIdIds(userId, deleteMenuIds);
        }
    }

    @Override
    @CacheEvict(value = RedisKeyConstants.USER_ROLE_ID_LIST, key = "#userId")
    public void processUserDeleted(Long userId) {
        userRoleMapper.deleteListByUserId(userId);
    }

    @Override
    public Set<Long> getUserRoleIdListByUserId(Long userId) {
        return convertSet(userRoleMapper.selectListByUserId(userId), UserRoleDO::getRoleId);
    }

    @Override
    @Cacheable(value = RedisKeyConstants.USER_ROLE_ID_LIST, key = "#userId")
    public Set<Long> getUserRoleIdListByUserIdFromCache(Long userId) {
        return getUserRoleIdListByUserId(userId);
    }

    @Override
    public Set<Long> getUserRoleIdListByRoleId(Collection<Long> roleIds) {
        return convertSet(userRoleMapper.selectListByRoleIds(roleIds), UserRoleDO::getUserId);
    }

    /**
     * 获得用户拥有的角色，并且这些角色是开启状态的
     *
     * @param userId 用户编号
     * @return 用户拥有的角色
     */
    @Override
    public List<RoleDO> getEnableUserRoleListByUserIdFromCache(Long userId) {
        // 获得用户拥有的角色编号
        Set<Long> roleIds = getSelf().getUserRoleIdListByUserIdFromCache(userId);
        // 获得角色数组，并移除被禁用的
        List<RoleDO> roles = roleService.getRoleListFromCache(roleIds);
        roles.removeIf(role -> !CommonStatusEnum.ENABLE.getStatus().equals(role.getStatus()));
        return roles;
    }

    // ========== 用户-部门的相关方法  ==========

    @Override
    public void assignRoleDataScope(Long roleId, Integer dataScope, Set<Long> dataScopeDeptIds) {
        roleService.updateRoleDataScope(roleId, dataScope, dataScopeDeptIds);
    }

    @Override
    @DataPermission(enable = false) // 关闭数据权限，不然就会出现递归获取数据权限的问题
    public DeptDataPermissionRespDTO getDeptDataPermission(Long userId) {
        // 获得用户的角色
        List<RoleDO> roles = getEnableUserRoleListByUserIdFromCache(userId);

        // 如果角色为空，则只能查看自己
        DeptDataPermissionRespDTO result = new DeptDataPermissionRespDTO();
        if (CollUtil.isEmpty(roles)) {
            result.setSelf(true);
            return result;
        }

        // 获得用户的部门编号的缓存，通过 Guava 的 Suppliers 惰性求值，即有且仅有第一次发起 DB 的查询
        Supplier<Long> userDeptId = Suppliers.memoize(() -> userService.getUser(userId).getDeptId());
        // 遍历每个角色，计算
        for (RoleDO role : roles) {
            // 为空时，跳过
            if (role.getDataScope() == null) {
                continue;
            }
            // 情况一，ALL
            if (Objects.equals(role.getDataScope(), DataScopeEnum.ALL.getScope())) {
                result.setAll(true);
                continue;
            }
            // 情况二，DEPT_CUSTOM
            if (Objects.equals(role.getDataScope(), DataScopeEnum.DEPT_CUSTOM.getScope())) {
                CollUtil.addAll(result.getDeptIds(), role.getDataScopeDeptIds());
                // 自定义可见部门时，保证可以看到自己所在的部门。否则，一些场景下可能会有问题。
                // 例如说，登录时，基于 t_user 的 username 查询会可能被 dept_id 过滤掉
                CollectionUtils.addIfNotNull(result.getDeptIds(), userDeptId.get());
                continue;
            }
            // 情况三，DEPT_ONLY
            if (Objects.equals(role.getDataScope(), DataScopeEnum.DEPT_ONLY.getScope())) {
                CollectionUtils.addIfNotNull(result.getDeptIds(), userDeptId.get());
                continue;
            }
            // 情况四，DEPT_DEPT_AND_CHILD
            if (Objects.equals(role.getDataScope(), DataScopeEnum.DEPT_AND_CHILD.getScope())) {
                Long deptId = userDeptId.get();
                // 用户未设置部门，直接跳过；否则 getChildDeptIdListFromCache 走缓存注解会因 null key 报错
                if (deptId == null) {
                    continue;
                }
                CollUtil.addAll(result.getDeptIds(), deptService.getChildDeptIdListFromCache(deptId));
                // 添加本身部门编号
                result.getDeptIds().add(deptId);
                continue;
            }
            // 情况五，SELF
            if (Objects.equals(role.getDataScope(), DataScopeEnum.SELF.getScope())) {
                result.setSelf(true);
                continue;
            }
            // 未知情况，error log 即可
            log.error("[getDeptDataPermission][LoginUser({}) role({}) 无法处理]", userId, toJsonString(result));
        }
        return result;
    }

    // ========== 角色-业务资源权限的相关方法  ==========

    @Override
    public List<RoleResourceScopeRespVO> getRoleResourceScopeList(Long roleId) {
        List<RoleResourceScopeRespVO> result = RoleResourceGrantAggregator.buildScopeVOList(
                roleId, roleResourceGrantMapper.selectListByRoleId(roleId));
        // 按注册中心 sort 排序，未知类型排末尾
        result.sort(Comparator.comparingInt(vo -> {
            ResourceTypeProvider provider = resourceTypeRegistry.get(vo.getResourceType());
            return provider == null ? Integer.MAX_VALUE : provider.getSort();
        }));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @LogRecord(type = "角色资源权限", subType = "分配角色资源权限", bizNo = "{{#roleId}}",
            success = "分配角色资源权限 roleId={{#roleId}}")
    public void assignRoleResourceScope(Long roleId, List<RoleResourceScopeSaveReqVO> scopes,
                                        LocalDateTime expectedUpdateTime) {
        // 1. 校验角色存在（租户条件由租户插件自动追加）
        RoleDO role = roleService.getRole(roleId);
        if (role == null) {
            throw exception(ROLE_NOT_EXISTS);
        }
        // 1.1 乐观锁（设计 9.9）：前端带回打开面板时的角色 updateTime
        if (expectedUpdateTime != null && role.getUpdateTime() != null
                && !expectedUpdateTime.equals(role.getUpdateTime())) {
            throw exception(RESOURCE_GRANT_CONCURRENT_MODIFIED);
        }
        List<RoleResourceScopeSaveReqVO> scopeList = CollUtil.emptyIfNull(scopes);

        // 2. 类型去重 + 合法性/启用/授权方式校验，并规范化 ID 集合
        Set<String> submittedTypes = new HashSet<>();
        Map<String, ResourceTypeDO> metaMap = new LinkedHashMap<>();
        for (RoleResourceScopeSaveReqVO scope : scopeList) {
            String resourceType = scope.getResourceType();
            if (!submittedTypes.add(resourceType)) {
                throw exception(RESOURCE_SCOPE_TYPE_DUPLICATE, resourceType);
            }
            // 启用合并快照（DB 启用行覆盖 Registry 兜底）；停用 DB 行允许提交旧值（9.6）
            ResourceTypeDO meta = resourceMetadataResolver.getEnabledDO(resourceType);
            if (meta == null) {
                meta = resourceTypeMapper.selectByCode(resourceType);
            }
            if (meta == null) {
                throw exception(RESOURCE_TYPE_NOT_EXISTS, resourceType);
            }
            metaMap.put(resourceType, meta);
            Integer scopeType = scope.getScopeType();
            if (scopeType == null
                    || !Arrays.asList(ResourceScopeTypeEnum.ARRAYS).contains(scopeType)) {
                throw exception(RESOURCE_SCOPE_TYPE_INVALID);
            }
            if (Objects.equals(scopeType, ResourceScopeTypeEnum.ALL.getScope())
                    && Boolean.FALSE.equals(meta.getSupportAll())) {
                throw exception(RESOURCE_SCOPE_TYPE_INVALID);
            }
            if (Objects.equals(scopeType, ResourceScopeTypeEnum.SELF.getScope())
                    && !Boolean.TRUE.equals(meta.getSupportSelf())) {
                throw exception(RESOURCE_SCOPE_SELF_NOT_SUPPORTED, resourceType);
            }
            if (Objects.equals(scopeType, ResourceScopeTypeEnum.CUSTOM.getScope())) {
                Set<Long> normalized = scope.getResourceIds() == null ? new LinkedHashSet<>()
                        : scope.getResourceIds().stream()
                        .filter(Objects::nonNull).filter(id -> id > 0)
                        .collect(Collectors.toCollection(LinkedHashSet::new));
                if (CollUtil.isEmpty(normalized)) {
                    throw exception(RESOURCE_SCOPE_IDS_EMPTY, resourceType);
                }
                // 3. 数量上限（默认 10000，设计 9.8）
                int maxIds = resourcePermissionProperties.getMaxIdsPerScope();
                if (normalized.size() > maxIds) {
                    throw exception(RESOURCE_SCOPE_IDS_EXCEED_LIMIT, resourceType, maxIds);
                }
                scope.setResourceIds(normalized);
            } else {
                // ALL/SELF 强制不带资源 ID
                scope.setResourceIds(new LinkedHashSet<>());
            }
        }

        // 4. 资源 ID 存在性（TABLE 来源分批 500 校验同租户未删除；缺失默认拒绝，设计 7.1.2-4）
        for (RoleResourceScopeSaveReqVO scope : scopeList) {
            if (!Objects.equals(scope.getScopeType(), ResourceScopeTypeEnum.CUSTOM.getScope())) {
                continue;
            }
            ResourceTypeDO meta = metaMap.get(scope.getResourceType());
            List<Long> missing = resourceExistenceChecker.findMissingIds(meta, scope.getResourceIds());
            if (CollUtil.isNotEmpty(missing)) {
                String preview = missing.stream().limit(20).map(String::valueOf)
                        .collect(Collectors.joining(","));
                throw exception(RESOURCE_IDS_NOT_EXIST, preview);
            }
        }

        // 5. 越权子集防护（设计 8.4）：超管/租户管理员或开关关闭时跳过
        checkGrantEscalation(scopeList, metaMap);

        // 6. 行级 diff 落库（启用类型未提交即删旧行；停用类型未提交保留；空 diff 零 SQL）
        Set<String> enabledTypeCodes = resourceMetadataResolver.listEnabledDO().stream()
                .map(ResourceTypeDO::getCode).collect(Collectors.toCollection(LinkedHashSet::new));
        resourceGrantPersistence.applyRoleScopes(roleId, scopeList, enabledTypeCodes);
        // 本期未引入独立 role_resource_scope Redis/Guava 缓存（回显直接走 idx_role_type 窄表查询），
        // 故无需 evict；若后续引入，在此处 evict role_resource_scope:{roleId}（cleanup/角色删除同理）。
    }

    /**
     * 越权子集校验（设计 8.4-3）。
     */
    private void checkGrantEscalation(List<RoleResourceScopeSaveReqVO> scopeList,
                                      Map<String, ResourceTypeDO> metaMap) {
        if (!resourcePermissionProperties.isGrantEscalationCheck()
                || resourceGrantGuard.skipGrantEscalationCheck()) {
            return;
        }
        Long currentUserId = SecurityFrameworkUtils.getLoginUserId();
        ResourceScopeRespDTO ownScope = currentUserId == null ? null : getUserResourceScope(currentUserId);
        Map<String, ResourceGrantDTO> ownGrants = ownScope == null ? Map.of() : ownScope.getGrants();
        for (RoleResourceScopeSaveReqVO scope : scopeList) {
            String type = scope.getResourceType();
            ResourceGrantDTO own = ownGrants.get(type);
            if (Objects.equals(scope.getScopeType(), ResourceScopeTypeEnum.ALL.getScope())) {
                // 授予 ALL 属于提权：调用人自身必须在该类型 ALL
                if (own == null || !Boolean.TRUE.equals(own.getAll())) {
                    throw exception(GRANT_RESOURCE_EXCEED_OWN_SCOPE, "ALL:" + type);
                }
                continue;
            }
            if (Objects.equals(scope.getScopeType(), ResourceScopeTypeEnum.CUSTOM.getScope())) {
                if (own != null && Boolean.TRUE.equals(own.getAll())) {
                    continue;
                }
                Set<Long> ownIds = own == null || own.getResourceIds() == null
                        ? Set.of() : own.getResourceIds();
                List<Long> exceed = scope.getResourceIds().stream()
                        .filter(id -> !ownIds.contains(id)).limit(20).toList();
                if (!exceed.isEmpty()) {
                    throw exception(GRANT_RESOURCE_EXCEED_OWN_SCOPE,
                            exceed.stream().map(String::valueOf).collect(Collectors.joining(",")));
                }
            }
        }
    }

    @Override
    public RoleResourceByResourceRespVO listRoleIdsByResource(String resourceType, Long resourceId) {
        RoleResourceByResourceRespVO respVO = new RoleResourceByResourceRespVO();
        respVO.setCustomRoleIds(roleResourceGrantMapper.selectCustomRoleIdsByResource(resourceType, resourceId));
        respVO.setAllGrantedRoleIds(roleResourceGrantMapper.selectAllRoleIdsByType(resourceType));
        return respVO;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @LogRecord(type = "角色资源权限", subType = "清理资源授权",
            bizNo = "{{#reqVO.resourceType}}",
            success = "清理资源授权 type={{#reqVO.resourceType}} mode={{#reqVO.mode}}")
    public void cleanupGrants(ResourceGrantCleanupReqVO reqVO) {
        String mode = reqVO.getMode() == null ? "" : reqVO.getMode().trim().toUpperCase();
        if (!"DELETE".equals(mode) && !"DISABLE".equals(mode)) {
            throw exception(RESOURCE_GRANT_MODE_INVALID);
        }
        if ("DISABLE".equals(mode)) {
            // 9.3 / 7.1.6：停用默认不回收，仅审计（@LogRecord 已记录操作与参数）
            log.info("[cleanupGrants][资源停用审计 type({}) ids({}) mode=DISABLE 不清理授权]",
                    reqVO.getResourceType(), reqVO.getResourceIds());
            return;
        }
        // DELETE：先 distinct roleId（供缓存 evict；本期无独立角色缓存，仅记录），再逻辑删 CUSTOM 行
        List<Long> roleIds = roleResourceGrantMapper.selectCustomRoleIdsByTypeAndResourceIds(
                reqVO.getResourceType(), reqVO.getResourceIds());
        roleResourceGrantMapper.deleteCustomByTypeAndResourceIds(
                reqVO.getResourceType(), reqVO.getResourceIds());
        log.info("[cleanupGrants][逻辑清理 CUSTOM 授权 type({}) ids({}) 影响角色 {}]",
                reqVO.getResourceType(), reqVO.getResourceIds(), roleIds);
    }

    @Override
    @DataPermission(enable = false) // 关闭数据权限，避免聚合资源权限时递归拦截
    public ResourceScopeRespDTO getUserResourceScope(Long userId) {
        ResourceScopeRespDTO result = new ResourceScopeRespDTO();
        if (userId == null) {
            return result;
        }
        // 1. 获得用户开启状态的角色
        List<RoleDO> roles = getEnableUserRoleListByUserIdFromCache(userId);
        if (CollUtil.isEmpty(roles)) {
            return result;
        }
        Set<Long> roleIds = convertSet(roles, RoleDO::getId);

        // 2. 超级管理员：对全部已知类型（Registry 兜底 + DB 启用配置）授予 ALL，不读授权表（设计 8.1-2）
        if (roleService.hasAnySuperAdmin(roleIds)) {
            for (ResourceTypeDO type : resourceMetadataResolver.listEnabledDO()) {
                ResourceGrantDTO grant = new ResourceGrantDTO();
                grant.setAll(Boolean.TRUE);
                grant.setScopeType(ResourceScopeTypeEnum.ALL.getScope());
                result.getGrants().put(type.getCode(), grant);
            }
            return result;
        }

        // 3. 查询这些角色的全部有效窄表行，纯函数聚合为多角色并集（ALL 优先/CUSTOM 并集/SELF 置位）
        List<RoleResourceGrantDO> rows = roleResourceGrantMapper.selectListByRoleIds(roleIds);
        return RoleResourceGrantAggregator.aggregateGrants(rows);
    }

    /**
     * 获得自身的代理对象，解决 AOP 生效问题
     *
     * @return 自己
     */
    private PermissionServiceImpl getSelf() {
        return SpringUtil.getBean(getClass());
    }

}
