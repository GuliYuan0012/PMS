package com.pms.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 客户端 IP 解析：只有请求来自可信代理时才信任 X-Forwarded-For / X-Real-IP，
 * 防止客户端伪造请求头绕过 IP 记录/风控。
 *
 * <p>可信代理列表来自 {@code app.security.trusted-proxies}（默认本机回环地址）。
 */
@Component
public class ClientIpResolver {

    private final Set<String> trustedProxies;

    public ClientIpResolver(@Value("${app.security.trusted-proxies:127.0.0.1,::1,0:0:0:0:0:0:0:1}") String proxies) {
        this.trustedProxies = Arrays.stream(proxies.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public String resolve(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remote = request.getRemoteAddr();
        if (remote != null && trustedProxies.contains(remote)) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                // 取首个地址（由可信代理写入的客户端地址），并校验为合法 IP 才采用
                String first = xff.split(",")[0].trim();
                if (isValidIp(first)) {
                    return first;
                }
            }
            String realIp = request.getHeader("X-Real-IP");
            if (realIp != null && isValidIp(realIp.trim())) {
                return realIp.trim();
            }
        }
        return (remote == null || remote.isBlank()) ? "unknown" : remote;
    }

    /** 是否来自可信代理（供测试/排查）。 */
    public boolean isTrustedProxy(String ip) {
        return ip != null && trustedProxies.contains(ip);
    }

    /** 简单合法的 IPv4 / IPv6 校验，拒绝逗号、空格、任意字符串。 */
    public static boolean isValidIp(String ip) {
        if (ip == null || ip.isEmpty() || ip.length() > 45) {
            return false;
        }
        if (ip.matches("^\\d{1,3}(\\.\\d{1,3}){3}$")) {
            for (String part : ip.split("\\.")) {
                if (Integer.parseInt(part) > 255) {
                    return false;
                }
            }
            return true;
        }
        return ip.matches("^[0-9a-fA-F]{0,4}(:[0-9a-fA-F]{0,4}){2,7}$");
    }
}
