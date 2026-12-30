package dev.couriermq.config;

import dev.couriermq.controller.AdminApi;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Component
public class ApiAuthInterceptor implements HandlerInterceptor, WebMvcConfigurer {
    private final byte[] expected;

    public ApiAuthInterceptor(CourierMqSettings settings) {
        expected = ("Bearer " + settings.adminToken()).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod method) || !method.getBeanType().isAnnotationPresent(AdminApi.class)) {
            return true;
        }
        response.setHeader("Cache-Control", "no-store");
        String authorization = request.getHeader("Authorization");
        if (authorization == null
                || !MessageDigest.isEqual(expected, authorization.getBytes(StandardCharsets.UTF_8))) {
            response.setHeader("WWW-Authenticate", "Bearer");
            response.sendError(401);
            return false;
        }
        return true;
    }
}
