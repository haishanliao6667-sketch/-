package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.ItemCreateRequest;
import com.campus.market.dto.ItemQueryRequest;
import com.campus.market.entity.Block;
import com.campus.market.entity.Collect;
import com.campus.market.entity.Item;
import com.campus.market.entity.ItemCategory;
import com.campus.market.entity.Like;
import com.campus.market.entity.Order;
import com.campus.market.entity.User;
import com.campus.market.mapper.BlockMapper;
import com.campus.market.mapper.CollectMapper;
import com.campus.market.mapper.ItemCategoryMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.LikeMapper;
import com.campus.market.mapper.OrderMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.service.moderation.ModerationService;
import com.campus.market.util.JsonUtil;
import com.campus.market.vo.ItemVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 闲置商品：发布、筛选、详情、编辑、上下架。
 *
 * <p>商品状态机（t_item.status）：</p>
 * <pre>
 *   0 待审 ──审核通过──▶ 1 在售 ──买家下单──▶ 2 已预订 ──面交核销──▶ 3 已售出
 *                        │                    │
 *                        └──卖家下架──▶ 4 已下架  └──订单取消/超时──▶ 回到 1 在售
 *   命中拦截级敏感词 / 管理员判定违规 ──▶ 5 违规下架
 * </pre>
 *
 * <p>状态迁移一律通过**带条件的 UPDATE**（CAS）完成，而不是「先查再改」，
 * 这样并发下单时只有一个买家能成功把商品从「在售」推到「已预订」。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ItemService {

    /* ---------------- 商品状态 ---------------- */
    public static final int STATUS_PENDING = 0;
    public static final int STATUS_ON_SALE = 1;
    public static final int STATUS_RESERVED = 2;
    public static final int STATUS_SOLD = 3;
    public static final int STATUS_OFF = 4;
    public static final int STATUS_BANNED = 5;

    /** 在售 + 已预订 + 已售出：他人可见的状态集合 */
    private static final List<Integer> PUBLIC_STATUS = List.of(STATUS_ON_SALE, STATUS_RESERVED, STATUS_SOLD);

    private static final int MAX_IMAGES = 9;
    private static final int MAX_PAGE_SIZE = 50;
    private static final int RELATED_LIMIT = 6;

    /** 命中复审级（「先付款」「私下转账」等）时下发的防诈骗提示 */
    private static final String RISK_TIP =
            "该商品描述涉及转账、预付等敏感表述，请坚持当面验货、当面交付；"
                    + "平台只做信息撮合，不经手任何资金。";

    private final ItemMapper itemMapper;
    private final ItemCategoryMapper itemCategoryMapper;
    private final UserMapper userMapper;
    private final LikeMapper likeMapper;
    private final CollectMapper collectMapper;
    private final BlockMapper blockMapper;
    private final OrderMapper orderMapper;
    private final ModerationService moderationService;
    private final UserService userService;
    private final InteractionService interactionService;

    /* ================================================================== */
    /* 发布 / 编辑                                                        */
    /* ================================================================== */

    @Transactional
    public ItemVO create(ItemCreateRequest req) {
        Long userId = UserContext.requireUserId();
        // 身份门槛：未认证只能浏览，认证后才能发布
        userService.requireVerifiedUser(userId);
        User user = userMapper.selectById(userId);

        ItemCategory category = requireCategory(req.getCategoryId());
        String title = requireText(req.getTitle(), "请填写商品标题", 64);
        String description = requireText(req.getDescription(), "请填写商品描述", 2000);
        BigDecimal price = requirePrice(req.getPrice());
        int condition = requireCondition(req.getConditionLevel());
        int tradeMode = requireTradeMode(req.getTradeMode());
        List<String> images = requireImages(req.getImages());

        // 违禁品识别（M4-10）：代写、代考、烟酒、处方药等词条在词库里是拦截级，
        // 命中即不落库；「先付款」类复审级词条允许发布，展示风险提示并进入人工复核队列。
        ModerationService.ModerationResult audit =
                moderationService.check(title, description);
        if (!audit.isWritable()) {
            throw new BizException(ResultCode.ITEM_REJECTED, audit.getMessage());
        }

        Item item = new Item();
        item.setUserId(userId);
        item.setCategoryId(category.getId());
        item.setTitle(title);
        item.setDescription(description);
        item.setImages(images.isEmpty() ? null : JsonUtil.toJson(images));
        item.setPrice(price);
        item.setOriginalPrice(req.getOriginalPrice());
        item.setNegotiable(Boolean.FALSE.equals(req.getNegotiable()) ? 0 : 1);
        item.setConditionLevel(condition);
        item.setTradeMode(tradeMode);
        item.setCampusId(req.getCampusId() != null ? req.getCampusId()
                : (user == null || user.getCampusId() == null ? 0 : user.getCampusId()));
        item.setBuilding(StringUtils.hasText(req.getBuilding()) ? req.getBuilding()
                : (user == null ? null : user.getBuilding()));
        item.setCourseCode(StringUtils.hasText(req.getCourseCode()) ? req.getCourseCode().trim() : null);
        item.setAuditLevel(audit.getLevel());
        item.setAuditHits(audit.hitText());
        item.setReviewStatus(ModerationService.initialReviewStatus(audit.getLevel()));
        item.setViewCount(0);
        item.setWantCount(0);
        item.setStatus(audit.getLevel() >= ModerationService.LEVEL_REVIEW && moderationService.isPrePublish()
                ? STATUS_PENDING : STATUS_ON_SALE);
        itemMapper.insert(item);

        log.info("用户 {} 发布商品 {}《{}》，价格 {}，审核等级 {}",
                userId, item.getId(), title, price, audit.getLevel());
        return toVO(item, userId, true);
    }

    @Transactional
    public ItemVO update(Long id, ItemCreateRequest req) {
        Long userId = UserContext.requireUserId();
        Item item = requireOwnItem(id, userId);
        if (item.getStatus() == STATUS_SOLD) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "已售出的商品不能编辑");
        }
        if (item.getStatus() == STATUS_RESERVED) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "商品已被预订，请先取消订单后再编辑");
        }

        ItemCategory category = requireCategory(req.getCategoryId());
        String title = requireText(req.getTitle(), "请填写商品标题", 64);
        String description = requireText(req.getDescription(), "请填写商品描述", 2000);
        BigDecimal price = requirePrice(req.getPrice());
        int condition = requireCondition(req.getConditionLevel());
        int tradeMode = requireTradeMode(req.getTradeMode());
        List<String> images = requireImages(req.getImages());

        ModerationService.ModerationResult audit = moderationService.check(title, description);
        if (!audit.isWritable()) {
            throw new BizException(ResultCode.ITEM_REJECTED, audit.getMessage());
        }

        item.setCategoryId(category.getId());
        item.setTitle(title);
        item.setDescription(description);
        item.setImages(images.isEmpty() ? null : JsonUtil.toJson(images));
        item.setPrice(price);
        item.setOriginalPrice(req.getOriginalPrice());
        item.setNegotiable(Boolean.FALSE.equals(req.getNegotiable()) ? 0 : 1);
        item.setConditionLevel(condition);
        item.setTradeMode(tradeMode);
        if (req.getCampusId() != null) {
            item.setCampusId(req.getCampusId());
        }
        if (StringUtils.hasText(req.getBuilding())) {
            item.setBuilding(req.getBuilding());
        }
        if (StringUtils.hasText(req.getCourseCode())) {
            item.setCourseCode(req.getCourseCode().trim());
        }
        item.setAuditLevel(audit.getLevel());
        item.setAuditHits(audit.hitText());
        boolean needReview = audit.getLevel() >= ModerationService.LEVEL_REVIEW;
        // 先发后审的复审级仍要进入人工队列；已通过后再次编辑命中复核词，要重新复核。
        item.setReviewStatus(ModerationService.initialReviewStatus(audit.getLevel()));
        // 已下架、在售或先审后发待审的商品编辑后，按新的机审结果决定是否在售
        if (item.getStatus() == STATUS_OFF || item.getStatus() == STATUS_ON_SALE
                || item.getStatus() == STATUS_PENDING) {
            item.setStatus(needReview && moderationService.isPrePublish()
                    ? STATUS_PENDING : STATUS_ON_SALE);
        }
        itemMapper.updateById(item);

        log.info("用户 {} 编辑商品 {}，审核等级 {}", userId, id, audit.getLevel());
        return toVO(itemMapper.selectById(id), userId, true);
    }

    /* ================================================================== */
    /* 查询                                                               */
    /* ================================================================== */

    /** 商品列表与筛选（M4-02） */
    public PageResult<ItemVO> list(ItemQueryRequest q) {
        Long viewerId = UserContext.userIdOrNull();

        LambdaQueryWrapper<Item> wrapper = Wrappers.<Item>lambdaQuery();
        wrapper.eq(Item::getStatus, q.getStatus() == null ? STATUS_ON_SALE : q.getStatus());
        if (q.getCategoryId() != null) {
            wrapper.eq(Item::getCategoryId, q.getCategoryId());
        }
        if (q.getCampusId() != null) {
            wrapper.eq(Item::getCampusId, q.getCampusId());
        }
        if (q.getSellerId() != null) {
            wrapper.eq(Item::getUserId, q.getSellerId());
        }
        if (q.getTradeMode() != null) {
            wrapper.eq(Item::getTradeMode, q.getTradeMode());
        }
        if (q.getConditionMin() != null) {
            wrapper.ge(Item::getConditionLevel, q.getConditionMin());
        }
        if (q.getPriceMin() != null) {
            wrapper.ge(Item::getPrice, q.getPriceMin());
        }
        if (q.getPriceMax() != null) {
            wrapper.le(Item::getPrice, q.getPriceMax());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            // 中文全文索引（ngram）留给 M7 搜索模块统一处理；这里用 LIKE 保证筛选即时可用
            wrapper.and(w -> w.like(Item::getTitle, kw).or().like(Item::getDescription, kw));
        }
        Set<Long> excluded = excludedUserIds(viewerId);
        if (!excluded.isEmpty()) {
            wrapper.notIn(Item::getUserId, excluded);
        }

        String sort = q.getSort() == null ? "new" : q.getSort();
        switch (sort) {
            case "price_asc" -> wrapper.orderByAsc(Item::getPrice).orderByDesc(Item::getId);
            case "price_desc" -> wrapper.orderByDesc(Item::getPrice).orderByDesc(Item::getId);
            case "want" -> wrapper.orderByDesc(Item::getWantCount).orderByDesc(Item::getId);
            default -> wrapper.orderByDesc(Item::getId);
        }

        long page = Math.max(q.getPage(), 1);
        long size = Math.min(Math.max(q.getSize(), 1), MAX_PAGE_SIZE);
        Page<Item> result = itemMapper.selectPage(new Page<>(page, size), wrapper);
        return PageResult.of(result.getTotal(), page, size, toVOList(result.getRecords(), viewerId));
    }

    /** 商品详情（M4-03），游客可访问；他人访问累加浏览量 */
    @Transactional
    public ItemVO detail(Long id) {
        Long viewerId = UserContext.userIdOrNull();
        Item item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        boolean owner = viewerId != null && viewerId.equals(item.getUserId());
        if (!PUBLIC_STATUS.contains(item.getStatus()) && !owner && !UserContext.isAdmin()) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }

        if (!owner) {
            itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                    .eq(Item::getId, id)
                    .setSql("view_count = view_count + 1"));
            item.setViewCount(item.getViewCount() == null ? 1 : item.getViewCount() + 1);
        }

        ItemVO vo = toVO(item, viewerId, true);
        vo.setActiveOrderId(activeOrderId(item, viewerId));
        return vo;
    }

    /** 同类推荐（M4-03）：同分类的在售商品，按想要数排序 */
    public List<ItemVO> related(Long id) {
        Item item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        List<Item> list = itemMapper.selectList(Wrappers.<Item>lambdaQuery()
                .eq(Item::getStatus, STATUS_ON_SALE)
                .eq(item.getCategoryId() != null, Item::getCategoryId, item.getCategoryId())
                .ne(Item::getId, id)
                .orderByDesc(Item::getWantCount)
                .orderByDesc(Item::getId)
                .last("limit " + RELATED_LIMIT));
        return toVOList(list, UserContext.userIdOrNull());
    }

    /** 某用户的商品列表，游客可访问；本人可见全部状态 */
    public PageResult<ItemVO> userItems(Long userId, long page, long size, List<Integer> excludeStatus) {
        Long viewerId = UserContext.userIdOrNull();
        boolean self = viewerId != null && viewerId.equals(userId);

        LambdaQueryWrapper<Item> wrapper = Wrappers.<Item>lambdaQuery()
                .eq(Item::getUserId, userId)
                .orderByDesc(Item::getId);
        if (!self) {
            wrapper.in(Item::getStatus, PUBLIC_STATUS);
        }
        // 精确排除某些状态（如「我的闲置」要过滤掉已售出），
        // 让 total 是真实数量，而不是客户端过滤后剩下的条数
        if (excludeStatus != null && !excludeStatus.isEmpty()) {
            wrapper.notIn(Item::getStatus, excludeStatus);
        }
        long safePage = Math.max(page, 1);
        long safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Item> result = itemMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        return PageResult.of(result.getTotal(), safePage, safeSize,
                toVOList(result.getRecords(), viewerId));
    }

    /* ================================================================== */
    /* 想要（M4-04）                                                      */
    /* ================================================================== */

    /**
     * 标记「想要」。复用 {@link InteractionService} 的点赞引擎：
     * 缓存 Set 原子去重 + t_like 唯一键兜底，计数落在 t_item.want_count。
     *
     * <p>重复想要视为幂等成功，直接返回当前想要数。</p>
     */
    public int want(Long itemId) {
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        try {
            return interactionService.like(InteractionService.TARGET_ITEM, itemId);
        } catch (BizException e) {
            if (e.getCode() == ResultCode.ALREADY_LIKED.getCode()) {
                Item latest = itemMapper.selectById(itemId);
                return latest == null ? 0 : latest.getWantCount();
            }
            throw e;
        }
    }

    /** 取消「想要」，幂等 */
    public int unwant(Long itemId) {
        Item item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        return interactionService.unlike(InteractionService.TARGET_ITEM, itemId);
    }

    /* ================================================================== */
    /* 上下架 / 删除                                                      */
    /* ================================================================== */

    @Transactional
    public void offShelf(Long id) {
        Long userId = UserContext.requireUserId();
        Item item = requireOwnItem(id, userId);
        if (item.getStatus() == STATUS_OFF) {
            return;                                     // 幂等
        }
        if (item.getStatus() == STATUS_SOLD) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "已售出的商品无需下架");
        }
        if (item.getStatus() == STATUS_RESERVED) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "商品已被预订，请先取消订单");
        }
        int rows = itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                .eq(Item::getId, id)
                .in(Item::getStatus, STATUS_ON_SALE, STATUS_PENDING)
                .set(Item::getStatus, STATUS_OFF)
                .set(Item::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "商品状态已变化，请刷新后重试");
        }
        log.info("用户 {} 下架商品 {}", userId, id);
    }

    @Transactional
    public void onShelf(Long id) {
        Long userId = UserContext.requireUserId();
        Item item = requireOwnItem(id, userId);
        if (item.getStatus() == STATUS_ON_SALE) {
            return;                                     // 幂等
        }
        if (item.getStatus() != STATUS_OFF) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "只有已下架的商品可以重新上架");
        }
        int rows = itemMapper.update(null, Wrappers.<Item>lambdaUpdate()
                .eq(Item::getId, id)
                .eq(Item::getStatus, STATUS_OFF)
                .set(Item::getStatus, STATUS_ON_SALE)
                .set(Item::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "商品状态已变化，请刷新后重试");
        }
        log.info("用户 {} 重新上架商品 {}", userId, id);
    }

    @Transactional
    public void delete(Long id) {
        Long userId = UserContext.requireUserId();
        requireOwnItem(id, userId);
        Long orders = orderMapper.selectCount(Wrappers.<Order>lambdaQuery()
                .eq(Order::getItemId, id));
        if (orders != null && orders > 0) {
            // 有交易记录的商品不允许物理删除，保证订单可追溯
            throw new BizException(ResultCode.ORDER_STATUS_ILLEGAL, "该商品已有交易记录，只能下架不能删除");
        }
        itemMapper.deleteById(id);
        log.info("用户 {} 删除商品 {}", userId, id);
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    private Item requireOwnItem(Long id, Long userId) {
        Item item = itemMapper.selectById(id);
        if (item == null) {
            throw new BizException(ResultCode.ITEM_NOT_FOUND);
        }
        if (!userId.equals(item.getUserId())) {
            throw new BizException(ResultCode.ITEM_NOT_OWNER);
        }
        return item;
    }

    private ItemCategory requireCategory(Integer categoryId) {
        if (categoryId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择商品类目");
        }
        ItemCategory category = itemCategoryMapper.selectById(categoryId);
        if (category == null || category.getEnabled() == null || category.getEnabled() != 1) {
            throw new BizException(ResultCode.PARAM_ERROR, "商品类目不存在或已停用");
        }
        return category;
    }

    private String requireText(String text, String message, int maxLength) {
        if (!StringUtils.hasText(text)) {
            throw new BizException(ResultCode.PARAM_ERROR, message);
        }
        String clean = text.trim();
        if (clean.length() > maxLength) {
            throw new BizException(ResultCode.PARAM_ERROR, "内容超出 " + maxLength + " 字限制");
        }
        return clean;
    }

    private BigDecimal requirePrice(BigDecimal price) {
        if (price == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请填写价格");
        }
        if (price.signum() < 0) {
            throw new BizException(ResultCode.PARAM_ERROR, "价格不能为负");
        }
        return price;
    }

    private int requireCondition(Integer condition) {
        int value = condition == null ? 9 : condition;
        if (value < 1 || value > 10) {
            throw new BizException(ResultCode.PARAM_ERROR, "成色取值 1-10");
        }
        return value;
    }

    private int requireTradeMode(Integer mode) {
        int value = mode == null ? 0 : mode;
        if (value < 0 || value > 3) {
            throw new BizException(ResultCode.PARAM_ERROR, "交易方式取值 0-3");
        }
        return value;
    }

    private List<String> requireImages(List<String> images) {
        if (images == null) {
            return Collections.emptyList();
        }
        List<String> cleaned = images.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        if (cleaned.size() > MAX_IMAGES) {
            throw new BizException(ResultCode.PARAM_ERROR, "最多上传 " + MAX_IMAGES + " 张图片");
        }
        return cleaned;
    }

    /** 该商品进行中的订单：卖家与下单买家可见 */
    private Long activeOrderId(Item item, Long viewerId) {
        if (viewerId == null) {
            return null;
        }
        Order active = orderMapper.selectOne(Wrappers.<Order>lambdaQuery()
                .eq(Order::getItemId, item.getId())
                .in(Order::getStatus, OrderService.STATUS_PENDING_CONFIRM, OrderService.STATUS_WAIT_MEET)
                .orderByDesc(Order::getId)
                .last("limit 1"));
        if (active == null) {
            return null;
        }
        if (viewerId.equals(item.getUserId()) || viewerId.equals(active.getBuyerId())) {
            return active.getId();
        }
        return null;
    }

    /** 我拉黑的 + 拉黑我的，列表里统一隐藏，避免互相刷屏 */
    private Set<Long> excludedUserIds(Long viewerId) {
        if (viewerId == null) {
            return Collections.emptySet();
        }
        Set<Long> ids = new HashSet<>();
        blockMapper.selectList(Wrappers.<Block>lambdaQuery()
                        .eq(Block::getUserId, viewerId))
                .forEach(b -> ids.add(b.getBlockUserId()));
        blockMapper.selectList(Wrappers.<Block>lambdaQuery()
                        .eq(Block::getBlockUserId, viewerId))
                .forEach(b -> ids.add(b.getUserId()));
        return ids;
    }

    private List<ItemVO> toVOList(List<Item> items, Long viewerId) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }
        // 批量装配：一页 N 条商品只查 3~4 次库（卖家、类目、我的想要、我的收藏）
        Set<Long> userIds = items.stream().map(Item::getUserId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> userMap = userIds.isEmpty() ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        Set<Integer> categoryIds = items.stream().map(Item::getCategoryId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Integer, String> categoryNames = new HashMap<>();
        if (!categoryIds.isEmpty()) {
            for (ItemCategory c : itemCategoryMapper.selectBatchIds(categoryIds)) {
                categoryNames.put(c.getId(), c.getName());
            }
        }

        Set<Long> itemIds = items.stream().map(Item::getId).collect(Collectors.toSet());
        Set<Long> wantedIds = likedItemIds(viewerId, itemIds);
        Set<Long> collectedIds = collectedItemIds(viewerId, itemIds);

        List<ItemVO> list = new ArrayList<>(items.size());
        for (Item item : items) {
            ItemVO vo = toVO(item, viewerId, false);
            User seller = userMap.get(item.getUserId());
            if (seller != null) {
                vo.setSeller(UserBriefVO.of(seller));
            }
            if (item.getCategoryId() != null) {
                vo.setCategoryName(categoryNames.get(item.getCategoryId()));
            }
            vo.setWanted(wantedIds.contains(item.getId()));
            vo.setCollected(collectedIds.contains(item.getId()));
            list.add(vo);
        }
        return list;
    }

    private Set<Long> likedItemIds(Long viewerId, Collection<Long> itemIds) {
        if (viewerId == null || itemIds.isEmpty()) {
            return Collections.emptySet();
        }
        return likeMapper.selectList(Wrappers.<Like>lambdaQuery()
                        .eq(Like::getUserId, viewerId)
                        .eq(Like::getTargetType, InteractionService.TARGET_ITEM)
                        .in(Like::getTargetId, itemIds))
                .stream().map(Like::getTargetId).collect(Collectors.toSet());
    }

    private Set<Long> collectedItemIds(Long viewerId, Collection<Long> itemIds) {
        if (viewerId == null || itemIds.isEmpty()) {
            return Collections.emptySet();
        }
        return collectMapper.selectList(Wrappers.<Collect>lambdaQuery()
                        .eq(Collect::getUserId, viewerId)
                        .eq(Collect::getTargetType, InteractionService.TARGET_ITEM)
                        .in(Collect::getTargetId, itemIds))
                .stream().map(Collect::getTargetId).collect(Collectors.toSet());
    }

    /**
     * 单条商品 → VO。
     *
     * @param withDescription 列表页不带描述（省流量），详情页带
     */
    private ItemVO toVO(Item item, Long viewerId, boolean withDescription) {
        ItemVO vo = new ItemVO();
        vo.setId(item.getId());
        vo.setCategoryId(item.getCategoryId());
        vo.setTitle(item.getTitle());
        if (withDescription) {
            vo.setDescription(item.getDescription());
        }
        vo.setImages(JsonUtil.toStringList(item.getImages()));
        vo.setPrice(item.getPrice());
        vo.setOriginalPrice(item.getOriginalPrice());
        vo.setNegotiable(item.getNegotiable() == null || item.getNegotiable() == 1);
        vo.setConditionLevel(item.getConditionLevel());
        vo.setConditionText(ItemVO.conditionText(item.getConditionLevel()));
        vo.setTradeMode(item.getTradeMode());
        vo.setTradeModeText(ItemVO.tradeModeText(item.getTradeMode()));
        vo.setCampusId(item.getCampusId());
        vo.setBuilding(item.getBuilding());
        vo.setStatus(item.getStatus());
        vo.setStatusText(ItemVO.statusText(item.getStatus()));
        vo.setViewCount(item.getViewCount());
        vo.setWantCount(item.getWantCount());
        vo.setCourseCode(item.getCourseCode());
        vo.setCreatedAt(item.getCreatedAt());
        vo.setMine(viewerId != null && viewerId.equals(item.getUserId()));
        vo.setWanted(false);
        vo.setCollected(false);
        if (item.getAuditLevel() != null && item.getAuditLevel() >= ModerationService.LEVEL_REVIEW) {
            vo.setRiskTip(RISK_TIP);
        }
        if (withDescription) {
            User seller = item.getUserId() == null ? null : userMapper.selectById(item.getUserId());
            vo.setSeller(UserBriefVO.of(seller));
            if (item.getCategoryId() != null) {
                ItemCategory category = itemCategoryMapper.selectById(item.getCategoryId());
                vo.setCategoryName(category == null ? null : category.getName());
            }
            vo.setWanted(!likedItemIds(viewerId, List.of(item.getId())).isEmpty());
            vo.setCollected(!collectedItemIds(viewerId, List.of(item.getId())).isEmpty());
        }
        return vo;
    }
}
