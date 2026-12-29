package com.campus.market.service;

import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;

/**
 * 模拟短信验证码服务。
 * <p>课程阶段不接入真实短信通道：验证码写入缓存并在服务端日志打印，
 * 通过 {@code campus.sms.echo-code} 控制是否在接口响应中回显，便于前端联调。
 * 上线时只需把 {@link #send} 中的日志替换为真实短信网关调用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsCodeService {

    private static final String CODE_KEY = "sms:code:";
    private static final String LIMIT_KEY = "sms:limit:";
    private static final Duration CODE_TTL = Duration.ofMinutes(5);
    private static final Duration SEND_INTERVAL = Duration.ofSeconds(60);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final CacheService cache;

    /** 是否在响应中回显验证码（仅开发环境开启） */
    @Value("${campus.sms.echo-code:true}")
    private boolean echoCode;

    /**
     * 发送验证码。
     *
     * @return 开启回显时返回验证码本身，否则返回 null
     */
    public String send(String phone) {
        if (!cache.setIfAbsent(LIMIT_KEY + phone, "1", SEND_INTERVAL)) {
            throw new BizException(ResultCode.TOO_MANY_REQUESTS, "验证码发送过于频繁，请 60 秒后再试");
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        cache.set(CODE_KEY + phone, code, CODE_TTL);
        log.info("[模拟短信] {} 的验证码为 {}（5 分钟内有效）", phone, code);
        return echoCode ? code : null;
    }

    /** 校验验证码，成功后立即失效，避免重复使用 */
    public void verify(String phone, String code) {
        String saved = cache.get(CODE_KEY + phone);
        if (saved == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "验证码已过期，请重新获取");
        }
        if (!saved.equals(code)) {
            throw new BizException(ResultCode.PARAM_ERROR, "验证码不正确");
        }
        cache.delete(CODE_KEY + phone);
    }
}
