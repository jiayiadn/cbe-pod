package cn.cbe.module.system.service.permission.resource.option;

import org.springframework.stereotype.Component;

import static cn.cbe.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.cbe.module.system.enums.ErrorCodeConstants.RESOURCE_OPTION_API_UNAVAILABLE;

/**
 * API 来源占位路由（设计 5.3-2 / Out of Scope：一期不实现平台内 HTTP 转发）。
 * 保留明确的「未启用」错误，避免静默返回空。
 */
@Component
public class ApiResourceOptionRouter {

    public RuntimeException unavailable(String optionApi) {
        return exception(RESOURCE_OPTION_API_UNAVAILABLE, optionApi);
    }

}
