package com.wandermate.api.config;

import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class AgentInternalTokenFilter extends OncePerRequestFilter {
    public static final String TOKEN_HEADER = "X-WanderMate-Agent-Token";
    private static final String INTERNAL_PREFIX = "/internal/v1/agent";

    private final AgentInternalProperties properties;
    private final ObjectMapper objectMapper;

    public AgentInternalTokenFilter(AgentInternalProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(INTERNAL_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String configured = properties.getInternalToken();
        if (configured == null || configured.isBlank()) {
            reject(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "AGENT_INTERNAL_TOKEN_NOT_CONFIGURED", "Agent 内部接口尚未配置服务令牌");
            return;
        }
        String supplied = request.getHeader(TOKEN_HEADER);
        if (supplied == null || !constantTimeEquals(configured, supplied)) {
            reject(response, HttpServletResponse.SC_UNAUTHORIZED,
                "AGENT_INTERNAL_UNAUTHORIZED", "Agent 内部接口凭证无效");
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean constantTimeEquals(String expected, String supplied) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    private void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        objectMapper.writeValue(response.getWriter(), Map.of("error", Map.of(
            "code", code,
            "message", message,
            "details", List.of(),
            "requestId", UUID.randomUUID().toString()
        )));
    }
}
