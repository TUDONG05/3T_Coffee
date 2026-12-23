package threet.coffee.chatbot.config;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
@Configuration(proxyBeanMethods=false)
public class SecurityConfig {
 @Bean SecurityFilterChain securityFilterChain(HttpSecurity http,JwtAuthFilter jwt) throws Exception {
  return http.csrf(AbstractHttpConfigurer::disable)
   .sessionManagement(sm->sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
   .authorizeHttpRequests(auth->auth.requestMatchers(HttpMethod.GET,"/actuator/health","/actuator/health/**", "/actuator/prometheus", "/actuator/prometheus").permitAll()
    .requestMatchers(HttpMethod.POST,"/api/chat/messages").permitAll()
    .requestMatchers("/api/knowledge/**","/api/admin/chat/**").hasRole("ADMIN").anyRequest().denyAll())
   .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->res.setStatus(req.getRequestURI().startsWith("/api/knowledge/")||req.getRequestURI().startsWith("/api/admin/chat/")?401:403))
    .accessDeniedHandler((req,res,ex)->res.setStatus(403)))
   .addFilterBefore(jwt,UsernamePasswordAuthenticationFilter.class).build();
 }
}
