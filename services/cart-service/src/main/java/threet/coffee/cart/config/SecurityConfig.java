package threet.coffee.cart.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CartJwtFilter jwt) throws Exception {
        // Stateless bearer authentication; each cart operation is scoped to the verified subject.
        return http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint((req, res, ex) -> res.setStatus(401)))
                .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/prometheus", "/actuator/prometheus").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/cart").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/cart/items", "/api/cart/consume").authenticated()
                .requestMatchers(HttpMethod.PUT, "/api/cart/items/*").authenticated()
                .requestMatchers(HttpMethod.DELETE, "/api/cart", "/api/cart/items/*").authenticated()
                .anyRequest().denyAll())
                .build();
    }
}
