package cn.cbe.framework.datapermission.core.rule.resource;

/**
 * 业务资源权限规则的自定义器
 *
 * 业务模块声明一个 Spring Bean 实现本接口，在 {@link #customize(ResourceDataPermissionRule)}
 * 中把本模块的表与资源维度列绑定注册到规则上。存在任意 Customizer Bean 时规则才会被自动装配。
 */
@FunctionalInterface
public interface ResourceDataPermissionRuleCustomizer {

    void customize(ResourceDataPermissionRule rule);

}
