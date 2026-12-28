package cn.cbe.module.system.service.permission.resource;

import cn.cbe.framework.common.exception.ServiceException;
import cn.cbe.framework.datapermission.config.ResourcePermissionProperties;
import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeSaveReqVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleDO;
import cn.cbe.module.system.dal.dataobject.resource.ResourceTypeDO;
import cn.cbe.module.system.dal.mysql.permission.RoleResourceGrantMapper;
import cn.cbe.module.system.dal.mysql.resource.ResourceTypeMapper;
import cn.cbe.module.system.service.permission.PermissionServiceImpl;
import cn.cbe.module.system.service.permission.RoleService;
import cn.cbe.module.system.service.permission.resource.meta.ResourceMetadataResolver;
import cn.cbe.module.system.service.permission.resource.option.ResourceExistenceChecker;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantGuard;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantPersistenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static cn.cbe.module.system.enums.ErrorCodeConstants.GRANT_RESOURCE_EXCEED_OWN_SCOPE;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_IDS_EMPTY;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_SCOPE_IDS_EXCEED_LIMIT;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_TYPE_NOT_EXISTS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link PermissionServiceImpl#assignRoleResourceScope} 校验链单测
 * （设计第 14 章 AssignResourceScopeValidationTest / AC-C2.5 / AC-C2.6）。
 * Mock 掉 DB/元数据/越权守卫，不依赖 Spring 容器与 MySQL。
 */
@ExtendWith(MockitoExtension.class)
class AssignResourceScopeValidationTest {

    private static final Long ROLE_ID = 10L;

    @Mock
    private RoleService roleService;
    @Mock
    private ResourceMetadataResolver resourceMetadataResolver;
    @Mock
    private ResourceTypeMapper resourceTypeMapper;
    @Mock
    private RoleResourceGrantMapper roleResourceGrantMapper;
    @Mock
    private ResourceGrantPersistenceService resourceGrantPersistence;
    @Mock
    private ResourceExistenceChecker resourceExistenceChecker;
    @Mock
    private ResourceGrantGuard resourceGrantGuard;
    @Mock
    private ResourcePermissionProperties resourcePermissionProperties;

    @InjectMocks
    private PermissionServiceImpl permissionService;

    private RoleDO role() {
        RoleDO role = new RoleDO();
        role.setId(ROLE_ID);
        role.setCode("store_manager");
        return role;
    }

    private ResourceTypeDO productType() {
        ResourceTypeDO meta = new ResourceTypeDO();
        meta.setCode("PRODUCT");
        meta.setName("产品");
        meta.setStatus(0);
        meta.setSupportAll(true);
        meta.setSupportSelf(false);
        meta.setSupportCustom(true);
        meta.setSourceType(1);
        meta.setResourceTable("pod_product");
        return meta;
    }

    private RoleResourceScopeSaveReqVO customScope(String type, Set<Long> ids) {
        RoleResourceScopeSaveReqVO scope = new RoleResourceScopeSaveReqVO();
        scope.setResourceType(type);
        scope.setScopeType(2);
        scope.setResourceIds(ids);
        return scope;
    }

    private void stubRole() {
        when(roleService.getRole(ROLE_ID)).thenReturn(role());
    }

    @Test
    @DisplayName("未知类型（DB+Registry 均无）抛 RESOURCE_TYPE_NOT_EXISTS")
    void testUnknownType() {
        stubRole();
        when(resourceMetadataResolver.getEnabledDO("UNKNOWN")).thenReturn(null);
        when(resourceTypeMapper.selectByCode("UNKNOWN")).thenReturn(null);

        ServiceException ex = assertThrows(ServiceException.class, () -> permissionService
                .assignRoleResourceScope(ROLE_ID, List.of(customScope("UNKNOWN", Set.of(1L))), null));
        assertEquals(RESOURCE_TYPE_NOT_EXISTS.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("CUSTOM 超过单类型上限抛 RESOURCE_SCOPE_IDS_EXCEED_LIMIT")
    void testIdsExceedLimit() {
        stubRole();
        when(resourceMetadataResolver.getEnabledDO("PRODUCT")).thenReturn(productType());
        when(resourcePermissionProperties.getMaxIdsPerScope()).thenReturn(2);

        ServiceException ex = assertThrows(ServiceException.class, () -> permissionService
                .assignRoleResourceScope(ROLE_ID,
                        List.of(customScope("PRODUCT", Set.of(1L, 2L, 3L))), null));
        assertEquals(RESOURCE_SCOPE_IDS_EXCEED_LIMIT.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("CUSTOM 空 ID 集合抛 RESOURCE_SCOPE_IDS_EMPTY")
    void testEmptyIds() {
        stubRole();
        when(resourceMetadataResolver.getEnabledDO("PRODUCT")).thenReturn(productType());

        ServiceException ex = assertThrows(ServiceException.class, () -> permissionService
                .assignRoleResourceScope(ROLE_ID,
                        List.of(customScope("PRODUCT", Set.of())), null));
        assertEquals(RESOURCE_SCOPE_IDS_EMPTY.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("越权防护开启且非超管：提交超出自身范围的 ID 抛 GRANT_RESOURCE_EXCEED_OWN_SCOPE")
    void testEscalationDenied() {
        stubRole();
        when(resourceMetadataResolver.getEnabledDO("PRODUCT")).thenReturn(productType());
        when(resourcePermissionProperties.getMaxIdsPerScope()).thenReturn(10000);
        when(resourcePermissionProperties.isGrantEscalationCheck()).thenReturn(true);
        when(resourceGrantGuard.skipGrantEscalationCheck()).thenReturn(false);
        // 无登录上下文 -> 调用人自身范围为空 -> 任意 CUSTOM ID 均越界

        ServiceException ex = assertThrows(ServiceException.class, () -> permissionService
                .assignRoleResourceScope(ROLE_ID,
                        List.of(customScope("PRODUCT", Set.of(1001L))), null));
        assertEquals(GRANT_RESOURCE_EXCEED_OWN_SCOPE.getCode(), ex.getCode());
    }

    @Test
    @DisplayName("越权防护跳过（超管/租户管理员）：校验通过并调用 diff 落库")
    void testEscalationSkipped_persists() {
        stubRole();
        ResourceTypeDO meta = productType();
        when(resourceMetadataResolver.getEnabledDO("PRODUCT")).thenReturn(meta);
        when(resourcePermissionProperties.getMaxIdsPerScope()).thenReturn(10000);
        when(resourcePermissionProperties.isGrantEscalationCheck()).thenReturn(true);
        when(resourceGrantGuard.skipGrantEscalationCheck()).thenReturn(true);
        when(resourceMetadataResolver.listEnabledDO()).thenReturn(List.of(meta));
        // existenceChecker.findMissingIds 默认返回空 List（无缺失）

        permissionService.assignRoleResourceScope(ROLE_ID,
                List.of(customScope("PRODUCT", Set.of(1001L, 1002L))), null);

        verify(resourceGrantPersistence)
                .applyRoleScopes(eq(ROLE_ID), anyList(), anySet());
    }

}
