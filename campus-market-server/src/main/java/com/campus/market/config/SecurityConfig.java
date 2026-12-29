package com.campus.market.config;

import com.campus.market.common.Result;
import com.campus.market.common.ResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.io.IOException;
import java.util.List;

/**
 * 安全配置：无状态 JWT 鉴权 + 接口级授权。
 * <p>放行策略遵循「游客可浏览、互动需登录、发布需认证、后台需角色」。</p>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(reg -> reg
                        // 开放：登录注册、接口文档、上传文件访问、WebSocket 握手、管理后台静态页
                        .requestMatchers("/api/v1/auth/**", "/doc.html", "/v3/api-docs/**",
                                "/swagger-ui/**", "/swagger-ui.html", "/webjars/**",
                                "/uploads/**", "/ws/**", "/error",
                                "/admin", "/admin/**").permitAll()
                        // 游客可浏览：信息流、详情、搜索、类目
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/posts/feed", "/api/v1/posts/*",
                                "/api/v1/posts/*/comments",
                                "/api/v1/items", "/api/v1/items/*", "/api/v1/items/*/related",
                                "/api/v1/users/*/profile", "/api/v1/users/*/posts", "/api/v1/users/*/items",
                                "/api/v1/users/*/reviews",
                                "/api/v1/search", "/api/v1/categories/**", "/api/v1/topics/**",
                                "/api/v1/campuses").permitAll()
                        // 管理后台：三种角色之一即可，具体操作在方法级用 @PreAuthorize 细化
                        .requestMatchers("/api/v1/admin/**").hasAnyRole("ADMIN", "MODERATOR", "SUPPORT")
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> writeJson(res, ResultCode.UNAUTHORIZED))
                        .accessDeniedHandler((req, res, e) -> writeJson(res, ResultCode.FORBIDDEN)))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private void writeJson(HttpServletResponse res, ResultCode code) throws IOException {
        res.setStatus(code == ResultCode.UNAUTHORIZED ? 401 : 403);
        res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write(objectMapper.writeValueAsString(Result.fail(code)));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOriginPatterns(List.of("*"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
