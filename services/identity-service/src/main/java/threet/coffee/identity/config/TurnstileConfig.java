package threet.coffee.identity.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import threet.coffee.identity.service.TurnstileVerifier;

@Configuration
public class TurnstileConfig {
    @Bean
    TurnstileVerifier turnstileVerifier(
            @Value("${identity.turnstile.enabled:false}") boolean enabled,
            @Value("${identity.turnstile.site-key:}") String siteKey,
            @Value("${identity.turnstile.secret-key:}") String secretKey,
            @Value("${identity.turnstile.allowed-hostnames:}") String hostnames) {
        return new TurnstileVerifier(enabled, siteKey, secretKey, hostnames);
    }

    @Bean
    WebMvcConfigurer turnstileWebMvcConfigurer(TurnstileVerifier verifier) {
        Set<String> paths = Set.of("/api/auth/login", "/api/auth/register", "/api/auth/register/verify", "/api/auth/register/resend",
                "/api/auth/forgot-password", "/api/auth/forgot-password/otp", "/api/auth/forgot-password/verify-otp",
                "/api/auth/forgot-password/resend-otp",
                "/api/auth/reset-password", "/api/auth/google");
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                            Object handler) {
                        if ("POST".equals(request.getMethod())) {
                            verifier.verify(request.getHeader("X-Turnstile-Token"));
                        }
                        return true;
                    }
                }).addPathPatterns(paths.toArray(String[]::new));
            }
        };
    }
}
