package com.yitinsun.orders.api;

import java.io.IOException;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class LegalPathFilter extends OncePerRequestFilter {

    private static final Pattern ORDER_ID = Pattern.compile(
            "^/api/v1/orders/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (allowed(request.getMethod(), pathOf(request))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
    }

    static boolean allowed(String method, String path) {
        if ("POST".equals(method) && "/api/v1/orders".equals(path)) {
            return true;
        }
        if (!"GET".equals(method)) {
            return false;
        }
        return ORDER_ID.matcher(path).matches()
                || "/actuator/health".equals(path)
                || "/actuator/health/liveness".equals(path)
                || "/actuator/health/readiness".equals(path)
                || "/v3/api-docs".equals(path)
                || "/v3/api-docs/swagger-config".equals(path)
                || "/swagger-ui.html".equals(path)
                || path.startsWith("/swagger-ui/");
    }

    private static String pathOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        if (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        return uri;
    }
}
