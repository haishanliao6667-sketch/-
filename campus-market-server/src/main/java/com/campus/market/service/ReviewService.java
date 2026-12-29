package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.ReviewCreateRequest;
import com.campus.market.entity.Order;
import com.campus.market.entity.Review;
import com.campus.market.entity.User;
import com.campus.market.mapper.OrderMapper;
import com.campus.market.mapper.ReviewMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.vo.ReviewVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 交易评价（双向评价，M4-08）。
 *
 * <p>约束：</p>
 * <ul>
 *   <li>只有**已完成**的订单可以评价；</li>
 *   <li>买卖双方各自评价一次，由 t_review 的唯一键 (order_id, from_user_id) 兜底防重；</li>
 *   <li>评价写入后立即重算被评价人的好评率与信用分（公式见 {@link CreditScoreService}）。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_TAGS = 5;

    private final ReviewMapper reviewMapper;
    private final OrderMapper orderMapper;
    private final UserMapper userMapper;
    private final UserService userService;
    private final TradeStatsService tradeStatsService;
    private final NotificationService notificationService;

    /* ================================================================== */
    /* 提交评价                                                           */
    /* ================================================================== */

    @Transactional
    public ReviewVO create(ReviewCreateRequest req) {
        Long userId = UserContext.requireUserId();
        userService.requireVerifiedUser(userId);

        Order order = orderMapper.selectById(req.getOrderId());
        if (order == null) {
            throw new BizException(ResultCode.ORDER_NOT_FOUND);
        }
        boolean buyer = userId.equals(order.getBuyerId());
        boolean seller = userId.equals(order.getSellerId());
        if (!buyer && !seller) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT);
        }
        if (order.getStatus() == null || order.getStatus() != OrderService.STATUS_DONE) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "只能评价已完成的订单");
        }

        Long toUserId = buyer ? order.getSellerId() : order.getBuyerId();

        Review review = new Review();
        review.setOrderId(order.getId());
        review.setFromUserId(userId);
        review.setToUserId(toUserId);
        review.setScore(req.getScore());
        review.setContent(StringUtils.hasText(req.getContent()) ? req.getContent().trim() : null);
        review.setTags(normalizeTags(req.getTags()));

        try {
            reviewMapper.insert(review);
        } catch (DuplicateKeyException e) {
            // 唯一键 (order_id, from_user_id) 兜底，防止连点或重放
            throw new BizException(ResultCode.ALREADY_REVIEWED);
        }

        // 评价计入信用分：重算被评价人的好评率与信用分
        tradeStatsService.refresh(toUserId);

        notificationService.push(toUserId, NotificationService.TYPE_ORDER,
                "你收到一条交易评价",
                "《" + order.getItemTitle() + "》："
                        + (review.getContent() == null ? req.getScore() + " 星好评" : review.getContent()),
                NotificationService.TARGET_ORDER, order.getId(), userId);

        log.info("用户 {} 评价订单 {}（对方 {}，{} 分）", userId, order.getId(), toUserId, req.getScore());
        return toVO(review, null);
    }

    /* ================================================================== */
    /* 查询                                                               */
    /* ================================================================== */

    /** 某人收到的评价，游客可访问（个人主页「评价」页签） */
    public PageResult<ReviewVO> listByUser(Long userId, long page, long size) {
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Review> result = reviewMapper.selectPage(new Page<>(safePage, safeSize),
                Wrappers.<Review>lambdaQuery()
                        .eq(Review::getToUserId, userId)
                        .orderByDesc(Review::getId));
        return PageResult.of(result.getTotal(), safePage, safeSize,
                toVOList(result.getRecords()));
    }

    /** 某订单的双方评价，仅买卖双方可见 */
    public List<ReviewVO> listByOrder(Long orderId) {
        Long userId = UserContext.requireUserId();
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.ORDER_NOT_FOUND);
        }
        if (!userId.equals(order.getBuyerId()) && !userId.equals(order.getSellerId())) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT);
        }
        return toVOList(reviewMapper.selectList(Wrappers.<Review>lambdaQuery()
                .eq(Review::getOrderId, orderId)
                .orderByAsc(Review::getId)));
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    private String normalizeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        String joined = tags.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .limit(MAX_TAGS)
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    private List<ReviewVO> toVOList(List<Review> reviews) {
        if (reviews == null || reviews.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> userIds = new HashSet<>();
        Set<Long> orderIds = new HashSet<>();
        for (Review r : reviews) {
            userIds.add(r.getFromUserId());
            userIds.add(r.getToUserId());
            orderIds.add(r.getOrderId());
        }
        Map<Long, User> userMap = userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        Map<Long, Order> orderMap = orderIds.isEmpty() ? Collections.emptyMap()
                : orderMapper.selectBatchIds(orderIds).stream()
                .collect(Collectors.toMap(Order::getId, o -> o));

        List<ReviewVO> list = new ArrayList<>(reviews.size());
        for (Review review : reviews) {
            Order order = orderMap.get(review.getOrderId());
            ReviewVO vo = toVO(review, userMap);
            vo.setItemTitle(order == null ? null : order.getItemTitle());
            list.add(vo);
        }
        return list;
    }

    private ReviewVO toVO(Review review, Map<Long, User> userMap) {
        ReviewVO vo = new ReviewVO();
        vo.setId(review.getId());
        vo.setOrderId(review.getOrderId());
        vo.setFromUserId(review.getFromUserId());
        vo.setToUserId(review.getToUserId());
        vo.setScore(review.getScore());
        vo.setContent(review.getContent());
        vo.setTags(review.getTags());
        vo.setCreatedAt(review.getCreatedAt());
        if (userMap != null) {
            User from = userMap.get(review.getFromUserId());
            User to = userMap.get(review.getToUserId());
            vo.setFromUser(UserBriefVO.of(from));
            vo.setToNickname(to == null ? null : to.getNickname());
        } else {
            vo.setFromUser(UserBriefVO.of(userMapper.selectById(review.getFromUserId())));
            User to = userMapper.selectById(review.getToUserId());
            vo.setToNickname(to == null ? null : to.getNickname());
        }
        return vo;
    }
}
