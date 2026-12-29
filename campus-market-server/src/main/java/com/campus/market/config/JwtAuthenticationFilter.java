package com.campus.market.config;

import com.campus.market.common.LoginUser;
import com.campus.market.common.UserContext;
import com.campus.market.util.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * JWT 认证过滤器。
 * <p>解析 Authorization 头中的令牌；解析失败不直接拒绝，而是按匿名请求继续，
 * 由 Spring Security 的授权规则决定是否放行——这样「游客可浏览」的接口才能正常工作。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtUtil jwtUtil;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {
        try {
            String token = resolveToken(request);
            if (StringUtils.hasText(token)) {
                Claims claims = jwtUtil.parse(token);
                Long userId = Long.valueOf(claims.getSubject());
                String nickname = claims.get("nickname", String.class);
                List<String> roles = jwtUtil.roles(claims);

                LoginUser loginUser = new LoginUser(userId, nickname, roles);
                UserContext.set(loginUser);
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(loginUser, null, toAuthorities(roles)));
            }
            chain.doFilter(request, response);
        } catch (Exception e) {
            log.debug("令牌解析失败，按匿名请求处理：{}", e.getMessage());
            chain.doFilter(request, response);
        } finally {
            UserContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (StringUtils.hasText(header) && header.startsWith(PREFIX)) {
            return header.substring(PREFIX.length()).trim();
        }
        // WebSocket 握手无法自定义请求头，允许通过查询参数传递
        String param = request.getParameter("token");
        return StringUtils.hasText(param) ? param : null;
    }

    /** SUPER_ADMIN -> ROLE_ADMIN，便于用 hasRole("ADMIN") 表达 */
    private List<SimpleGrantedAuthority> toAuthorities(List<String> roles) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (roles == null) {
            return authorities;
        }
        for (String role : roles) {
            switch (role) {
                case "SUPER_ADMIN" -> authorities.add(new SimpleGrantedAuthority("ROLE_ADMIN"));
                case "MODERATOR" -> authorities.add(new SimpleGrantedAuthority("ROLE_MODERATOR"));
                case "SUPPORT" -> authorities.add(new SimpleGrantedAuthority("ROLE_SUPPORT"));
                default -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
        }
        return authorities;
    }
}
