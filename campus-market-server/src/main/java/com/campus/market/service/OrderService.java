package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.OrderCreateRequest;
import com.campus.market.entity.Block;
import com.campus.market.entity.Item;
import com.campus.market.entity.Order;
import com.campus.market.entity.Review;
import com.campus.market.entity.User;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.OrderMapper;
import com.campus.market.mapper.ReviewMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.util.JsonUtil;
import com.campus.market.vo.OrderVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 交易订单：下单、确认、面交核销、取消与超时关闭。
 *
 * <p><b>状态机</b>（t_order.status）：</p>
 * <pre>
 *   0 待卖家确认 ──卖家确认──▶ 1 待面交 ──卖家输入核销码──▶ 2 已完成
 *        │                        │
 *        ├──买家/卖家取消──▶ 3 已取消 ◀──取消──┤
 *        └──超过 expire_at──▶ 4 已关闭(超时) ──┘
 *                                5 纠纷中（由管理后台处理，见 M10）
 * </pre>
 *
 * <p><b>并发安全</b>：下单不是「查状态再更新」，而是先对 t_item 执行一条带
 * {@code WHERE status = 1} 的条件 UPDATE 抢占商品（CAS），只有影响行数为 1 的请求
 * 才能继续生成订单；因此同一件商品在并发下单时只会产生一个订单，不会超卖。</p>
 *
 * <p><b>核销码归属</b>：核销码在订单详情里只下发给买家，卖家必须拿到买家出示的码
 * 才能调用核销接口 —— 防止卖家单方面把订单标成完成。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    /* ---------------- 订单状态 ---------------- */
    public static final int STATUS_PENDING_CONFIRM = 0;
    public static final int STATUS_WAIT_MEET = 1;
    public static final int STATUS_DONE = 2;
    public static final int STATUS_CANCELED = 3;
    public static final int STATUS_CLOSED = 4;
    public static final int STATUS_DISPUTE = 5;

    /** 进行中（待确认 + 待面交） */
    private static final List<Integer> ACTIVE_STATUS = List.of(STATUS_PENDING_CONFIRM, STATUS_WAIT_MEET);

    private static final int MAX_PAGE_SIZE = 50;
    private static final int EXPIRE_BATCH = 200;

    private static final DateTimeFormatter ORDER_NO_FORMATTER =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderMapper orderMapper;
    private final ItemMapper itemMapper;
    private final UserMapper userMapper;
    private final ReviewMapper reviewMapper;
    private final BlockMapper blockMapper;
    private final UserService userService;
    private final TradeStatsService tradeStatsService;
    private final NotificationService notificationService;

    /** 订单超时关闭时长（小时），默认 24 小时，可用环境变量调整 */
    @Value("${campus.trade.order-expire-hours:24}")
    private int expireHours;

    /* ================================================================== */
    /* 下单                                                               */
    /* ================================================================== */

    @Transactional
    public OrderVO create(OrderCreateRequest req) {
        Long buyerId = UserContext.requireUserId();
        // 身份门槛：认证后才能交易
        userService.requireVerifiedUser(buyerId);

        Item item = itemMapper.selectById(req.getItemId());
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        if (buyerId.equals(item.getUserId())) {
            throw new BizException(ResultCode.CANNOT_BUY_OWN_ITEM);
        }
        if (isBlockedTo(buyerId, item.getUserId())) {
            throw new BizException(ResultCode.USER_BLOCKED);
        }

        // 幂等：同一买家对同一商品已有进行中的订单，直接返回原订单，不重复占用商品
        Order existing = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getItemId, item.getId())
                .eq(Order::getBuyerId, buyerId)
                .in(Order::getStatus, ACTIVE_STATUS)
                .orderByDesc(Order::getId)
                .last("limit 1"));
        if (existing != null) {
            log.info("买家 {} 重复下单商品 {}，返回已有订单 {}", buyerId, item.getId(), existing.getId());
            return detail(existing.getId());
        }

        if (item.getStatus() == null || item.getStatus() != ItemService.STATUS_ON_SALE) {
            throw new BizException(ResultCode.ITEM_NOT_ON_SALE);
        }

        // ① CAS 抢占商品：在售 → 已预订，只有一条并发请求能成功
        int rows = itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                .eq(Item::getId, item.getId())
                .eq(Item::getStatus, ItemService.STATUS_ON_SALE)
                .set(Item::getStatus, ItemService.STATUS_RESERVED)
                .set(Item::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.ITEM_NOT_ON_SALE);
        }

        // ② 生成订单
        LocalDateTime now = LocalDateTime.now();
        Order order = new Order();
        order.setOrderNo(generateOrderNo(now));
        order.setItemId(item.getId());
        order.setItemTitle(item.getTitle());
        order.setItemPrice(item.getPrice());
        order.setBuyerId(buyerId);
        order.setSellerId(item.getUserId());
        order.setAmount(item.getPrice());
        order.setStatus(STATUS_PENDING_CONFIRM);
        order.setVerifyCode(generateVerifyCode());
        order.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        order.setExpireAt(now.plusHours(expireHours));
        orderMapper.insert(order);

        notificationService.push(item.getUserId(), NotificationService.TYPE_ORDER,
                "有同学想买你的商品",
                "《" + item.getTitle() + "》待你确认，请及时在订单里确认并约定面交。",
                NotificationService.TARGET_ORDER, order.getId(), buyerId);

        log.info("买家 {} 下单商品 {}，订单 {} 金额 {}", buyerId, item.getId(), order.getOrderNo(), order.getAmount());
        return detail(order.getId());
    }

    /* ================================================================== */
    /* 状态推进                                                           */
    /* ================================================================== */

    /** 卖家确认订单：待确认 → 待面交 */
    @Transactional
    public OrderVO confirm(Long orderId) {
        Long userId = UserContext.requireUserId();
        Order order = requireOrder(orderId);
        if (!userId.equals(order.getSellerId())) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT, "只有卖家可以确认订单");
        }
        assertNotExpired(order);
        int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getStatus, STATUS_PENDING_CONFIRM)
                .set(Order::getStatus, STATUS_WAIT_MEET)
                .set(Order::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL);
        }
        notificationService.push(order.getBuyerId(), NotificationService.TYPE_ORDER,
                "卖家已确认交易",
                "《" + order.getItemTitle() + "》等你面交，请按约定时间地点交易并出示核销码。",
                NotificationService.TARGET_ORDER, orderId, userId);
        log.info("订单 {} 卖家 {} 确认，进入待面交", orderId, userId);
        return detail(orderId);
    }

    /** 面交核销：待面交 → 已完成；卖家输入买家出示的核销码 */
    @Transactional
    public OrderVO verify(Long orderId, String code) {
        Long userId = UserContext.requireUserId();
        Order order = requireOrder(orderId);
        if (!userId.equals(order.getSellerId())) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT, "只有卖家可以核销订单");
        }
        assertNotExpired(order);
        if (order.getStatus() == STATUS_DONE) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "订单已完成，请勿重复核销");
        }
        if (order.getStatus() != STATUS_WAIT_MEET) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "请先确认订单再核销");
        }
        if (!StringUtils.hasText(code) || !code.trim().equalsIgnoreCase(order.getVerifyCode())) {
            throw new BizException(ResultCode.VERIFY_CODE_WRONG);
        }

        LocalDateTime now = LocalDateTime.now();
        int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .eq(Order::getId, orderId)
                .eq(Order::getStatus, STATUS_WAIT_MEET)
                .set(Order::getStatus, STATUS_DONE)
                .set(Order::getVerifyAt, now)
                .set(Order::getUpdatedAt, now));
        if (rows == 0) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL);
        }

        // 商品出库：已预订 → 已售出（也允许从在售直接置为已售出，兜住历史脏数据）
        itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                .eq(Item::getId, order.getItemId())
                .in(Item::getStatus, ItemService.STATUS_ON_SALE, ItemService.STATUS_RESERVED)
                .set(Item::getStatus, ItemService.STATUS_SOLD)
                .set(Item::getUpdatedAt, now));

        // 成交次数、履约率、信用分重算
        tradeStatsService.refresh(order.getBuyerId());
        tradeStatsService.refresh(order.getSellerId());

        notificationService.push(order.getBuyerId(), NotificationService.TYPE_ORDER,
                "交易已完成",
                "《" + order.getItemTitle() + "》已核销完成，快去评价对方吧。",
                NotificationService.TARGET_ORDER, orderId, userId);
        notificationService.push(order.getSellerId(), NotificationService.TYPE_ORDER,
                "交易已完成",
                "《" + order.getItemTitle() + "》已核销完成，快去评价对方吧。",
                NotificationService.TARGET_ORDER, orderId, order.getBuyerId());

        log.info("订单 {} 由卖家 {} 核销完成，商品 {} 已售出", orderId, userId, order.getItemId());
        return detail(orderId);
    }

    /** 取消订单：待确认 / 待面交 → 已取消，并把商品放回在售 */
    @Transactional
    public OrderVO cancel(Long orderId, String reason) {
        Long userId = UserContext.requireUserId();
        Order order = requireOrder(orderId);
        boolean buyer = userId.equals(order.getBuyerId());
        boolean seller = userId.equals(order.getSellerId());
        if (!buyer && !seller) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT);
        }
        int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                .eq(Order::getId, orderId)
                .in(Order::getStatus, ACTIVE_STATUS)
                .set(Order::getStatus, STATUS_CANCELED)
                .set(Order::getCancelReason,
                        StringUtils.hasText(reason) ? reason.trim() : (buyer ? "买家取消" : "卖家取消"))
                .set(Order::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL);
        }

        releaseItem(order.getItemId());
        tradeStatsService.refresh(order.getBuyerId());
        tradeStatsService.refresh(order.getSellerId());

        Long toUser = buyer ? order.getSellerId() : order.getBuyerId();
        notificationService.push(toUser, NotificationService.TYPE_ORDER,
                buyer ? "买家取消了订单" : "卖家取消了订单",
                "《" + order.getItemTitle() + "》的订单已取消，商品已重新上架。",
                NotificationService.TARGET_ORDER, orderId, userId);

        log.info("订单 {} 由用户 {} 取消", orderId, userId);
        return detail(orderId);
    }

    /* ================================================================== */
    /* 超时关闭                                                           */
    /* ================================================================== */

    /**
     * 定时关闭超时订单：每 60 秒扫一次，把超过 expire_at 仍处于「待确认/待面交」的订单
     * 置为已关闭，并释放商品。
     *
     * <p>用「条件 UPDATE 再判断影响行数」的方式处理，即使与用户的确认/取消并发，
     * 也只会有一方成功，不会出现状态互相覆盖。</p>
     */
    @Scheduled(fixedDelay = 60_000L, initialDelay = 30_000L)
    @Transactional
    public void closeExpiredOrders() {
        LocalDateTime now = LocalDateTime.now();
        List<Order> expired = orderMapper.selectList(Wrappers.<Order>lambdaQuery()
                .in(Order::getStatus, ACTIVE_STATUS)
                .isNotNull(Order::getExpireAt)
                .lt(Order::getExpireAt, now)
                .orderByAsc(Order::getId)
                .last("limit " + EXPIRE_BATCH));
        if (expired.isEmpty()) {
            return;
        }
        for (Order order : expired) {
            int rows = orderMapper.update(null, Wrappers.<Order>lambdaUpdate()
                    .eq(Order::getId, order.getId())
                    .in(Order::getStatus, ACTIVE_STATUS)
                    .set(Order::getStatus, STATUS_CLOSED)
                    .set(Order::getCancelReason, "超过 " + expireHours + " 小时未完成，系统自动关闭")
                    .set(Order::getUpdatedAt, now));
            if (rows == 0) {
                continue;
            }
            releaseItem(order.getItemId());
            notificationService.push(order.getBuyerId(), NotificationService.TYPE_ORDER,
                    "订单已超时关闭",
                    "《" + order.getItemTitle() + "》的订单超过 " + expireHours + " 小时未完成，已自动关闭。",
                    NotificationService.TARGET_ORDER, order.getId(), null);
            tradeStatsService.refresh(order.getBuyerId());
            tradeStatsService.refresh(order.getSellerId());
        }
        log.info("超时关闭订单 {} 笔", expired.size());
    }

    /* ================================================================== */
    /* 查询                                                               */
    /* ================================================================== */

    /**
     * 订单列表。
     *
     * @param role   buyer 我买到的 / seller 我卖出的 / 其他值表示全部
     * @param status 订单状态，可为空
     */
    public PageResult<OrderVO> list(String role, Integer status, long page, long size) {
        Long userId = UserContext.requireUserId();
        LambdaQueryWrapper<Order> wrapper = Wrappers.<Order>lambdaQuery();
        if ("buyer".equalsIgnoreCase(role)) {
            wrapper.eq(Order::getBuyerId, userId);
        } else if ("seller".equalsIgnoreCase(role)) {
            wrapper.eq(Order::getSellerId, userId);
        } else {
            wrapper.and(w -> w.eq(Order::getBuyerId, userId).or().eq(Order::getSellerId, userId));
        }
        if (status != null) {
            wrapper.eq(Order::getStatus, status);
        }
        wrapper.orderByDesc(Order::getId);

        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Order> result = orderMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize,
                toVOList(result.getRecords(), userId));
    }

    public OrderVO detail(Long orderId) {
        Long userId = UserContext.requireUserId();
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.ORDER_NOT_FOUND);
        }
        if (!userId.equals(order.getBuyerId()) && !userId.equals(order.getSellerId())) {
            throw new BizException(ResultCode.NOT_ORDER_PARTICIPANT);
        }
        List<OrderVO> single = toVOList(List.of(order), userId);
        return single.isEmpty() ? null : single.get(0);
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    private Order requireOrder(Long orderId) {
        Order order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ResultCode.ORDER_NOT_FOUND);
        }
        return order;
    }

    private void assertNotExpired(Order order) {
        if (order.getStatus() == STATUS_CLOSED
                || (order.getExpireAt() != null && order.getExpireAt().isBefore(LocalDateTime.now()))) {
            throw new BizException(ResultCode.ORDER_EXPIRED);
        }
    }

    /** 订单释放后把商品放回在售（仅当年处于已预订） */
    private void releaseItem(Long itemId) {
        if (itemId == null) {
            return;
        }
        itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                .eq(Item::getId, itemId)
                .eq(Item::getStatus, ItemService.STATUS_RESERVED)
                .set(Item::getStatus, ItemService.STATUS_ON_SALE)
                .set(Item::getUpdatedAt, LocalDateTime.now()));
    }

    /** 卖家是否拉黑了买家 */
    private boolean isBlockedTo(Long fromUserId, Long toUserId) {
        if (toUserId == null) {
            return false;
        }
        Long count = blockMapper.selectCount(Wrappers.<Block>lambdaQuery()
                .eq(Block::getUserId, toUserId)
                .eq(Block::getBlockUserId, fromUserId));
        return count != null && count > 0;
    }

    private String generateOrderNo(LocalDateTime now) {
        return now.format(ORDER_NO_FORMATTER) + String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    /** 6 位数字核销码，不足位不补零以外的字符，方便当面口述 */
    private String generateVerifyCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private List<OrderVO> toVOList(List<Order> orders, Long viewerId) {
        if (orders == null || orders.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> userIds = new HashSet<>();
        Set<Long> itemIds = new HashSet<>();
        Set<Long> orderIds = new HashSet<>();
        for (Order o : orders) {
            if (o.getBuyerId() != null) {
                userIds.add(o.getBuyerId());
            }
            if (o.getSellerId() != null) {
                userIds.add(o.getSellerId());
            }
            if (o.getItemId() != null) {
                itemIds.add(o.getItemId());
            }
            orderIds.add(o.getId());
        }

        Map<Long, User> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));
        Map<Long, Item> itemMap = itemIds.isEmpty() ? Collections.emptyMap()
                : itemMapper.selectBatchIds(itemIds).stream()
                .collect(Collectors.toMap(Item::getId, i -> i));
        Set<Long> reviewedOrderIds = reviewMapper.selectList(Wrappers.<Review>lambdaQuery()
                        .eq(Review::getFromUserId, viewerId)
                        .in(Review::getOrderId, orderIds))
                .stream().map(Review::getOrderId).collect(Collectors.toSet());

        List<OrderVO> list = new ArrayList<>(orders.size());
        for (Order order : orders) {
            OrderVO vo = new OrderVO();
            vo.setId(order.getId());
            vo.setOrderNo(order.getOrderNo());
            vo.setItemId(order.getItemId());
            vo.setItemTitle(order.getItemTitle());
            vo.setItemPrice(order.getItemPrice());
            vo.setAmount(order.getAmount());
            vo.setBuyerId(order.getBuyerId());
            vo.setSellerId(order.getSellerId());
            vo.setBuyer(UserBriefVO.of(userMap.get(order.getBuyerId())));
            vo.setSeller(UserBriefVO.of(userMap.get(order.getSellerId())));
            vo.setStatus(order.getStatus());
            vo.setStatusText(OrderVO.statusText(order.getStatus()));
            vo.setVerifyAt(order.getVerifyAt());
            vo.setCancelReason(order.getCancelReason());
            vo.setRemark(order.getRemark());
            vo.setExpireAt(order.getExpireAt());
            vo.setCreatedAt(order.getCreatedAt());

            boolean isBuyer = viewerId != null && viewerId.equals(order.getBuyerId());
            boolean isSeller = viewerId != null && viewerId.equals(order.getSellerId());
            vo.setMyRole(isBuyer ? "buyer" : (isSeller ? "seller" : null));

            // 核销码只给买家看：卖家必须由买家当面出示
            if (isBuyer) {
                vo.setVerifyCode(order.getVerifyCode());
            }

            Item item = itemMap.get(order.getItemId());
            if (item != null) {
                vo.setItemStatus(item.getStatus());
                List<String> images = JsonUtil.toStringList(item.getImages());
                vo.setItemImage(images.isEmpty() ? null : images.get(0));
            }

            boolean reviewed = reviewedOrderIds.contains(order.getId());
            vo.setReviewed(reviewed);
            vo.setCanCancel(ACTIVE_STATUS.contains(order.getStatus()) && (isBuyer || isSeller));
            vo.setCanVerify(isSeller && Objects.equals(order.getStatus(), STATUS_WAIT_MEET));
            vo.setCanReview(Objects.equals(order.getStatus(), STATUS_DONE) && !reviewed
                    && (isBuyer || isSeller));
            list.add(vo);
        }
        return list;
    }

    /** 供其他服务查询订单参与方用（评价模块校验用） */
    public Order getOrderOrThrow(Long orderId) {
        return requireOrder(orderId);
    }

    /** 供评价模块判断「当前用户在该订单中是否已评价」 */
    public Map<Long, Boolean> reviewedFlags(List<Long> orderIds, Long userId) {
        if (orderIds == null || orderIds.isEmpty() || userId == null) {
            return Collections.emptyMap();
        }
        Set<Long> ids = reviewMapper.selectList(Wrappers.<Review>lambdaQuery()
                        .eq(Review::getFromUserId, userId)
                        .in(Review::getOrderId, orderIds))
                .stream().map(Review::getOrderId).collect(Collectors.toSet());
        Map<Long, Boolean> flags = new HashMap<>();
        for (Long id : orderIds) {
            flags.put(id, ids.contains(id));
        }
        return flags;
    }
}
