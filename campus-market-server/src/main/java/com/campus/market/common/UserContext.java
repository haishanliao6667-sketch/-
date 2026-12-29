package com.campus.market.common;

/**
 * 登录用户上下文（ThreadLocal）。
 * <p>由 {@code JwtAuthenticationFilter} 在请求开始时写入、请求结束时清理。</p>
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    /** 未登录返回 null，用于「游客可浏览」的接口 */
    public static Long userIdOrNull() {
        LoginUser user = HOLDER.get();
        return user == null ? null : user.getUserId();
    }

    /** 必须登录，否则抛未授权异常 */
    public static Long requireUserId() {
        Long id = userIdOrNull();
        if (id == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return id;
    }

    public static boolean isAdmin() {
        LoginUser user = HOLDER.get();
        return user != null && user.isAdmin();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
