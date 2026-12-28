package cn.cbe.framework.datapermission.config;

import cn.cbe.framework.common.biz.system.permission.PermissionCommonApi;
import cn.cbe.framework.datapermission.core.rule.resource.ResourceBindingProvider;
import cn.cbe.framework.datapermission.core.rule.resource.ResourceDataPermissionRule;
import cn.cbe.framework.datapermission.core.rule.resource.ResourceDataPermissionRuleCustomizer;
import cn.cbe.framework.security.core.LoginUser;
import cn.hutool.extra.spring.SpringUtil;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.List;

/**
 * 基于业务资源维度的数据权限 AutoConfiguration。
 *
 * C2 改造（设计 8.2-2 / B8）：
 * <ul>
 *     <li>去掉「必须存在至少一个 {@link ResourceDataPermissionRuleCustomizer}」的硬条件：
 *     只要 classpath 存在 {@link LoginUser}（安全 starter）即装配规则；</li>
 *     <li>DB 动态绑定来源 {@link ResourceBindingProvider} 通过 {@link ObjectProvider} 可选注入，
 *     无实现时规则仅使用 Customizer 静态绑定；绑定为空时 {@code getTableNames()} 为空集，SQL 零改写；</li>
 *     <li>总开关 {@code cbe.resource-permission.enabled=false} 时规则不追加条件。</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnClass(LoginUser.class)
@EnableConfigurationProperties(ResourcePermissionProperties.class)
public class CbeResourceDataPermissionAutoConfiguration {

    @Bean
    public ResourceDataPermissionRule resourceDataPermissionRule(PermissionCommonApi permissionApi,
                                                                 List<ResourceDataPermissionRuleCustomizer> customizers,
                                                                 ObjectProvider<ResourceBindingProvider> bindingProvider,
                                                                 ResourcePermissionProperties properties) {
        // Cloud 专属逻辑：优先使用本地的 PermissionApi 实现类，而不是 Feign 调用
        try {
            PermissionCommonApi permissionApiImpl = SpringUtil.getBean("permissionApiImpl", PermissionCommonApi.class);
            if (permissionApiImpl != null) {
                permissionApi = permissionApiImpl;
            }
        } catch (Exception ignored) {
        }

        // 创建 ResourceDataPermissionRule 对象，并补全业务模块注册的表/列配置
        ResourceDataPermissionRule rule = new ResourceDataPermissionRule(permissionApi);
        // 无 Customizer Bean 时 Spring 注入空集合，forEach 安全
        if (customizers != null) {
            customizers.forEach(customizer -> customizer.customize(rule));
        }
        // DB 动态绑定来源可选（单体 system-server 提供实现）
        ResourceBindingProvider provider = bindingProvider.getIfAvailable();
        if (provider != null) {
            rule.setBindingProvider(provider);
        }
        rule.setEnabled(properties.isEnabled());
        return rule;
    }

}
