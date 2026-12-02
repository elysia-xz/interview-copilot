package com.interviewcopilot.security.credential;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 凭据相关 Bean 装配（TASK-016）。
 *
 * <p>为什么需要这个配置类：TASK-015 时 {@code WindowsCredentialManager} 自身带
 * {@code @Service}；TASK-016 引入 {@link FallbackCredentialService} 作为**唯一**的
 * {@code CredentialService} Bean 后，CredMan 实现改为被组合使用，
 * 因此它的 Bean 需要显式声明（否则 {@code FallbackCredentialService} 与
 * {@code CredentialOrphanCleaner} 会因缺少依赖而启动失败）。
 */
@Configuration
public class CredentialConfig {

    @Bean
    public WindowsCredentialManager windowsCredentialManager() {
        return new WindowsCredentialManager();
    }
}
