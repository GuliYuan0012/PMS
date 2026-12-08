package com.pms.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * JWT 签发与解析。
 *
 * <p>密钥与过期时间全部来自环境变量（`JWT_SECRET` / `app.jwt.expire-minutes`），
 * 不在代码中写死。载荷只放 userId、phone、userType、staffRole，
 * **不放权限点列表**（见 docs/04-权限.md §七）。
 */
@Component
public class JwtTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenProvider.class);

    private final SecretKey key;
    private final long expireSeconds;

    public JwtTokenProvider(@Value("${app.jwt.secret}") String secret,
                            @Value("${app.jwt.expire-minutes:120}") long expireMinutes) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT 密钥长度不足 32 字节，请检查环境变量 JWT_SECRET");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expireSeconds = expireMinutes * 60;
    }

    public long getExpireSeconds() {
        return expireSeconds;
    }

    public String createToken(UserPrincipal principal) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(principal.userId()))
                .claim("phone", principal.phone())
                .claim("userType", principal.userType())
                .claim("staffRole", principal.staffRole())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expireSeconds)))
                .signWith(key)
                .compact();
    }

    /** 解析并校验令牌；失败返回 null（调用方按未认证处理）。 */
    public UserPrincipal parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new UserPrincipal(
                    Long.valueOf(claims.getSubject()),
                    claims.get("phone", String.class),
                    claims.get("userType", String.class),
                    claims.get("staffRole", String.class));
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("令牌解析失败: {}", ex.getMessage());
            return null;
        }
    }
}
