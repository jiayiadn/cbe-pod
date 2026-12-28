package cn.cbe.module.infra.api.logger;

import cn.cbe.framework.common.biz.infra.logger.ApiAccessLogCommonApi;
import cn.cbe.framework.common.biz.infra.logger.dto.ApiAccessLogCreateReqDTO;
import cn.cbe.framework.common.pojo.CommonResult;
import cn.cbe.module.infra.service.logger.ApiAccessLogService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;

import static cn.cbe.framework.common.pojo.CommonResult.success;

@RestController // 提供 RESTful API 接口，给 Feign 调用
@Validated
public class ApiAccessLogApiImpl implements ApiAccessLogCommonApi {

    @Resource
    private ApiAccessLogService apiAccessLogService;

    @Override
    public CommonResult<Boolean> createApiAccessLog(ApiAccessLogCreateReqDTO createDTO) {
        apiAccessLogService.createApiAccessLog(createDTO);
        return success(true);
    }

}
