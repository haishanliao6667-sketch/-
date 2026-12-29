package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.entity.Order;
import com.campus.market.entity.Review;
import com.campus.market.entity.User;
import com.campus.market.mapper.OrderMapper;
import com.campus.market.mapper.ReviewMapper;
import com.campus.market.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 交易统计与信用分刷新。
 *
 * <p>好评率、履约率都是**派生数据**：不单独落计数器，而是从 t_review / t_order 现算，
 * 避免「计数漂移」这一经典缺陷。这两张表的数据量在校园场景下很小
 * （单个学生最多几十条评价与订单），每次评价后重算一次完全可接受。</p>
 *
 * <p>订单状态口径：</p>
 * <ul>
 *   <li>履约率 = 已完成订单数 ÷ (已完成 + 已取消 + 已关闭)，即「约定了的事有没有办成」；</li>
 *   <li>好评率 = 4~5 分评价数 ÷ 收到的全部评价数。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TradeStatsService {

    /** 订单状态：已完成 / 已取消 / 已关闭 */
    private static final int ORDER_DONE = 2;
    private static final int ORDER_CANCELED = 3;
    private static final int ORDER_CLOSED = 4;

    /** 4 分及以上计为好评 */
    public static final int GOOD_SCORE = 4;

    private final OrderMapper orderMapper;
    private final ReviewMapper reviewMapper;
    private final UserMapper userMapper;
    private final CreditScoreService creditScoreService;

    /** 好评率：收到的好评数 / 收到的评价总数 */
    public double goodRate(Long userId) {
        Long total = reviewMapper.selectCount(Wrappers.<Review>lambdaQuery()
                .eq(Review::getToUserId, userId));
        if (total == null || total == 0) {
            return 0;
        }
        Long good = reviewMapper.selectCount(Wrappers.<Review>lambdaQuery()
                .eq(Review::getToUserId, userId)
                .ge(Review::getScore, GOOD_SCORE));
        return (double) (good == null ? 0 : good) / total;
    }

    /**
     * 履约率。新用户没有成交也没有毁约时返回 0（而不是 1），
     * 这与「信用分起点 60 分、靠成交与好评往上走」的模型一致。
     */
    public double fulfillRate(Long userId) {
        Long finished = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .in(Order::getStatus, ORDER_DONE, ORDER_CANCELED, ORDER_CLOSED)
                .and(w -> w.eq(Order::getBuyerId, userId).or().eq(Order::getSellerId, userId)));
        if (finished == null || finished == 0) {
            return 0;
        }
        Long done = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getStatus, ORDER_DONE)
                .and(w -> w.eq(Order::getBuyerId, userId).or().eq(Order::getSellerId, userId)));
        return (double) (done == null ? 0 : done) / finished;
    }

    /** 成交次数：作为卖家或买家完成的订单数 */
    public int dealCount(Long userId) {
        Long done = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getStatus, ORDER_DONE)
                .and(w -> w.eq(Order::getBuyerId, userId).or().eq(Order::getSellerId, userId)));
        return done == null ? 0 : done.intValue();
    }

    /**
     * 重算并落库某用户的成交次数、好评率、履约率与信用分。
     *
     * <p>在「订单完成」与「收到评价」两个时机调用，保证主页展示的数与库一致。</p>
     */
    @Transactional
    public void refresh(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            return;
        }
        int deal = dealCount(userId);
        double good = goodRate(userId);
        double fulfill = fulfillRate(userId);
        int credit = creditScoreService.compute(
                deal, good, fulfill,
                user.getViolateCount() == null ? 0 : user.getViolateCount(),
                user.getReportValidCnt() == null ? 0 : user.getReportValidCnt());

        User patch = new User();
        patch.setId(userId);
        patch.setDealCount(deal);
        patch.setGoodRate(scale(good));
        patch.setFulfillRate(scale(fulfill));
        patch.setCreditScore(credit);
        userMapper.updateById(patch);

        log.debug("刷新用户 {} 交易统计：成交 {} 笔，好评率 {}，履约率 {}，信用分 {}",
                userId, deal, scale(good), scale(fulfill), credit);
    }

    private BigDecimal scale(double rate) {
        return BigDecimal.valueOf(rate).setScale(4, RoundingMode.HALF_UP);
    }
}
