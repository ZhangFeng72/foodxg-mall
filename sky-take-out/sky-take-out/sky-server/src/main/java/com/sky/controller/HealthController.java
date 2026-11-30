package com.sky.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查接口，供 Render 等平台的 healthCheckPath 使用。
 * <p>
 * 之所以不用静态文件做健康检查：静态文件能返回 200 只能说明应用进程活着，
 * 数据库连不上时静态检查仍然是绿的，会把坏部署标记成 Live。
 * 这里真实执行一次 SELECT 1，数据库不可用就返回 503。
 * Redis 属于可降级依赖（业务侧有默认值兜底），不可用时只记录状态，不影响整体健康。
 */
@RestController
@Slf4j
public class HealthController {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private RedisConnectionFactory redisConnectionFactory;

    @GetMapping("/healthz")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        boolean dbUp = checkDatabase();
        boolean redisUp = checkRedis();
        body.put("status", dbUp ? "ok" : "down");
        body.put("db", dbUp ? "up" : "down");
        body.put("redis", redisUp ? "up" : "down");
        body.put("time", java.time.LocalDateTime.now().toString());
        return dbUp
                ? ResponseEntity.ok(body)
                : ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body);
    }

    private boolean checkDatabase() {
        try {
            Integer one = jdbcTemplate.queryForObject("select 1", Integer.class);
            return one != null && one == 1;
        } catch (Exception ex) {
            log.warn("健康检查：数据库不可用 {}", ex.getMessage());
            return false;
        }
    }

    private boolean checkRedis() {
        try (RedisConnection connection = redisConnectionFactory.getConnection()) {
            return "PONG".equalsIgnoreCase(connection.ping());
        } catch (Exception ex) {
            log.warn("健康检查：Redis 不可用 {}", ex.getMessage());
            return false;
        }
    }
}
