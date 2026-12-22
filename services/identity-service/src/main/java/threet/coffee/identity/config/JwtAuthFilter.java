package threet.coffee.identity.config;

import java.io.IOException;
import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import threet.coffee.identity.service.JwtService;
import threet.coffee.identity.entity.UserStatus;
import threet.coffee.identity.repository.UserRepository;

@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserRepository users;

    public JwtAuthFilter(JwtService jwtService, UserRepository users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = jwtService.parse(header.substring(7));
                List<String> roles = (List<String>) claims.get("roles", List.class);
                Long version = claims.get("accessVersion", Long.class);
                // Tokens issued before the access-version migration belong to version zero.
                boolean current = users.findById(Long.valueOf(claims.getSubject()))
                        .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                        .filter(user -> List.of(user.getRole().name()).equals(roles))
                        .filter(user -> user.getAccessVersion() == (version == null ? 0L : version))
                        .isPresent();
                if (!current) throw new JwtException("Account access has changed");
                List<SimpleGrantedAuthority> authorities = roles == null ? List.of()
                        : roles.stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList();
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (JwtException | IllegalArgumentException ex) {
                SecurityContextHolder.clearContext();
            }
        }
        chain.doFilter(request, response);
    }
}
