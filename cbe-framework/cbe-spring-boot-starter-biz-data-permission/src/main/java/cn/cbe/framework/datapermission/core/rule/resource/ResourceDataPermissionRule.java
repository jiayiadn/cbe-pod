package cn.cbe.framework.datapermission.core.rule.resource;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.cbe.framework.common.biz.system.permission.PermissionCommonApi;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceGrantDTO;
import cn.cbe.framework.common.biz.system.permission.dto.ResourceScopeRespDTO;
import cn.cbe.framework.common.enums.UserTypeEnum;
import cn.cbe.framework.common.util.collection.CollectionUtils;
import cn.cbe.framework.datapermission.core.rule.DataPermissionRule;
import cn.cbe.framework.mybatis.core.dataobject.BaseDO;
import cn.cbe.framework.mybatis.core.util.MyBatisUtils;
import cn.cbe.framework.security.core.LoginUser;
import cn.cbe.framework.security.core.util.SecurityFrameworkUtils;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于业务资源维度的 {@link DataPermissionRule} 实现
 *
 * 规则只对通过 {@code addXxxColumn} 显式注册的表生效；未注册的表不出现在
 * {@link #getTableNames()} 中，MyBatis 拦截器不会改写其 SQL。
 *
 * 语义（与设计文档第 3.4 节一致，并对 ALL 短路做最小权限精确化）：
 * <ul>
 *     <li>未登录或非 ADMIN 用户：不处理（返回 null）；</li>
 *     <li>该表绑定的任一资源类型为 ALL：整张表不加条件；</li>
 *     <li>否则每个绑定列生成一个表达式：CUSTOM 命中 ID 集合 -> {@code col IN (...)}；
 *     SELF 且该列为归属人列 -> {@code col = userId}；多个表达式 OR 组合；</li>
 *     <li>一个表达式都生成不了时返回 {@code NULL = NULL}（fail-closed，保证查不到数据）。</li>
 * </ul>
 */
@Slf4j
public class ResourceDataPermissionRule implements DataPermissionRule {

    /**
     * LoginUser 的 Context 缓存 Key
     */
    protected static final String CONTEXT_KEY = ResourceDataPermissionRule.class.getSimpleName();

    private final PermissionCommonApi permissionApi;

    /**
     * 表 -> 列绑定列表（同表可绑定多个资源维度，OR 组合）。
     * 仅承载代码 Customizer 注册的静态绑定；DB 动态绑定走 {@link #bindingProvider}。
     */
    private final Map<String, List<ColumnBind>> columnBinds = new HashMap<>();

    /**
     * 所有已注册表名（静态来源）
     */
    private final Set<String> TABLE_NAMES = new HashSet<>();

    /**
     * DB 动态绑定来源（设计 8.2）；单体下由 system-server 实现并可选注入，可为 {@code null}。
     */
    private volatile ResourceBindingProvider bindingProvider;

    /**
     * 总开关：false 时本规则对 SQL 零改写（设计 11.5 enabled）。默认 true 保持既有行为。
     */
    private volatile boolean enabled = true;

    public ResourceDataPermissionRule(PermissionCommonApi permissionApi) {
        this.permissionApi = permissionApi;
    }

    /**
     * 注入动态绑定来源（可选）。由自动装配通过 ObjectProvider 调用。
     */
    public void setBindingProvider(ResourceBindingProvider bindingProvider) {
        this.bindingProvider = bindingProvider;
    }

    /**
     * 设置总开关。
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public Set<String> getTableNames() {
        if (!enabled) {
            // 紧急回滚：不注册任何表，拦截器对全部 SQL 零改写
            return Collections.emptySet();
        }
        Set<String> all = new HashSet<>(TABLE_NAMES);
        Map<String, List<ColumnBind>> dynamic = safeProviderBindings();
        if (dynamic != null) {
            all.addAll(dynamic.keySet());
        }
        return all;
    }

    @Override
    public Expression getExpression(String tableName, Alias tableAlias) {
        if (!enabled) {
            return null;
        }
        // 只有有登陆用户的情况下，才进行数据权限的处理
        LoginUser loginUser = SecurityFrameworkUtils.getLoginUser();
        if (loginUser == null) {
            return null;
        }
        // 只有管理员类型的用户，才进行数据权限的处理
        if (ObjectUtil.notEqual(loginUser.getUserType(), UserTypeEnum.ADMIN.getValue())) {
            return null;
        }

        // 获得用户的业务资源权限聚合结果，优先取请求级上下文缓存
        ResourceScopeRespDTO scope = loginUser.getContext(CONTEXT_KEY, ResourceScopeRespDTO.class);
        if (scope == null) {
            scope = permissionApi.getUserResourceScope(loginUser.getId()).getCheckedData();
            if (scope == null) {
                // 9.14：RPC 异常/未返回时不得 NPE 打断业务 SQL，记 error 并按 fail-closed 永假处理
                log.error("[getExpression][LoginUser({}) Table({}/{}) 获取业务资源权限为 null，按 fail-closed 处理]",
                        loginUser.getId(), tableName, tableAlias == null ? null : tableAlias.getName());
                return new EqualsTo(null, null);
            }
            loginUser.setContext(CONTEXT_KEY, scope);
        }

        return buildTableExpression(tableName, tableAlias, scope, loginUser.getId());
    }

    /**
     * 纯函数：按聚合权限构造单表的 WHERE 表达式。拆出包级方法便于单元测试，不依赖安全上下文。
     *
     * @return 表达式；{@code null} 表示不加条件（该表绑定类型中存在 ALL）；
     *         {@link EqualsTo}(null,null) 表示 fail-closed 的永假条件
     */
    Expression buildTableExpression(String tableName, Alias tableAlias,
                                    ResourceScopeRespDTO scope, Long userId) {
        List<ColumnBind> binds = getMergedBinds(tableName);
        if (CollUtil.isEmpty(binds)) {
            return null;
        }
        Map<String, ResourceGrantDTO> grants = scope == null ? null : scope.getGrants();

        // 1. 最小权限的 ALL 短路：仅当「本表已绑定维度」存在 ALL 时，整表放行
        if (grants != null) {
            for (ColumnBind bind : binds) {
                ResourceGrantDTO grant = grants.get(bind.getResourceType());
                if (grant != null && Boolean.TRUE.equals(grant.getAll())) {
                    return null;
                }
            }
        }

        // 2. 逐绑定列构造表达式
        List<Expression> expressions = new ArrayList<>();
        if (grants != null) {
            for (ColumnBind bind : binds) {
                ResourceGrantDTO grant = grants.get(bind.getResourceType());
                if (grant == null) {
                    continue;
                }
                // CUSTOM：col IN (id...)
                if (CollUtil.isNotEmpty(grant.getResourceIds())) {
                    expressions.add(new InExpression(
                            MyBatisUtils.buildColumn(tableName, tableAlias, bind.getColumn()),
                            new ParenthesedExpressionList(new ExpressionList<LongValue>(
                            CollectionUtils.convertList(grant.getResourceIds(), LongValue::new)))));
                }
                // SELF：仅归属人列生成 col = userId
                if (bind.isOwner() && Boolean.TRUE.equals(grant.getSelf()) && userId != null) {
                    expressions.add(new EqualsTo(
                            MyBatisUtils.buildColumn(tableName, tableAlias, bind.getColumn()),
                            new LongValue(userId)));
                }
            }
        }

        // 3. 无条件可拼：fail-closed
        if (expressions.isEmpty()) {
            return new EqualsTo(null, null); // WHERE null = null，保证返回数据为空
        }
        if (expressions.size() == 1) {
            return expressions.get(0);
        }
        // 多维度 OR 组合，整体加括号：WHERE (a IN (...) OR b = ?)
        Expression combined = expressions.get(0);
        for (int i = 1; i < expressions.size(); i++) {
            combined = new OrExpression(combined, expressions.get(i));
        }
        return new ParenthesedExpressionList(combined);
    }

    // ==================== 双来源绑定合并（设计 8.2） ====================

    /**
     * 安全获取 provider 的全量动态绑定；provider 异常时记 error 并返回 {@code null}，
     * 规则降级为仅静态绑定，绝不让 SQL 解析崩溃（设计 8.2-1 / 9.14）。
     */
    private Map<String, List<ColumnBind>> safeProviderBindings() {
        ResourceBindingProvider provider = this.bindingProvider;
        if (provider == null) {
            return null;
        }
        try {
            Map<String, List<ColumnBind>> result = provider.listActiveBindings();
            return result == null ? Collections.emptyMap() : result;
        } catch (Exception ex) {
            log.error("[safeProviderBindings][ResourceBindingProvider({}) 获取动态绑定失败，"
                    + "本次降级为仅静态 Customizer 绑定]", provider.getClass().getName(), ex);
            return null;
        }
    }

    /**
     * 合并指定表的静态 Customizer 绑定与 provider 动态绑定，
     * 按 table + resourceType + column + owner 去重（复用 {@link ColumnBind} equals）。
     */
    private List<ColumnBind> getMergedBinds(String tableName) {
        List<ColumnBind> staticBinds = columnBinds.get(tableName);
        Map<String, List<ColumnBind>> dynamic = safeProviderBindings();
        List<ColumnBind> dynamicBinds = dynamic == null ? null : dynamic.get(tableName);
        if (CollUtil.isEmpty(dynamicBinds)) {
            return staticBinds == null ? Collections.emptyList() : staticBinds;
        }
        if (CollUtil.isEmpty(staticBinds)) {
            return dynamicBinds;
        }
        // 保序去重
        Map<String, ColumnBind> dedup = new LinkedHashMap<>();
        for (ColumnBind bind : staticBinds) {
            dedup.put(bind.getResourceType() + '#' + bind.getColumn() + '#' + bind.isOwner(), bind);
        }
        for (ColumnBind bind : dynamicBinds) {
            dedup.putIfAbsent(bind.getResourceType() + '#' + bind.getColumn() + '#' + bind.isOwner(), bind);
        }
        return new ArrayList<>(dedup.values());
    }

    // ==================== 添加配置 ====================

    public void addColumn(Class<? extends BaseDO> entityClass, String resourceType, String columnName) {
        String tableName = TableInfoHelper.getTableInfo(entityClass).getTableName();
        addColumn(tableName, resourceType, columnName);
    }

    public void addColumn(String tableName, String resourceType, String columnName) {
        addBind(tableName, new ColumnBind(resourceType, columnName, false));
    }

    public void addOwnerColumn(Class<? extends BaseDO> entityClass, String resourceType, String columnName) {
        String tableName = TableInfoHelper.getTableInfo(entityClass).getTableName();
        addOwnerColumn(tableName, resourceType, columnName);
    }

    public void addOwnerColumn(String tableName, String resourceType, String columnName) {
        addBind(tableName, new ColumnBind(resourceType, columnName, true));
    }

    private void addBind(String tableName, ColumnBind bind) {
        List<ColumnBind> binds = columnBinds.computeIfAbsent(tableName, key -> new ArrayList<>());
        // 同表同类型同列同 owner 去重，避免 customizer 重复执行时产生重复 OR 分支
        boolean exists = binds.stream().anyMatch(existing ->
                existing.getResourceType().equals(bind.getResourceType())
                        && existing.getColumn().equals(bind.getColumn())
                        && existing.isOwner() == bind.isOwner());
        if (!exists) {
            binds.add(bind);
        }
        TABLE_NAMES.add(tableName);
    }

}
