package com.chennian.storytelling.api.config;

import com.chennian.storytelling.common.response.ServerResponseEntity;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;

/** Isolated SMS delivery for the two seeded shoppers. Only active in local acceptance. */
@RestController
@Profile("mall-core & acceptance")
@RequestMapping("/mall/login")
public class LocalMallLogin {
    private final StringRedisTemplate redis;
    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();
    private static final String INBOX = "acceptance:mall:sms:";
    public LocalMallLogin(StringRedisTemplate redis, JdbcTemplate db) { this.redis = redis; this.db = db; }
    public record MobileLogin(String mobile, UUID uuid, String code) { }

    private long buyer(String mobile) {
        List<Long> ids = db.queryForList("SELECT id FROM mall_user WHERE mobile=? AND status=1 AND source='acceptance'", Long.class, mobile);
        if (ids.size() != 1) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return ids.get(0);
    }

    @PostMapping("/sendSms")
    public ServerResponseEntity<?> send(@RequestBody MobileLogin request) {
        long id = buyer(request.mobile());
        UUID uuid = UUID.randomUUID();
        redis.opsForValue().set(INBOX + uuid, id + ":" + (100000 + random.nextInt(900000)), Duration.ofMinutes(2));
        return ServerResponseEntity.success(Map.of("uuid", uuid));
    }

    @PostMapping("/loginMobile")
    public ServerResponseEntity<?> login(@RequestBody MobileLogin request) {
        long id = buyer(request.mobile());
        String expected = redis.opsForValue().getAndDelete(INBOX + request.uuid());
        if (!(id + ":" + request.code()).equals(expected)) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        String token = "mall_" + UUID.randomUUID();
        db.update("UPDATE mall_user SET last_login_time=NOW() WHERE id=?", id);
        redis.opsForValue().set(MallIdentity.SESSION + token, Long.toString(id), Duration.ofHours(1));
        return ServerResponseEntity.success(Map.of("userId", id, "token", token));
    }

    @PostMapping("/logout")
    public ServerResponseEntity<?> logout(@RequestHeader("token") String token) {
        MallIdentity.userId();
        redis.delete(MallIdentity.SESSION + token);
        return ServerResponseEntity.success();
    }
}
