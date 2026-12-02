package com.interviewcopilot.provider.spi;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 模型发现端口的兜底装配（TASK-018）。
 *
 * <p>为什么用配置类而不是在实现类上打 {@code @Component + @ConditionalOnMissingBean}：
 * 组件扫描注册的 Bean 与条件注解的评估顺序不可靠，曾导致该 Bean 未注册、
 * {@code ModelService} 依赖注入失败（59 个 Spring 用例连锁失败）。
 * 放在 {@code @Configuration} 的 {@code @Bean} 上，条件会在用户 Bean 之后评估，行为确定。
 */
@Configuration
public class ModelDiscoveryConfig {

    @Bean
    @ConditionalOnMissingBean(RemoteModelDiscovery.class)
    public RemoteModelDiscovery unavailableModelDiscovery() {
        return new UnavailableModelDiscovery();
    }
}
