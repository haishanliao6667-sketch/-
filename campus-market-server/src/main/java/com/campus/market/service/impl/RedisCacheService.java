package com.campus.market.service.impl;

import com.campus.market.service.CacheService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.Collections;
import java.util.Set;

/**
 * 基于 Redis 的缓存实现。
 */
@RequiredArgsConstructor
public class RedisCacheService implements CacheService {

    private final StringRedisTemplate redis;

    @Override
    public boolean isRedis() {
        return true;
    }

    @Override
    public String get(String key) {
        return redis.opsForValue().get(key);
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            redis.opsForValue().set(key, value);
        } else {
            redis.opsForValue().set(key, value, ttl);
        }
    }

    @Override
    public boolean setIfAbsent(String key, String value, Duration ttl) {
        Boolean ok = (ttl == null)
                ? redis.opsForValue().setIfAbsent(key, value)
                : redis.opsForValue().setIfAbsent(key, value, ttl);
        return Boolean.TRUE.equals(ok);
    }

    @Override
    public long increment(String key, long delta) {
        Long value = redis.opsForValue().increment(key, delta);
        return value == null ? 0L : value;
    }

    @Override
    public boolean setAdd(String key, String value) {
        Long added = redis.opsForSet().add(key, value);
        return added != null && added > 0;
    }

    @Override
    public boolean setRemove(String key, String value) {
        Long removed = redis.opsForSet().remove(key, value);
        return removed != null && removed > 0;
    }

    @Override
    public boolean setIsMember(String key, String value) {
        return Boolean.TRUE.equals(redis.opsForSet().isMember(key, value));
    }

    @Override
    public Set<String> setMembers(String key) {
        Set<String> members = redis.opsForSet().members(key);
        return members == null ? Collections.emptySet() : members;
    }

    @Override
    public long setSize(String key) {
        Long size = redis.opsForSet().size(key);
        return size == null ? 0L : size;
    }

    @Override
    public Set<String> setIntersect(String keyA, String keyB) {
        Set<String> result = redis.opsForSet().intersect(keyA, keyB);
        return result == null ? Collections.emptySet() : result;
    }

    @Override
    public void expire(String key, Duration ttl) {
        redis.expire(key, ttl);
    }

    @Override
    public void delete(String key) {
        redis.delete(key);
    }
}
