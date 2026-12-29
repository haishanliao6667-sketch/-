package com.campus.market.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * JWT 生成与解析。
 */
@Slf4j
@Component
public class JwtUtil {

    @Value("${campus.jwt.secret}")
    private String secret;

    @Value("${campus.jwt.expire-minutes:10080}")
    private long expireMinutes;

    @Value("${campus.jwt.issuer:campus-market}")
    private String issuer;

    private SecretKey key;

    @PostConstruct
    public void init() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("campus.jwt.secret 长度不足 32 字节，无法用于 HS256");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    /**
     * 生成令牌。
     *
     * @param userId   用户ID
     * @param nickname 昵称
     * @param roles    角色编码列表，可为空
     */
    public String generate(Long userId, String nickname, List<String> roles) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + expireMinutes * 60_000L);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("nickname", nickname)
                .claim("roles", roles == null ? Collections.emptyList() : roles)
                .issuer(issuer)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    /** 解析令牌，失败时抛出 JwtException，由调用方决定是否放行匿名请求 */
    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    @SuppressWarnings("unchecked")
    public List<String> roles(Claims claims) {
        Object roles = claims.get("roles");
        if (roles instanceof List<?> list) {
            return (List<String>) list;
        }
        return Collections.emptyList();
    }

    public long getExpireMinutes() {
        return expireMinutes;
    }
}
