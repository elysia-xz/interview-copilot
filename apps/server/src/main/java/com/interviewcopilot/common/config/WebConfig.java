package com.interviewcopilot.common.config;

import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置（TASK-008）：CORS 白名单。
 *
 * <p>注册方式选择 {@link WebMvcConfigurer}（而非 Spring Security 过滤链）：
 * 本应用未引入 spring-security，鉴权由自研 {@code LocalTokenFilter} 完成，
 * CORS 交给 MVC 处理，二者职责清晰、无额外依赖。
 *
 * <p>允许来源（API.md §1.6）：
 * <ul>
 *   <li>{@code http://localhost:5173} —— 开发模式 electron-vite 渲染进程；</li>
 *   <li>{@code null} —— 生产模式 {@code file://} 页面发出的 Origin 头；</li>
 *   <li>其他来源不返回 CORS 允许头（预检由 Spring 返回 403）。</li>
 * </ul>
 *
 * <p>不使用 CSRF token：本地服务无浏览器 cookie 会话，鉴权依赖自定义头 + 令牌。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** 开发与生产（file://）允许的来源。 */
    static final List<String> ALLOWED_ORIGINS = List.of("http://localhost:5173", "null");

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOrigins(ALLOWED_ORIGINS.toArray(new String[0]))
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("X-ICP-Token", "Content-Type", "Accept")
                .exposedHeaders("X-Trace-Id")
                .allowCredentials(false)
                .maxAge(3600);
    }
}
