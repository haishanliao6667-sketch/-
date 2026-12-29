package com.campus.market.service;

import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import com.campus.market.entity.User;
import com.campus.market.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

/**
 * 用户处罚：禁言 / 封禁 / 解除。
 *
 * <p>单独抽出来，是因为<b>举报处置</b>和<b>后台用户管理</b>两条入口都要用：
 * 前者从举报单反查作者再处罚，后者由管理员直接在用户列表上操作。
 * 两处写同一段逻辑，很容易一处改了另一处忘，所以收在一个地方。</p>
 *
 * <p>处罚时长换算成 {@code ban_until} 到期时间；解封时置空。
 * 到期的处罚不会自动写回 {@code status}，而是在发送私信/发布等入口按
 * 「status=1 且 ban_until 已过」视为正常 —— 这样不需要定时任务兜底。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SanctionService {

    public static final String MUTE = "MUTE";
    public static final String BAN = "BAN";
    public static final String UNBAN = "UNBAN";

    /** 用户状态 */
    public static final int USER_NORMAL = 0;
    public static final int USER_MUTED = 1;
    public static final int USER_BANNED = 2;

    private static final int DEFAULT_DAYS = 7;

    private final UserMapper userMapper;
    private final NotificationService notificationService;

    /**
     * 执行处罚。
     *
     * @return 中文处置描述，写进举报单与审计日志
     */
    @Transactional
    public String apply(Long userId, String action, Integer days, String reason) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ResultCode.NOT_FOUND, "用户不存在");
        }
        String normalized = action == null ? "" : action.trim().toUpperCase();
        int duration = days == null || days <= 0 ? DEFAULT_DAYS : days;
        LocalDateTime until = LocalDateTime.now().plusDays(duration);
        String note = StringUtils.hasText(reason) ? reason.trim() : "违反社区规范";

        User patch = new User();
        patch.setId(userId);
        String description;
        switch (normalized) {
            case MUTE -> {
                patch.setStatus(USER_MUTED);
                patch.setBanUntil(until);
                description = "禁言 " + duration + " 天";
            }
            case BAN -> {
                patch.setStatus(USER_BANNED);
                patch.setBanUntil(until);
                description = "封禁 " + duration + " 天";
            }
            case UNBAN -> {
                patch.setStatus(USER_NORMAL);
                // 置空串而非 null：MyBatis-Plus 默认跳过 null 字段，用 null 清不掉解封时间
                patch.setBanUntil(null);
                description = "解除处罚";
            }
            default -> throw new BizException(ResultCode.PARAM_ERROR, "处置动作不支持：" + action);
        }
        userMapper.updateById(patch);
        if (UNBAN.equals(normalized)) {
            clearBanUntil(userId);
        }

        notificationService.push(userId, NotificationService.TYPE_SYSTEM,
                "账号处罚通知",
                "你的账号被" + description + "，原因：" + note + "。如有异议可联系管理员申诉。",
                NotificationService.TARGET_USER, userId, null);

        log.info("用户 {} 被执行 {}（{}），原因：{}", userId, normalized, duration, note);
        return description;
    }

    /** 解封时把 ban_until 真正清成 NULL（updateById 会跳过 null 字段） */
    private void clearBanUntil(Long userId) {
        userMapper.update(null, com.baomidou.mybatisplus.core.toolkit.Wrappers.<User>lambdaUpdate()
                .eq(User::getId, userId)
                .set(User::getBanUntil, null));
    }
}
