package com.campus.market.service.moderation;

import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 内容审核服务：文本机审的第一、二级。
 *
 * <pre>
 *   等级 3（拦截级）：直接拒绝发布，提示用户修改
 *   等级 2（复审级）：进入人工复审队列；先审后发模式下不可见，先发后审模式下照常展示
 *   等级 1（提醒级）：正常发布，标记提醒
 *   等级 0         ：放行
 * </pre>
 *
 * 图片审核与人工复审由管理后台模块负责，此处只做文本侧判定，
 * 保持职责单一、便于单测。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModerationService {

    public static final int LEVEL_PASS = 0;
    public static final int LEVEL_WARN = 1;
    public static final int LEVEL_REVIEW = 2;
    public static final int LEVEL_BLOCK = 3;

    /** 人工复核状态：无需复核。 */
    public static final int REVIEW_NONE = 0;
    /** 人工复核状态：待复核。 */
    public static final int REVIEW_PENDING = 1;
    /** 人工复核状态：已通过。 */
    public static final int REVIEW_APPROVED = 2;
    /** 人工复核状态：已驳回。 */
    public static final int REVIEW_REJECTED = 3;

    private final SensitiveWordEngine engine;

    /** 是否「先审后发」：true 时复审级内容需人工通过才可见 */
    @Value("${campus.moderation.pre-publish:false}")
    private boolean prePublish;

    @Getter
    public static class ModerationResult {
        /** 最高风险等级 */
        private final int level;
        /** 命中的词条 */
        private final Set<String> hits;
        /** 是否允许写入数据库（拦截级不允许） */
        private final boolean writable;
        /** 写入后是否对他人可见 */
        private final boolean visible;
        /** 提示文案 */
        private final String message;

        ModerationResult(int level, Set<String> hits, boolean writable, boolean visible, String message) {
            this.level = level;
            this.hits = hits;
            this.writable = writable;
            this.visible = visible;
            this.message = message;
        }

        public String hitText() {
            return hits.isEmpty() ? null : String.join(",", hits);
        }
    }

    /**
     * 审核一段或多段文本（标题 + 正文等一起判定，取最高风险）。
     */
    public ModerationResult check(String... texts) {
        Set<String> allHits = new LinkedHashSet<>();
        int maxLevel = LEVEL_PASS;

        for (String text : texts) {
            SensitiveWordEngine.MatchResult r = engine.match(text);
            if (r.hit()) {
                maxLevel = Math.max(maxLevel, r.getMaxLevel());
                allHits.addAll(r.getHits());
            }
        }

        if (maxLevel >= LEVEL_BLOCK) {
            log.info("内容被拦截，命中词：{}", allHits);
            return new ModerationResult(LEVEL_BLOCK, allHits, false, false,
                    "内容包含违规信息（" + String.join("、", allHits) + "），发布失败");
        }
        if (maxLevel == LEVEL_REVIEW) {
            return new ModerationResult(LEVEL_REVIEW, allHits, true, !prePublish,
                    prePublish ? "内容已提交审核，通过后可见" : "内容包含敏感信息，将进行人工复核");
        }
        if (maxLevel == LEVEL_WARN) {
            return new ModerationResult(LEVEL_WARN, allHits, true, true,
                    "内容包含疑似推广信息，请注意规范表达");
        }
        return new ModerationResult(LEVEL_PASS, Collections.emptySet(), true, true, "发布成功");
    }

    /** 审核不通过时统一抛异常 */
    public void checkOrThrow(String... texts) {
        ModerationResult result = check(texts);
        if (!result.isWritable()) {
            throw new BizException(ResultCode.CONTENT_REJECTED, result.getMessage());
        }
    }

    public boolean isPrePublish() {
        return prePublish;
    }

    /**
     * 按机审等级给出新建内容的人工复核初始状态。
     *
     * <p>复审级无论是先审后发还是先发后审，都要进入后台人工审核队列；
     * 两者的区别只体现在业务状态（是否先隐藏）上。</p>
     */
    public static int initialReviewStatus(int level) {
        return level >= LEVEL_REVIEW ? REVIEW_PENDING : REVIEW_NONE;
    }
}
