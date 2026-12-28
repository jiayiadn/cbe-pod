package cn.cbe.module.system.framework.rpc.config;

import cn.cbe.module.infra.api.config.ConfigApi;
import cn.cbe.module.infra.api.file.FileApi;
import cn.cbe.module.infra.api.sse.SseSenderApi;
import cn.cbe.module.infra.api.websocket.WebSocketSenderApi;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

@Configuration(value = "systemRpcConfiguration", proxyBeanMethods = false)
@EnableFeignClients(clients = {FileApi.class, WebSocketSenderApi.class, SseSenderApi.class, ConfigApi.class})
public class RpcConfiguration {
}
