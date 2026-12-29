package com.campus.market.config;

import com.campus.market.service.CacheService;
import com.campus.market.service.impl.LocalCacheService;
import com.campus.market.service.impl.RedisCacheService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 缓存装配：优先 Redis，探测失败则降级为进程内缓存。
 * <p>这样「开发环境没装 Redis」不会阻塞启动，装上之后重启即自动切换。</p>
 */
@Slf4j
@Configuration
public class CacheConfig {

    @Bean
    public CacheService cacheService(ObjectProvider<StringRedisTemplate> redisProvider) {
        StringRedisTemplate template = redisProvider.getIfAvailable();
        if (template != null) {
            try {
                String pong = template.execute((RedisCallback<String>) connection -> connection.ping());
                log.info("缓存实现：Redis（PING 返回 {}）", pong);
                return new RedisCacheService(template);
            } catch (Exception e) {
                log.warn("Redis 不可用（{}），已自动降级为进程内缓存；"
                        + "点赞计数、好友集合等功能仍可正常使用，但不支持多实例部署。", e.getMessage());
            }
        }
        log.info("缓存实现：进程内本地缓存（LocalCacheService）");
        return new LocalCacheService();
    }
}
