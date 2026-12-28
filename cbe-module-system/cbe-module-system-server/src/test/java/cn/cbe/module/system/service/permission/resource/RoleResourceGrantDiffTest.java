package cn.cbe.module.system.service.permission.resource;

import cn.cbe.module.system.controller.admin.permission.vo.permission.RoleResourceScopeSaveReqVO;
import cn.cbe.module.system.dal.dataobject.permission.RoleResourceGrantDO;
import cn.cbe.module.system.dal.mysql.permission.RoleResourceGrantMapper;
import cn.cbe.module.system.enums.permission.ResourceScopeTypeEnum;
import cn.cbe.module.system.service.permission.resource.support.ResourceGrantPersistenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ResourceGrantPersistenceService} 行级 diff 单测（设计第 14 章 RoleResourceGrantDiffTest）。
 * 不依赖数据库：Mock {@link RoleResourceGrantMapper}，校验删除 ID 与插入行。
 */
@ExtendWith(MockitoExtension.class)
class RoleResourceGrantDiffTest {

    private static final Long ROLE_ID = 10L;

    @Mock
    private RoleResourceGrantMapper grantMapper;

    @InjectMocks
    private ResourceGrantPersistenceService persistenceService;

    private RoleResourceGrantDO grantRow(Long id, String type, int scopeType, Long resourceId) {
        RoleResourceGrantDO row = new RoleResourceGrantDO();
        row.setId(id);
        row.setRoleId(ROLE_ID);
        row.setResourceType(type);
        row.setScopeType(scopeType);
        row.setResourceId(resourceId);
        return row;
    }

    private RoleResourceScopeSaveReqVO scope(String type, int scopeType, Set<Long> ids) {
        RoleResourceScopeSaveReqVO vo = new RoleResourceScopeSaveReqVO();
        vo.setResourceType(type);
        vo.setScopeType(scopeType);
        vo.setResourceIds(ids);
        return vo;
    }

    @Test
    @DisplayName("重复提交相同 CUSTOM 集合：diff 为空，零写 SQL")
    void testRepeatSubmit_zeroDiff() {
        when(grantMapper.selectListByRoleId(ROLE_ID)).thenReturn(List.of(
                grantRow(1L, "PRODUCT", 2, 1001L),
                grantRow(2L, "PRODUCT", 2, 1002L)));

        persistenceService.applyRoleScopes(ROLE_ID,
                List.of(scope("PRODUCT", 2, Set.of(1001L, 1002L))), Set.of("PRODUCT"));

        verify(grantMapper, never()).deleteByIds(anyCollection());
        verify(grantMapper, never()).insertBatch(anyCollection(), anyInt());
    }

    @Test
    @DisplayName("CUSTOM 增删 diff：精确删差集、插新差集")
    void testCustomAddRemoveDiff() {
        when(grantMapper.selectListByRoleId(ROLE_ID)).thenReturn(new ArrayList<>(List.of(
                grantRow(1L, "PRODUCT", 2, 1001L),
                grantRow(2L, "PRODUCT", 2, 1002L),
                grantRow(3L, "PRODUCT", 2, 1003L))));

        persistenceService.applyRoleScopes(ROLE_ID,
                List.of(scope("PRODUCT", 2, Set.of(1002L, 1004L))), Set.of("PRODUCT"));

        // 删除 1001(id=1) 与 1003(id=3)
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> deleteCaptor = ArgumentCaptor.forClass(List.class);
        verify(grantMapper).deleteByIds(deleteCaptor.capture());
        assertEquals(Set.of(1L, 3L), Set.copyOf(deleteCaptor.getValue()));

        // 仅插入 1004
        ArgumentCaptor<List<RoleResourceGrantDO>> insertCaptor = ArgumentCaptor.forClass(List.class);
        verify(grantMapper).insertBatch(insertCaptor.capture(), anyInt());
        List<RoleResourceGrantDO> inserted = insertCaptor.getValue();
        assertEquals(1, inserted.size());
        assertEquals(1004L, inserted.get(0).getResourceId());
        assertEquals(2, inserted.get(0).getScopeType());
    }

    @Test
    @DisplayName("ALL 替换 CUSTOM：删除全部 CUSTOM 行并插入一条 ALL 状态行")
    void testAllReplacesCustom() {
        when(grantMapper.selectListByRoleId(ROLE_ID)).thenReturn(List.of(
                grantRow(1L, "PRODUCT", 2, 1001L),
                grantRow(2L, "PRODUCT", 2, 1002L)));

        persistenceService.applyRoleScopes(ROLE_ID,
                List.of(scope("PRODUCT", 1, Set.of())), Set.of("PRODUCT"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> deleteCaptor = ArgumentCaptor.forClass(List.class);
        verify(grantMapper).deleteByIds(deleteCaptor.capture());
        assertEquals(Set.of(1L, 2L), Set.copyOf(deleteCaptor.getValue()));
        ArgumentCaptor<List<RoleResourceGrantDO>> insertCaptor = ArgumentCaptor.forClass(List.class);
        verify(grantMapper).insertBatch(insertCaptor.capture(), anyInt());
        List<RoleResourceGrantDO> inserted = insertCaptor.getValue();
        assertEquals(1, inserted.size());
        assertEquals(ResourceScopeTypeEnum.ALL.getScope(), inserted.get(0).getScopeType());
        assertEquals(null, inserted.get(0).getResourceId());
    }

    @Test
    @DisplayName("未提交的启用类型视为 NONE 删除；未提交的停用类型保留旧行（9.6）")
    void testEnabledTypeDeleted_disabledTypePreserved() {
        when(grantMapper.selectListByRoleId(ROLE_ID)).thenReturn(List.of(
                grantRow(1L, "PRODUCT", 2, 1001L),   // 启用但本次未提交 -> 删除
                grantRow(2L, "LEGACY", 2, 2001L)));    // 已停用且未提交 -> 保留

        // 提交空配置；当前启用类型集合只有 PRODUCT（LEGACY 已停用）
        persistenceService.applyRoleScopes(ROLE_ID, List.of(), Set.of("PRODUCT"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> deleteCaptor = ArgumentCaptor.forClass(List.class);
        verify(grantMapper).deleteByIds(deleteCaptor.capture());
        assertEquals(List.of(1L), deleteCaptor.getValue());
        verify(grantMapper, never()).insertBatch(anyCollection(), anyInt());
    }

    @Test
    @DisplayName("ALL 状态行重复提交幂等：保留已有 ALL 行，不重复插入")
    void testAllIdempotent() {
        when(grantMapper.selectListByRoleId(ROLE_ID)).thenReturn(List.of(
                grantRow(9L, "STORE", 1, null)));

        persistenceService.applyRoleScopes(ROLE_ID,
                List.of(scope("STORE", 1, Set.of())), Set.of("STORE"));

        verify(grantMapper, never()).deleteByIds(anyCollection());
        verify(grantMapper, never()).insertBatch(anyCollection(), anyInt());
    }

}
