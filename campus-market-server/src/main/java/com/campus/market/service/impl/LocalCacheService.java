package com.campus.market.service.impl;

import com.campus.market.service.CacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内本地缓存实现（开发环境未安装 Redis 时的降级方案）。
 * <p>语义与 Redis 实现保持一致，仅生存期限于单个 JVM 进程；
 * 因此<b>不支持多实例部署</b>，课程演示与单机开发场景下完全够用。</p>
 */
@Slf4j
public class LocalCacheService implements CacheService {

    /** 值 + 过期时间戳（0 表示永不过期） */
    private record Entry(String value, long expireAt) {
        boolean expired() {
            return expireAt > 0 && expireAt <= System.currentTimeMillis();
        }
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> sets = new ConcurrentHashMap<>();

    @Override
    public boolean isRedis() {
        return false;
    }

    @Override
    public String get(String key) {
        Entry entry = store.get(key);
        if (entry == null) {
            return null;
        }
        if (entry.expired()) {
            store.remove(key);
            return null;
        }
        return entry.value();
    }

    @Override
    public void set(String key, String value, Duration ttl) {
        store.put(key, new Entry(value, expireAt(ttl)));
    }

    @Override
    public synchronized boolean setIfAbsent(String key, String value, Duration ttl) {
        String current = get(key);
        if (current != null) {
            return false;
        }
        set(key, value, ttl);
        return true;
    }

    @Override
    public synchronized long increment(String key, long delta) {
        long next = parseLong(get(key)) + delta;
        // 计数器默认保留 7 天，避免长期滞留
        set(key, String.valueOf(next), Duration.ofDays(7));
        return next;
    }

    @Override
    public synchronized boolean setAdd(String key, String value) {
        return sets.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(value);
    }

    @Override
    public synchronized boolean setRemove(String key, String value) {
        Set<String> set = sets.get(key);
        return set != null && set.remove(value);
    }

    @Override
    public boolean setIsMember(String key, String value) {
        Set<String> set = sets.get(key);
        return set != null && set.contains(value);
    }

    @Override
    public Set<String> setMembers(String key) {
        Set<String> set = sets.get(key);
        return set == null ? Collections.emptySet() : new HashSet<>(set);
    }

    @Override
    public long setSize(String key) {
        Set<String> set = sets.get(key);
        return set == null ? 0L : set.size();
    }

    @Override
    public Set<String> setIntersect(String keyA, String keyB) {
        Set<String> a = sets.get(keyA);
        Set<String> b = sets.get(keyB);
        if (a == null || b == null) {
            return Collections.emptySet();
        }
        Set<String> result = new HashSet<>(a);
        result.retainAll(b);
        return result;
    }

    @Override
    public void expire(String key, Duration ttl) {
        Entry entry = store.get(key);
        if (entry != null) {
            store.put(key, new Entry(entry.value(), expireAt(ttl)));
        }
    }

    @Override
    public void delete(String key) {
        store.remove(key);
        sets.remove(key);
    }

    /** 每分钟清理一次过期键，避免内存缓慢增长 */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 60_000L)
    public void evictExpired() {
        int removed = 0;
        Iterator<Map.Entry<String, Entry>> it = store.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().expired()) {
                it.remove();
                removed++;
            }
        }
        if (removed > 0) {
            log.debug("本地缓存清理过期键 {} 个，当前 {} 个", removed, store.size());
        }
    }

    private long expireAt(Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            return 0L;
        }
        return System.currentTimeMillis() + ttl.toMillis();
    }

    private long parseLong(String value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
