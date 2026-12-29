package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.LoginUser;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.UserSanctionRequest;
import com.campus.market.dto.WordSaveRequest;
import com.campus.market.entity.AuditLog;
import com.campus.market.entity.Item;
import com.campus.market.entity.Order;
import com.campus.market.entity.Post;
import com.campus.market.entity.Report;
import com.campus.market.entity.SensitiveWord;
import com.campus.market.entity.User;
import com.campus.market.mapper.AuditLogMapper;
import com.campus.market.mapper.FriendshipMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.MessageMapper;
import com.campus.market.mapper.OrderMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.ReportMapper;
import com.campus.market.mapper.SensitiveWordMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.service.moderation.ModerationService;
import com.campus.market.service.moderation.SensitiveWordEngine;
import com.campus.market.util.MaskUtil;
import com.campus.market.vo.AdminUserVO;
import com.campus.market.vo.AuditContentVO;
import com.campus.market.vo.DashboardVO;
import com.campus.market.vo.VerifyApplyVO;
import com.campus.market.vo.WordVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 管理后台：学号认证审核（M1 认证分级的后台侧，M10 的第一块）。
 *
 * <p>在它做出来之前，本地只能靠 {@code UPDATE t_user SET verify_status=2} 造测试数据；
 * 有了它，「提交认证 → 后台通过 → 立刻能发布」这条链路才闭环。</p>
 *
 * <p>两次写操作都会：① 校验申请处于待审核；② 落一条 {@code t_audit_log} 审计记录；
 * ③ 给申请人推一条站内信。审核结论对申请人可见，避免「提交后石沉大海」。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminService {

    /** 认证状态 */
    public static final int VERIFY_NONE = 0;
    public static final int VERIFY_PENDING = 1;
    public static final int VERIFY_PASSED = 2;
    public static final int VERIFY_REJECTED = 3;

    private static final int MAX_PAGE_SIZE = 50;

    private final UserMapper userMapper;
    private final AuditLogMapper auditLogMapper;
    private final NotificationService notificationService;
    private final SanctionService sanctionService;
    private final PostMapper postMapper;
    private final ItemMapper itemMapper;
    private final OrderMapper orderMapper;
    private final ReportMapper reportMapper;
    private final SensitiveWordMapper sensitiveWordMapper;
    private final SensitiveWordEngine sensitiveWordEngine;
    private final MessageMapper messageMapper;
    private final FriendshipMapper friendshipMapper;

    /** 待审核队列，按提交先后排序（先来先审） */
    public PageResult<VerifyApplyVO> pendingVerifications(long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<User> result = userMapper.selectPage(new Page<>(safePage, safeSize),
                Wrappers.<User>lambdaQuery()
                        .eq(User::getVerifyStatus, VERIFY_PENDING)
                        .orderByAsc(User::getId));
        List<VerifyApplyVO> records = new ArrayList<>(result.getRecords().size());
        for (User user : result.getRecords()) {
            records.add(toVO(user));
        }
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /** 认证通过 */
    @Transactional
    public void approve(Long userId, String remark) {
        User user = requirePending(userId);

        User patch = new User();
        patch.setId(userId);
        patch.setVerifyStatus(VERIFY_PASSED);
        // MyBatis-Plus 默认忽略 null 字段，清空驳回原因要显式置空字符串
        patch.setVerifyRemark("");
        userMapper.updateById(patch);

        audit("VERIFY_APPROVE", userId, "认证通过：" + user.getStudentNo()
                + (StringUtils.hasText(remark) ? "，备注：" + remark.trim() : ""));
        notifyApplicant(userId, "学号认证已通过",
                "你的校园身份已认证，现在可以发布动态、发布商品与下单交易了。");

        log.info("管理员 {} 通过用户 {} 的学号认证", currentAdminId(), userId);
    }

    /** 认证驳回，原因会下发给申请人 */
    @Transactional
    public void reject(Long userId, String remark) {
        if (!StringUtils.hasText(remark)) {
            throw new BizException(ResultCode.PARAM_ERROR, "驳回必须填写原因");
        }
        User user = requirePending(userId);

        User patch = new User();
        patch.setId(userId);
        patch.setVerifyStatus(VERIFY_REJECTED);
        patch.setVerifyRemark(remark.trim());
        userMapper.updateById(patch);

        audit("VERIFY_REJECT", userId, "认证驳回：" + user.getStudentNo() + "，原因：" + remark.trim());
        notifyApplicant(userId, "学号认证未通过", remark.trim() + "；请核对后重新提交。");

        log.info("管理员 {} 驳回用户 {} 的学号认证：{}", currentAdminId(), userId, remark.trim());
    }

    /* ------------------------------------------------------------------ */
    /* 内部方法                                                            */
    /* ------------------------------------------------------------------ */

    private User requirePending(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if (user.getVerifyStatus() == null || user.getVerifyStatus() != VERIFY_PENDING) {
            throw new BizException(ResultCode.PARAM_ERROR,
                    "该用户不在待审核状态（当前状态 " + user.getVerifyStatus() + "）");
        }
        return user;
    }

    private Long currentAdminId() {
        LoginUser admin = UserContext.get();
        return admin == null ? 0L : admin.getUserId();
    }

    /** 管理操作留痕，出问题能倒查是谁批的 */
    private void audit(String action, Long targetId, String detail) {
        LoginUser admin = UserContext.get();
        try {
            AuditLog entry = new AuditLog();
            entry.setAdminId(admin == null || admin.getUserId() == null ? 0L : admin.getUserId());
            entry.setAdminName(admin == null ? null : admin.getNickname());
            entry.setAction(action);
            entry.setTargetType("USER");
            entry.setTargetId(targetId == null ? 0L : targetId);
            entry.setDetail(detail);
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            // 审计失败不阻断业务，但必须留痕到应用日志
            this.log.error("审计日志写入失败：action={} target={} detail={}", action, targetId, detail, e);
        }
    }

    private void notifyApplicant(Long userId, String title, String content) {
        notificationService.push(userId, NotificationService.TYPE_AUDIT, title, content,
                NotificationService.TARGET_USER, userId, currentAdminId());
    }

    private VerifyApplyVO toVO(User user) {
        VerifyApplyVO vo = new VerifyApplyVO();
        vo.setUserId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setAvatarUrl(user.getAvatarUrl());
        vo.setStudentNo(user.getStudentNo());
        vo.setRealName(user.getRealName());
        vo.setCollege(user.getCollege());
        vo.setMajor(user.getMajor());
        vo.setGrade(user.getGrade());
        vo.setVerifyStatus(user.getVerifyStatus());
        vo.setVerifyRemark(user.getVerifyRemark());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }

    /* ================================================================== */
    /* 用户管理（M10-01）                                                  */
    /* ================================================================== */

    public PageResult<AdminUserVO> users(String keyword, Integer status, Integer verifyStatus,
                                         long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        var wrapper = Wrappers.<User>lambdaQuery();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(User::getNickname, kw)
                    .or().like(User::getPhone, kw)
                    .or().like(User::getStudentNo, kw)
                    .or().like(User::getRealName, kw));
        }
        if (status != null) {
            wrapper.eq(User::getStatus, status);
        }
        if (verifyStatus != null) {
            wrapper.eq(User::getVerifyStatus, verifyStatus);
        }
        wrapper.orderByDesc(User::getId);

        Page<User> result = userMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<AdminUserVO> records = result.getRecords().stream()
                .map(this::toAdminUserVO)
                .collect(Collectors.toList());
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /** 禁言 / 封禁 / 解除 */
    @Transactional
    public void sanction(Long userId, UserSanctionRequest req) {
        String description = sanctionService.apply(userId, req.getAction(), req.getDays(), req.getReason());
        audit("USER_SANCTION", userId,
                description + (StringUtils.hasText(req.getReason()) ? "：" + req.getReason().trim() : ""));
    }

    /* ================================================================== */
    /* 敏感词库维护（M10-06）                                              */
    /* ================================================================== */

    public PageResult<WordVO> words(String keyword, Integer level, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        var wrapper = Wrappers.<SensitiveWord>lambdaQuery();
        if (StringUtils.hasText(keyword)) {
            wrapper.like(SensitiveWord::getWord, keyword.trim());
        }
        if (level != null) {
            wrapper.eq(SensitiveWord::getLevel, level);
        }
        wrapper.orderByDesc(SensitiveWord::getId);

        Page<SensitiveWord> result = sensitiveWordMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<WordVO> records = result.getRecords().stream().map(this::toWordVO).collect(Collectors.toList());
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /**
     * 新增或修改词条。
     *
     * <p>改完必须调用 {@link SensitiveWordEngine#reload()}，否则内存里的 Trie 还是旧的 ——
     * 词库改了却不生效，是这类功能最常见的坑。</p>
     */
    @Transactional
    public Long saveWord(WordSaveRequest req) {
        boolean creating = req.getId() == null;
        if (!StringUtils.hasText(req.getWord())) {
            throw new BizException(ResultCode.PARAM_ERROR, "词条不能为空");
        }
        String word = req.getWord().trim();

        Long duplicated = sensitiveWordMapper.selectCount(Wrappers.<SensitiveWord>lambdaQuery()
                .eq(SensitiveWord::getWord, word)
                .ne(!creating, SensitiveWord::getId, req.getId()));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(ResultCode.WORD_EXISTS);
        }

        SensitiveWord entity = creating ? new SensitiveWord() : sensitiveWordMapper.selectById(req.getId());
        if (entity == null) {
            throw new BizException(ResultCode.NOT_FOUND, "词条不存在");
        }
        if (req.getLevel() != null) {
            if (req.getLevel() < 1 || req.getLevel() > 3) {
                throw new BizException(ResultCode.PARAM_ERROR, "等级取值 1提醒 / 2复审 / 3拦截");
            }
            entity.setLevel(req.getLevel());
        } else if (entity.getLevel() == null) {
            entity.setLevel(1);
        }
        entity.setWord(word);
        if (StringUtils.hasText(req.getCategory())) {
            entity.setCategory(req.getCategory().trim());
        }
        entity.setEnabled(Boolean.FALSE.equals(req.getEnabled()) ? 0 : 1);

        if (creating) {
            entity.setHitCount(0);
            sensitiveWordMapper.insert(entity);
        } else {
            sensitiveWordMapper.updateById(entity);
        }
        sensitiveWordEngine.reload();
        audit(creating ? "WORD_CREATE" : "WORD_UPDATE", entity.getId(),
                word + "（" + WordVO.levelText(entity.getLevel()) + "）");
        return entity.getId();
    }

    @Transactional
    public void deleteWord(Long id) {
        SensitiveWord word = sensitiveWordMapper.selectById(id);
        if (word == null) {
            throw new BizException(ResultCode.NOT_FOUND, "词条不存在");
        }
        sensitiveWordMapper.deleteById(id);
        sensitiveWordEngine.reload();
        audit("WORD_DELETE", id, word.getWord());
    }

    /* ================================================================== */
    /* 内容审核队列（M10-02）                                              */
    /* ================================================================== */

    /**
     * 待审内容列表。
     *
     * @param type post / item，缺省 post
     */
    public PageResult<AuditContentVO> pendingContents(String type, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        boolean isItem = "item".equalsIgnoreCase(type);

        if (isItem) {
            Page<Item> result = itemMapper.selectPage(new Page<>(safePage, safeSize),
                    Wrappers.<Item>lambdaQuery()
                            .eq(Item::getReviewStatus, ModerationService.REVIEW_PENDING)
                            .orderByAsc(Item::getId));
            List<AuditContentVO> records = result.getRecords().stream()
                    .map(this::toItemAuditVO).collect(Collectors.toList());
            return PageResult.of(result.getTotal(), safePage, safeSize, records);
        }
        Page<Post> result = postMapper.selectPage(new Page<>(safePage, safeSize),
                Wrappers.<Post>lambdaQuery()
                        .eq(Post::getReviewStatus, ModerationService.REVIEW_PENDING)
                        .orderByAsc(Post::getId));
        List<AuditContentVO> records = result.getRecords().stream()
                .map(this::toPostAuditVO).collect(Collectors.toList());
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /** 审核通过：先审后发的待审内容转为正常/在售；先发后审的已发布内容保持原业务状态。 */
    @Transactional
    public void approveContent(String type, Long id) {
        if ("item".equalsIgnoreCase(type)) {
            Item item = itemMapper.selectById(id);
            if (item == null) {
                throw new BizException(ResultCode.NOT_FOUND, "商品不存在");
            }
            boolean wasPendingPublish = Integer.valueOf(0).equals(item.getStatus());
            var update = Wrappers.<Item>lambdaUpdate()
                    .eq(Item::getId, id)
                    .eq(Item::getReviewStatus, ModerationService.REVIEW_PENDING)
                    .set(Item::getReviewStatus, ModerationService.REVIEW_APPROVED)
                    .set(Item::getUpdatedAt, LocalDateTime.now());
            if (wasPendingPublish) {
                update.set(Item::getStatus, 1);
            }
            if (itemMapper.update(null, update) == 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该商品不在待复核状态，请刷新后重试");
            }
            audit("CONTENT_APPROVE", id, "商品通过审核：" + item.getTitle());
            notify(item.getUserId(), "商品已通过复核", wasPendingPublish
                    ? "《" + item.getTitle() + "》已通过审核并上架，其他同学现在能看到它了。"
                    : "《" + item.getTitle() + "》已通过人工复核，继续按当前状态展示。");
            return;
        }
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw new BizException(ResultCode.NOT_FOUND, "动态不存在");
        }
        boolean wasPendingPublish = Integer.valueOf(0).equals(post.getStatus());
        var update = Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .eq(Post::getReviewStatus, ModerationService.REVIEW_PENDING)
                .set(Post::getReviewStatus, ModerationService.REVIEW_APPROVED)
                .set(Post::getUpdatedAt, LocalDateTime.now());
        if (wasPendingPublish) {
            update.set(Post::getStatus, 1);
        }
        if (postMapper.update(null, update) == 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "该动态不在待复核状态，请刷新后重试");
        }
        audit("CONTENT_APPROVE", id, "动态通过审核：" + abbreviate(post));
        notify(post.getUserId(), "动态已通过复核", wasPendingPublish
                ? "你的动态已通过审核并发布成功，其他同学现在能看到它了。"
                : "你的动态已通过人工复核，继续按当前状态展示。");
    }

    /** 审核驳回：动态「下架」，商品「违规下架」；先发后审的已发布内容会被撤下。 */
    @Transactional
    public void rejectContent(String type, Long id, String reason) {
        String note = StringUtils.hasText(reason) ? reason.trim() : "内容不符合社区规范";
        if ("item".equalsIgnoreCase(type)) {
            Item item = itemMapper.selectById(id);
            if (item == null) {
                throw new BizException(ResultCode.NOT_FOUND, "商品不存在");
            }
            int rows = itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                    .eq(Item::getId, id)
                    .eq(Item::getReviewStatus, ModerationService.REVIEW_PENDING)
                    .set(Item::getStatus, 5)
                    .set(Item::getReviewStatus, ModerationService.REVIEW_REJECTED)
                    .set(Item::getAuditHits, note.length() > 240 ? note.substring(0, 240) : note)
                    .set(Item::getUpdatedAt, LocalDateTime.now()));
            if (rows == 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该商品不在待复核状态，请刷新后重试");
            }
            audit("CONTENT_REJECT", id, "商品审核驳回：" + item.getTitle() + "，原因：" + note);
            notify(item.getUserId(), "商品未通过复核", "《" + item.getTitle() + "》未通过人工复核，已下架：" + note);
            return;
        }
        Post post = postMapper.selectById(id);
        if (post == null) {
            throw new BizException(ResultCode.NOT_FOUND, "动态不存在");
        }
        int rows = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, id)
                .eq(Post::getReviewStatus, ModerationService.REVIEW_PENDING)
                .set(Post::getStatus, 2)
                .set(Post::getReviewStatus, ModerationService.REVIEW_REJECTED)
                .set(Post::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "该动态不在待复核状态，请刷新后重试");
        }
        audit("CONTENT_REJECT", id, "动态审核驳回：" + abbreviate(post) + "，原因：" + note);
        notify(post.getUserId(), "动态未通过复核", "你的动态未通过人工复核，已下架：" + note);
    }

    private AuditContentVO toPostAuditVO(Post post) {
        AuditContentVO vo = new AuditContentVO();
        vo.setType("post");
        vo.setTypeText("动态");
        vo.setId(post.getId());
        vo.setTitle(StringUtils.hasText(post.getTitle()) ? post.getTitle() : abbreviate(post));
        vo.setSummary(post.getContent() == null ? null
                : (post.getContent().length() > 80 ? post.getContent().substring(0, 80) + "…" : post.getContent()));
        vo.setAuthorId(post.getUserId());
        vo.setAuthorName(authorName(post.getUserId()));
        vo.setAuditLevel(post.getAuditLevel());
        vo.setAuditLevelText(AuditContentVO.levelText(post.getAuditLevel()));
        vo.setAuditHits(post.getAuditHits());
        vo.setReviewStatus(post.getReviewStatus());
        vo.setReviewStatusText(AuditContentVO.reviewStatusText(post.getReviewStatus()));
        vo.setStatus(post.getStatus());
        vo.setStatusText(AuditContentVO.postStatusText(post.getStatus()));
        vo.setCreatedAt(post.getCreatedAt());
        return vo;
    }

    private AuditContentVO toItemAuditVO(Item item) {
        AuditContentVO vo = new AuditContentVO();
        vo.setType("item");
        vo.setTypeText("商品");
        vo.setId(item.getId());
        vo.setTitle(item.getTitle());
        vo.setSummary(item.getDescription() == null ? null
                : (item.getDescription().length() > 80
                        ? item.getDescription().substring(0, 80) + "…" : item.getDescription()));
        vo.setAuthorId(item.getUserId());
        vo.setAuthorName(authorName(item.getUserId()));
        vo.setAuditLevel(item.getAuditLevel());
        vo.setAuditLevelText(AuditContentVO.levelText(item.getAuditLevel()));
        vo.setAuditHits(item.getAuditHits());
        vo.setReviewStatus(item.getReviewStatus());
        vo.setReviewStatusText(AuditContentVO.reviewStatusText(item.getReviewStatus()));
        vo.setStatus(item.getStatus());
        vo.setStatusText(AuditContentVO.itemStatusText(item.getStatus()));
        vo.setCreatedAt(item.getCreatedAt());
        return vo;
    }

    private String abbreviate(Post post) {
        if (StringUtils.hasText(post.getTitle())) {
            return post.getTitle();
        }
        String content = post.getContent() == null ? "" : post.getContent();
        return content.length() > 30 ? content.substring(0, 30) + "…" : content;
    }

    private String authorName(Long userId) {
        if (userId == null) {
            return null;
        }
        User user = userMapper.selectById(userId);
        return user == null ? null : user.getNickname();
    }

    private void notify(Long userId, String title, String content) {
        if (userId == null) {
            return;
        }
        notificationService.push(userId, NotificationService.TYPE_AUDIT, title, content,
                NotificationService.TARGET_USER, userId, null);
    }

    /* ================================================================== */
    /* 数据看板（M10-08）                                                  */
    /* ================================================================== */

    public DashboardVO dashboard() {
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        DashboardVO vo = new DashboardVO();

        vo.setUserCount(nz(userMapper.selectCount(null)));
        vo.setVerifiedUserCount(nz(userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getVerifyStatus, VERIFY_PASSED))));
        vo.setTodayNewUsers(nz(userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .ge(User::getCreatedAt, todayStart))));

        vo.setPostCount(nz(postMapper.selectCount(null)));
        vo.setTodayPosts(nz(postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                .ge(Post::getCreatedAt, todayStart))));
        vo.setItemCount(nz(itemMapper.selectCount(null)));
        vo.setOnSaleItemCount(nz(itemMapper.selectCount(Wrappers.<Item>lambdaQuery()
                .eq(Item::getStatus, 1))));

        long orders = nz(orderMapper.selectCount(null));
        long done = nz(orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getStatus, 2)));
        vo.setOrderCount(orders);
        vo.setDoneOrderCount(done);
        vo.setDealRate(orders == 0 ? 0.0
                : BigDecimal.valueOf(done * 100.0 / orders).setScale(2, RoundingMode.HALF_UP).doubleValue());

        vo.setPendingReports(nz(reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getStatus, 0))));
        vo.setHandledReports(nz(reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getStatus, 1))));
        vo.setPendingVerifications(nz(userMapper.selectCount(Wrappers.<User>lambdaQuery()
                .eq(User::getVerifyStatus, VERIFY_PENDING))));
        vo.setSensitiveWordCount(nz(sensitiveWordMapper.selectCount(null)));
        vo.setPendingAuditContent(
                nz(postMapper.selectCount(Wrappers.<Post>lambdaQuery()
                        .eq(Post::getReviewStatus, ModerationService.REVIEW_PENDING)))
                        + nz(itemMapper.selectCount(Wrappers.<Item>lambdaQuery()
                        .eq(Item::getReviewStatus, ModerationService.REVIEW_PENDING))));

        vo.setMessageCount(nz(messageMapper.selectCount(null)));
        vo.setFriendShipCount(nz(friendshipMapper.selectCount(null)));

        return vo;
    }

    /* ================================================================== */
    /* 审计日志（M10-11）                                                  */
    /* ================================================================== */

    public PageResult<AuditLog> auditLogs(String action, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        var wrapper = Wrappers.<AuditLog>lambdaQuery();
        if (StringUtils.hasText(action)) {
            wrapper.eq(AuditLog::getAction, action.trim());
        }
        wrapper.orderByDesc(AuditLog::getId);
        Page<AuditLog> result = auditLogMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize, result.getRecords());
    }

    /* ---------------- VO 转换 ---------------- */

    private AdminUserVO toAdminUserVO(User user) {
        AdminUserVO vo = new AdminUserVO();
        vo.setId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setPhoneMasked(MaskUtil.phone(user.getPhone()));
        vo.setStudentNoMasked(MaskUtil.studentNo(user.getStudentNo()));
        vo.setRealName(user.getRealName());
        vo.setCollege(user.getCollege());
        vo.setMajor(user.getMajor());
        vo.setVerifyStatus(user.getVerifyStatus());
        vo.setStatus(user.getStatus());
        vo.setStatusText(AdminUserVO.statusText(user.getStatus()));
        vo.setBanUntil(user.getBanUntil());
        vo.setCreditScore(user.getCreditScore());
        vo.setDealCount(user.getDealCount());
        vo.setViolateCount(user.getViolateCount());
        vo.setReportValidCnt(user.getReportValidCnt());
        vo.setCreatedAt(user.getCreatedAt());
        return vo;
    }

    private WordVO toWordVO(SensitiveWord word) {
        WordVO vo = new WordVO();
        vo.setId(word.getId());
        vo.setWord(word.getWord());
        vo.setLevel(word.getLevel());
        vo.setLevelText(WordVO.levelText(word.getLevel()));
        vo.setCategory(word.getCategory());
        vo.setEnabled(word.getEnabled() != null && word.getEnabled() == 1);
        vo.setHitCount(word.getHitCount());
        vo.setCreatedAt(word.getCreatedAt());
        return vo;
    }

    private long nz(Long value) {
        return value == null ? 0L : value;
    }
}
