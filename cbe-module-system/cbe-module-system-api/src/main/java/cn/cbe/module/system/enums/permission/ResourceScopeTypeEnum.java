package cn.cbe.module.system.enums.permission;

import cn.cbe.framework.common.core.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 业务资源权限的授权方式枚举
 *
 * 一个角色 × 一个资源类型对应一种授权方式；多角色合并后的结果以 all / self / resourceIds 为准。
 */
@Getter
@AllArgsConstructor
public enum ResourceScopeTypeEnum implements ArrayValuable<Integer> {

    ALL(1), // 全部资源

    CUSTOM(2), // 指定资源（ID 集合）

    SELF(3); // 仅本人（归属人 = 当前用户）

    /**
     * 授权方式
     */
    private final Integer scope;

    public static final Integer[] ARRAYS = Arrays.stream(values())
            .map(ResourceScopeTypeEnum::getScope).toArray(Integer[]::new);

    @Override
    public Integer[] array() {
        return ARRAYS;
    }

}
