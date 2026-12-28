package cn.cbe.framework.common.biz.system.permission;

import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;

import java.util.Set;

/**
 * 业务资源权限的单对象可见性判定工具（纯函数，fail-closed）。
 *
 * 与 {@code ResourceDataPermissionRule} 的 SQL 重写语义保持一致，供业务层或
 * {@code @PreAuthorize("@ss.hasResourcePermission(...)")} 对单个对象做内存判定。
 */
public final class ResourceScopeChecker {

    private ResourceScopeChecker() {
    }

    /**
     * 判断当前用户对某个业务资源对象是否可见。
     *
     * @param scope          用户的资源权限聚合结果；为 {@code null} 时直接拒绝
     * @param resourceType   资源类型，例如 STORE；为空时拒绝
     * @param resourceId     被访问对象上该类型对应的资源编号（如门店 ID）；CUSTOM 判定使用，可为 {@code null}
     * @param ownerUserId    被访问对象的归属人编号；SELF 判定使用，可为 {@code null}
     * @param currentUserId  当前登录用户编号；SELF 判定使用，可为 {@code null}
     * @return 是否可见；任何缺失信息均按不可见处理（fail-closed）
     */
    public static boolean isVisible(ResourceScopeRespDTO scope, String resourceType,
                                    Long resourceId, Long ownerUserId, Long currentUserId) {
        if (scope == null || scope.getGrants() == null || resourceType == null || resourceType.isEmpty()) {
            return false;
        }
        ResourceGrantDTO grant = scope.getGrants().get(resourceType);
        if (grant == null) {
            return false;
        }
        // 1. ALL：该类型全部放行
        if (Boolean.TRUE.equals(grant.getAll())) {
            return true;
        }
        // 2. CUSTOM：对象资源编号命中授权集合
        Set<Long> resourceIds = grant.getResourceIds();
        if (resourceId != null && resourceIds != null && resourceIds.contains(resourceId)) {
            return true;
        }
        // 3. SELF：对象归属人是当前登录用户
        if (Boolean.TRUE.equals(grant.getSelf())
                && ownerUserId != null && currentUserId != null
                && ownerUserId.equals(currentUserId)) {
            return true;
        }
        return false;
    }

}
