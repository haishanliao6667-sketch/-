package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.LoginUser;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.ReportCreateRequest;
import com.campus.market.dto.ReportHandleRequest;
import com.campus.market.entity.AuditLog;
import com.campus.market.entity.Comment;
import com.campus.market.entity.Item;
import com.campus.market.entity.Message;
import com.campus.market.entity.Post;
import com.campus.market.entity.Report;
import com.campus.market.entity.User;
import com.campus.market.mapper.AuditLogMapper;
import com.campus.market.mapper.CommentMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.MessageMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.ReportMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.util.JsonUtil;
import com.campus.market.vo.ReportVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 举报：用户提交、管理员队列、处置与反馈。
 *
 * <h3>处置动作与内容状态的对应关系</h3>
 * <pre>
 *   动态  t_post.status    → 2 下架
 *   评论  t_comment.status → 2 下架
 *   商品  t_item.status    → 5 违规下架
 *   用户  → 不接受「下架」，只能禁言/封禁
 *   私信  → 无法撤回已送达的消息，只能处罚发送者
 * </pre>
 *
 * <p>处置结果会推一条站内通知给举报人 —— 举报最怕「石沉大海」，
 * 有反馈用户才会继续举报。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /* 举报对象类型 */
    public static final int TARGET_POST = 1;
    public static final int TARGET_COMMENT = 2;
    public static final int TARGET_ITEM = 3;
    public static final int TARGET_USER = 4;
    public static final int TARGET_MESSAGE = 5;

    /* 举报状态 */
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_HANDLED = 1;
    public static final int STATUS_REJECTED = 2;

    /* 处置动作 */
    public static final String ACTION_IGNORE = "IGNORE";
    public static final String ACTION_OFFLINE = "OFFLINE";
    public static final String ACTION_MUTE = "MUTE";
    public static final String ACTION_BAN = "BAN";

    private static final int MAX_PAGE_SIZE = 50;

    private final ReportMapper reportMapper;
    private final UserMapper userMapper;
    private final PostMapper postMapper;
    private final CommentMapper commentMapper;
    private final ItemMapper itemMapper;
    private final MessageMapper messageMapper;
    private final AuditLogMapper auditLogMapper;
    private final SanctionService sanctionService;
    private final UserService userService;
    private final NotificationService notificationService;

    /* ================================================================== */
    /* 用户提交                                                           */
    /* ================================================================== */

    @Transactional
    public Long submit(ReportCreateRequest req) {
        Long me = UserContext.requireUserId();
        userService.requireVerifiedUser(me);

        Integer targetType = req.getTargetType();
        if (targetType == null || targetType < TARGET_POST || targetType > TARGET_MESSAGE) {
            throw new BizException(ResultCode.PARAM_ERROR, "举报对象类型不支持");
        }
        Long targetId = req.getTargetId();
        Long author = resolveAuthor(targetType, targetId);
        if (Objects.equals(author, me)) {
            throw new BizException(ResultCode.PARAM_ERROR, "不能举报自己");
        }

        // 同一人对同一对象只保留一条待处理举报，避免刷单式举报
        Long duplicated = reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getReporterId, me)
                .eq(Report::getTargetType, targetType)
                .eq(Report::getTargetId, targetId)
                .eq(Report::getStatus, STATUS_PENDING));
        if (duplicated != null && duplicated > 0) {
            throw new BizException(ResultCode.REPORT_EXISTS);
        }

        Report report = new Report();
        report.setReporterId(me);
        report.setTargetType(targetType);
        report.setTargetId(targetId);
        report.setReasonCode(req.getReasonCode() == null ? 9 : req.getReasonCode());
        report.setReasonText(StringUtils.hasText(req.getReasonText()) ? req.getReasonText().trim() : null);
        report.setEvidence(req.getEvidence() == null || req.getEvidence().isEmpty()
                ? null : JsonUtil.toJson(req.getEvidence()));
        report.setStatus(STATUS_PENDING);
        report.setHandlerId(0L);
        reportMapper.insert(report);

        log.info("用户 {} 举报 {}#{}，理由 {}", me, ReportVO.targetTypeText(targetType), targetId,
                ReportVO.reasonText(report.getReasonCode()));
        return report.getId();
    }

    /** 我提交过的举报 */
    public PageResult<ReportVO> myReports(long page, long size) {
        Long me = UserContext.requireUserId();
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Report> result = reportMapper.selectPage(new Page<>(safePage, safeSize),
                Wrappers.<Report>lambdaQuery()
                        .eq(Report::getReporterId, me)
                        .orderByDesc(Report::getId));
        return PageResult.of(result.getTotal(), safePage, safeSize, toVOList(result.getRecords()));
    }

    /* ================================================================== */
    /* 管理员队列与处置                                                    */
    /* ================================================================== */

    public PageResult<ReportVO> adminList(Integer status, Integer targetType, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        LambdaQueryWrapper<Report> wrapper = Wrappers.<Report>lambdaQuery();
        if (status != null) {
            wrapper.eq(Report::getStatus, status);
        }
        if (targetType != null) {
            wrapper.eq(Report::getTargetType, targetType);
        }
        // 待处理的排前面，其次按新到旧
        wrapper.orderByAsc(Report::getStatus).orderByDesc(Report::getId);
        Page<Report> result = reportMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize, toVOList(result.getRecords()));
    }

    /** 待处理举报数，看板与红点用 */
    public long pendingCount() {
        Long count = reportMapper.selectCount(Wrappers.<Report>lambdaQuery()
                .eq(Report::getStatus, STATUS_PENDING));
        return count == null ? 0 : count;
    }

    @Transactional
    public void handle(Long reportId, ReportHandleRequest req) {
        Report report = reportMapper.selectById(reportId);
        if (report == null) {
            throw new BizException(ResultCode.NOT_FOUND, "举报单不存在");
        }
        if (report.getStatus() == null || report.getStatus() != STATUS_PENDING) {
            throw new BizException(ResultCode.PARAM_ERROR, "该举报已处理，请勿重复操作");
        }

        String action = req.getAction() == null ? "" : req.getAction().trim().toUpperCase();
        Long author = resolveAuthor(report.getTargetType(), report.getTargetId());
        String actionText;
        int finalStatus;

        switch (action) {
            case ACTION_IGNORE -> {
                actionText = "驳回举报";
                finalStatus = STATUS_REJECTED;
            }
            case ACTION_OFFLINE -> {
                actionText = offlineContent(report);
                finalStatus = STATUS_HANDLED;
            }
            case ACTION_MUTE -> {
                requireAuthor(author);
                actionText = sanctionService.apply(author, SanctionService.MUTE, req.getDays(), note(req));
                finalStatus = STATUS_HANDLED;
            }
            case ACTION_BAN -> {
                requireAuthor(author);
                actionText = sanctionService.apply(author, SanctionService.BAN, req.getDays(), note(req));
                finalStatus = STATUS_HANDLED;
            }
            default -> throw new BizException(ResultCode.PARAM_ERROR, "处置动作不支持：" + req.getAction());
        }

        LoginUser admin = UserContext.get();
        report.setStatus(finalStatus);
        report.setHandlerId(admin == null || admin.getUserId() == null ? 0L : admin.getUserId());
        report.setHandleAction(actionText);
        report.setHandleNote(StringUtils.hasText(req.getNote()) ? req.getNote().trim() : null);
        report.setHandledAt(LocalDateTime.now());
        reportMapper.updateById(report);

        audit(admin, report, actionText);
        feedback(report, actionText);

        log.info("举报 {} 处置完成：{}", reportId, actionText);
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    private String note(ReportHandleRequest req) {
        return StringUtils.hasText(req.getNote()) ? req.getNote().trim()
                : "举报成立，已按社区规范处置";
    }

    private void requireAuthor(Long author) {
        if (author == null || author <= 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "无法定位被举报内容的作者");
        }
    }

    /** 下架被举报内容，返回处置描述 */
    private String offlineContent(Report report) {
        Integer type = report.getTargetType();
        Long id = report.getTargetId();
        if (type == TARGET_POST) {
            int rows = postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                    .eq(Post::getId, id)
                    .ne(Post::getStatus, 2)
                    .set(Post::getStatus, 2)
                    .set(Post::getUpdatedAt, LocalDateTime.now()));
            if (rows == 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该动态已下架或不存在");
            }
            return "下架动态";
        }
        if (type == TARGET_COMMENT) {
            int rows = commentMapper.update(null, Wrappers.<Comment>lambdaUpdate()
                    .eq(Comment::getId, id)
                    .ne(Comment::getStatus, 2)
                    .set(Comment::getStatus, 2));
            if (rows == 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该评论已下架或不存在");
            }
            return "下架评论";
        }
        if (type == TARGET_ITEM) {
            int rows = itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                    .eq(Item::getId, id)
                    .ne(Item::getStatus, 5)
                    .set(Item::getStatus, 5)
                    .set(Item::getUpdatedAt, LocalDateTime.now()));
            if (rows == 0) {
                throw new BizException(ResultCode.PARAM_ERROR, "该商品已下架或不存在");
            }
            return "违规下架商品";
        }
        throw new BizException(ResultCode.PARAM_ERROR,
                "「" + ReportVO.targetTypeText(type) + "」不支持下架，请改用禁言或封禁");
    }

    /** 反查被举报对象属于哪个用户 */
    private Long resolveAuthor(Integer targetType, Long targetId) {
        if (targetId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "举报对象不能为空");
        }
        return switch (targetType) {
            case TARGET_POST -> {
                Post post = postMapper.selectById(targetId);
                if (post == null) {
                    throw new BizException(ResultCode.NOT_FOUND, "被举报的动态不存在");
                }
                yield post.getUserId();
            }
            case TARGET_COMMENT -> {
                Comment comment = commentMapper.selectById(targetId);
                if (comment == null) {
                    throw new BizException(ResultCode.NOT_FOUND, "被举报的评论不存在");
                }
                yield comment.getUserId();
            }
            case TARGET_ITEM -> {
                Item item = itemMapper.selectById(targetId);
                if (item == null) {
                    throw new BizException(ResultCode.NOT_FOUND, "被举报的商品不存在");
                }
                yield item.getUserId();
            }
            case TARGET_USER -> {
                User user = userMapper.selectById(targetId);
                if (user == null) {
                    throw new BizException(ResultCode.NOT_FOUND, "被举报的用户不存在");
                }
                yield user.getId();
            }
            case TARGET_MESSAGE -> {
                Message message = messageMapper.selectById(targetId);
                if (message == null) {
                    throw new BizException(ResultCode.NOT_FOUND, "被举报的私信不存在");
                }
                yield message.getFromUserId();
            }
            default -> throw new BizException(ResultCode.PARAM_ERROR, "举报对象类型不支持");
        };
    }

    /** 目标摘要，让管理员不用点进去也知道举报的是什么 */
    private String summarize(Integer targetType, Long targetId) {
        try {
            return switch (targetType) {
                case TARGET_POST -> {
                    Post post = postMapper.selectById(targetId);
                    yield post == null ? null : shorten(
                            StringUtils.hasText(post.getTitle()) ? post.getTitle() : post.getContent());
                }
                case TARGET_COMMENT -> {
                    Comment comment = commentMapper.selectById(targetId);
                    yield comment == null ? null : shorten(comment.getContent());
                }
                case TARGET_ITEM -> {
                    Item item = itemMapper.selectById(targetId);
                    yield item == null ? null : item.getTitle();
                }
                case TARGET_USER -> {
                    User user = userMapper.selectById(targetId);
                    yield user == null ? null : user.getNickname();
                }
                case TARGET_MESSAGE -> {
                    Message message = messageMapper.selectById(targetId);
                    yield message == null ? null : shorten(message.getContent());
                }
                default -> null;
            };
        } catch (Exception e) {
            log.debug("举报摘要解析失败：type={} id={}", targetType, targetId);
            return null;
        }
    }

    private String shorten(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 40 ? text : text.substring(0, 40) + "…";
    }

    private void audit(LoginUser admin, Report report, String actionText) {
        try {
            AuditLog entry = new AuditLog();
            entry.setAdminId(admin == null || admin.getUserId() == null ? 0L : admin.getUserId());
            entry.setAdminName(admin == null ? null : admin.getNickname());
            entry.setAction("REPORT_HANDLE");
            entry.setTargetType(ReportVO.targetTypeText(report.getTargetType()));
            entry.setTargetId(report.getTargetId());
            entry.setDetail("举报#" + report.getId() + " 处置：" + actionText);
            auditLogMapper.insert(entry);
        } catch (Exception e) {
            log.error("举报处置审计写入失败：report={}", report.getId(), e);
        }
    }

    private void feedback(Report report, String actionText) {
        String title = STATUS_REJECTED == report.getStatus() ? "举报未成立" : "举报已处理";
        notificationService.push(report.getReporterId(), NotificationService.TYPE_SYSTEM, title,
                "你对「" + ReportVO.targetTypeText(report.getTargetType()) + "」的举报已处理："
                        + actionText
                        + (StringUtils.hasText(report.getHandleNote()) ? "，" + report.getHandleNote() : ""),
                NotificationService.TARGET_USER, report.getTargetId(), null);
    }

    private List<ReportVO> toVOList(List<Report> reports) {
        if (reports == null || reports.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> reporterIds = reports.stream().map(Report::getReporterId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> reporterMap = reporterIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(reporterIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        // 目标作者按类型分批查，避免逐条 N+1
        Map<String, Long> authorCache = new HashMap<>();
        List<ReportVO> list = new ArrayList<>(reports.size());
        for (Report report : reports) {
            ReportVO vo = new ReportVO();
            vo.setId(report.getId());
            vo.setReporterId(report.getReporterId());
            vo.setReporter(UserBriefVO.of(reporterMap.get(report.getReporterId())));
            vo.setTargetType(report.getTargetType());
            vo.setTargetTypeText(ReportVO.targetTypeText(report.getTargetType()));
            vo.setTargetId(report.getTargetId());
            vo.setTargetSummary(summarize(report.getTargetType(), report.getTargetId()));
            vo.setReasonCode(report.getReasonCode());
            vo.setReasonText(report.getReasonText());
            vo.setEvidence(JsonUtil.toStringList(report.getEvidence()));
            vo.setStatus(report.getStatus());
            vo.setStatusText(ReportVO.statusText(report.getStatus()));
            vo.setHandleAction(report.getHandleAction());
            vo.setHandleNote(report.getHandleNote());
            vo.setHandledAt(report.getHandledAt());
            vo.setCreatedAt(report.getCreatedAt());
            String key = report.getTargetType() + ":" + report.getTargetId();
            vo.setTargetUserId(authorCache.computeIfAbsent(key, k -> {
                try {
                    return resolveAuthor(report.getTargetType(), report.getTargetId());
                } catch (Exception e) {
                    return null;
                }
            }));
            list.add(vo);
        }
        return list;
    }
}
