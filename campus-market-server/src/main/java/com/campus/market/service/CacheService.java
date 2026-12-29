package com.campus.market.service;

import java.time.Duration;
import java.util.Set;

/**
 * 缓存抽象。
 * <p>存在两种实现：Redis（生产）与进程内本地缓存（开发环境未安装 Redis 时的降级方案）。
 * 业务代码只依赖本接口，因此换实现不影响任何业务逻辑。</p>
 *
 * <p>本接口刻意只覆盖项目用到的能力：字符串缓存、计数器、集合运算。</p>
 */
public interface CacheService {

    /** 当前实现是否为 Redis，便于启动日志与监控区分 */
    boolean isRedis();

    String get(String key);

    void set(String key, String value, Duration ttl);

    /** 仅当 key 不存在时写入，返回是否写入成功（用于分布式锁与防重） */
    boolean setIfAbsent(String key, String value, Duration ttl);

    long increment(String key, long delta);

    /** 集合去重添加，返回是否首次添加（点赞防重的核心） */
    boolean setAdd(String key, String value);

    boolean setRemove(String key, String value);

    boolean setIsMember(String key, String value);

    Set<String> setMembers(String key);

    long setSize(String key);

    /** 两个集合的交集（共同好友） */
    Set<String> setIntersect(String keyA, String keyB);

    void expire(String key, Duration ttl);

    void delete(String key);
}
