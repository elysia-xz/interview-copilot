package com.interviewcopilot.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.common.api.ApiError;
import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.common.logging.TraceIdFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 本地令牌校验过滤器（TASK-008）。
 *
 * <p>规则（API.md §1.4）：
 * <ul>
 *   <li>放行 {@code OPTIONS} 预检；</li>
 *   <li>放行 {@code GET /health}（唯一公开端点）；</li>
 *   <li>其余请求必须携带 {@code X-ICP-Token}，缺失或错误一律 401 {@code SECURITY_UNAUTHORIZED}
 *       （不区分"缺失/错误"，避免枚举），响应体为统一失败信封。</li>
 * </ul>
 *
 * <p>顺序：在 {@link TraceIdFilter} 之后、Controller 之前。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class LocalTokenFilter extends OncePerRequestFilter {

    public static final String TOKEN_HEADER = "X-ICP-Token";
    private static final Logger log = LoggerFactory.getLogger(LocalTokenFilter.class);

    private final LocalTokenService tokenService;
    private final ObjectMapper objectMapper;

    public LocalTokenFilter(LocalTokenService tokenService, ObjectMapper objectMapper) {
        this.tokenService = tokenService;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        return "GET".equalsIgnoreCase(request.getMethod()) && "/health".equals(pathWithinContext(request));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {

        String provided = request.getHeader(TOKEN_HEADER);
        if (tokenService.matches(provided)) {
            chain.doFilter(request, response);
            return;
        }

        // 只记录方法与路径，不记录令牌（缺失或错误都不回显）
        log.warn("rejected unauthorized request: {} {}", request.getMethod(), pathWithinContext(request));
        writeUnauthorized(response);
    }

    private void writeUnauthorized(HttpServletResponse response) throws IOException {
        ApiError error = ApiError.of(
                ErrorCode.SECURITY_UNAUTHORIZED.name(), ErrorCode.SECURITY_UNAUTHORIZED.defaultMessage());
        ApiResponse<Void> body = ApiResponse.fail(error, MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY));

        response.setStatus(ErrorCode.SECURITY_UNAUTHORIZED.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(objectMapper.writeValueAsString(body));
        response.getWriter().flush();
    }

    private static String pathWithinContext(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            return uri.substring(context.length());
        }
        return uri;
    }
}
