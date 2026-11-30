package com.sky.properties;

import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.security.SecureRandom;
import java.util.Base64;

@Component
@ConfigurationProperties(prefix = "sky.jwt")
@Data
@Slf4j
public class JwtProperties {

    /**
     * 管理端员工生成jwt令牌相关配置
     */
    private String adminSecretKey;
    private long adminTtl;
    private String adminTokenName;

    /**
     * 用户端微信用户生成jwt令牌相关配置
     */
    private String userSecretKey;
    private long userTtl;
    private String userTokenName;

    /**
     * 未通过环境变量提供密钥时，启动阶段随机生成。
     * <p>
     * 这样可以彻底避免「itcast / itheima」这类公开默认密钥在公网被用来伪造令牌；
     * 代价是未配置密钥时重启会使已签发的令牌失效（重新登录即可）。
     * 生产环境应显式配置 SKY_JWT_ADMIN_SECRET_KEY / SKY_JWT_USER_SECRET_KEY，
     * 否则多实例部署之间令牌互不认可。
     */
    @PostConstruct
    public void fillMissingSecretKeys() {
        if (isBlank(adminSecretKey)) {
            adminSecretKey = randomKey();
            log.warn("未配置 SKY_JWT_ADMIN_SECRET_KEY，已随机生成管理端 JWT 密钥（重启后失效），生产环境请显式配置");
        }
        if (isBlank(userSecretKey)) {
            userSecretKey = randomKey();
            log.warn("未配置 SKY_JWT_USER_SECRET_KEY，已随机生成用户端 JWT 密钥（重启后失效），生产环境请显式配置");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String randomKey() {
        byte[] key = new byte[48];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }

}
