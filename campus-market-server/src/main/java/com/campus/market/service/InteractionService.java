package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.campus.market.common.BizException;
import com.campus.market.common.PageResult;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.CommentCreateRequest;
import com.campus.market.entity.Collect;
import com.campus.market.entity.Comment;
import com.campus.market.entity.Item;
import com.campus.market.entity.Like;
import com.campus.market.entity.Post;
import com.campus.market.entity.User;
import com.campus.market.mapper.CollectMapper;
import com.campus.market.mapper.CommentMapper;
import com.campus.market.mapper.ItemMapper;
import com.campus.market.mapper.LikeMapper;
import com.campus.market.mapper.PostMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.service.moderation.ModerationService;
import com.campus.market.vo.CommentVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 互动：点赞、收藏、评论与回复。
 *
 * <h3>点赞的一致性设计</h3>
 * <pre>
 *   ① 缓存 Set 原子去重   —— 高并发下挡住绝大多数重复请求（O(1)，不碰数据库）
 *   ② 数据库唯一索引兜底   —— 缓存重启/漂移时的最终保证，重复插入抛 DuplicateKeyException
 *   ③ 计数以数据库为准     —— 用 like_count = like_count + 1 的原子 SQL，避免「先查后改」丢更新
 *   ④ 缓存计数做读加速     —— 列表页读缓存，详情页以数据库为准
 *   ⑤ 定时校准             —— 以 t_like 重新计算计数并回写，收敛任何漂移
 * </pre>
 * 这样即使缓存整个重启，数据也不会错，只是去重路径退化为「靠数据库唯一键」。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InteractionService {

    /** 互动目标类型 */
    public static final int TARGET_POST = 1;
    public static final int TARGET_COMMENT = 2;
    public static final int TARGET_ITEM = 3;

    private static final Duration LIKE_SET_TTL = Duration.ofDays(30);
    private static final String LIKE_KEY = "like:%d:%d";
    private static final String COLLECT_KEY = "collect:%d:%d";
    private static final String COUNT_KEY = "count:%d:%d";
    /** 一级评论默认带出的回复条数 */
    private static final int REPLY_PREVIEW = 2;

    private final LikeMapper likeMapper;
    private final CollectMapper collectMapper;
    private final CommentMapper commentMapper;
    private final PostMapper postMapper;
    private final ItemMapper itemMapper;
    private final UserMapper userMapper;
    private final CacheService cacheService;
    private final PostService postService;
    private final UserService userService;
    private final NotificationService notificationService;
    private final ModerationService moderationService;

    /* ================================================================== */
    /* 点赞                                                               */
    /* ================================================================== */

    @Transactional
    public int like(int targetType, Long targetId) {
        Long userId = UserContext.requireUserId();
        String key = String.format(LIKE_KEY, targetType, targetId);

        // ① 缓存原子去重
        if (!cacheService.setAdd(key, String.valueOf(userId))) {
            throw new BizException(ResultCode.ALREADY_LIKED);
        }
        cacheService.expire(key, LIKE_SET_TTL);

        // ② 数据库唯一键兜底
        try {
            Like like = new Like();
            like.setUserId(userId);
            like.setTargetType(targetType);
            like.setTargetId(targetId);
            likeMapper.insert(like);
        } catch (DuplicateKeyException e) {
            // 缓存与库不一致（如缓存重启），库为准
            throw new BizException(ResultCode.ALREADY_LIKED);
        }

        // ③ 计数
        int count = incrCount(targetType, targetId, 1);

        // ④ 通知作者（评论点赞不打扰，只对动态/商品点赞发通知）
        if (targetType == TARGET_POST) {
            Post post = postMapper.selectById(targetId);
            if (post != null) {
                User me = userMapper.selectById(userId);
                notificationService.push(post.getUserId(), NotificationService.TYPE_LIKE,
                        me == null ? "有人赞了你" : me.getNickname() + " 赞了你的动态",
                        post.getTitle() == null ? post.getContent() : post.getTitle(),
                        NotificationService.TARGET_POST, targetId, userId);
            }
            postService.refreshHotScore(targetId);
        } else if (targetType == TARGET_COMMENT) {
            Comment comment = commentMapper.selectById(targetId);
            if (comment != null) {
                User me = userMapper.selectById(userId);
                notificationService.push(comment.getUserId(), NotificationService.TYPE_LIKE,
                        me == null ? "有人赞了你的评论" : me.getNickname() + " 赞了你的评论",
                        comment.getContent(), NotificationService.TARGET_COMMENT, targetId, userId);
            }
        } else if (targetType == TARGET_ITEM) {
            // 商品的「点赞」语义是「想要」，计数落在 t_item.want_count
            Item item = itemMapper.selectById(targetId);
            if (item != null) {
                User me = userMapper.selectById(userId);
                notificationService.push(item.getUserId(), NotificationService.TYPE_LIKE,
                        me == null ? "有人想要你的商品" : me.getNickname() + " 想要你的商品",
                        item.getTitle(), NotificationService.TARGET_ITEM, targetId, userId);
            }
        }
        return count;
    }

    @Transactional
    public int unlike(int targetType, Long targetId) {
        Long userId = UserContext.requireUserId();
        cacheService.setRemove(String.format(LIKE_KEY, targetType, targetId), String.valueOf(userId));

        int deleted = likeMapper.delete(Wrappers.<Like>lambdaQuery()
                .eq(Like::getUserId, userId)
                .eq(Like::getTargetType, targetType)
                .eq(Like::getTargetId, targetId));
        if (deleted == 0) {
            // 本来就没点过赞，幂等返回当前计数
            return currentCount(targetType, targetId);
        }
        return incrCount(targetType, targetId, -1);
    }

    public boolean isLiked(Long userId, int targetType, Long targetId) {
        if (userId == null) {
            return false;
        }
        // 先查缓存，未命中再查库
        if (cacheService.setIsMember(String.format(LIKE_KEY, targetType, targetId), String.valueOf(userId))) {
            return true;
        }
        Long c = likeMapper.selectCount(Wrappers.<Like>lambdaQuery()
                .eq(Like::getUserId, userId)
                .eq(Like::getTargetType, targetType)
                .eq(Like::getTargetId, targetId));
        return c != null && c > 0;
    }

    /* ================================================================== */
    /* 收藏                                                               */
    /* ================================================================== */

    @Transactional
    public void collect(int targetType, Long targetId, String folder) {
        Long userId = UserContext.requireUserId();
        String key = String.format(COLLECT_KEY, targetType, targetId);
        if (!cacheService.setAdd(key, String.valueOf(userId))) {
            throw new BizException(ResultCode.PARAM_ERROR, "已经收藏过了");
        }
        cacheService.expire(key, LIKE_SET_TTL);
        try {
            Collect collect = new Collect();
            collect.setUserId(userId);
            collect.setTargetType(targetType);
            collect.setTargetId(targetId);
            collect.setFolder(folder == null || folder.isBlank() ? "默认收藏夹" : folder);
            collectMapper.insert(collect);
        } catch (DuplicateKeyException e) {
            throw new BizException(ResultCode.PARAM_ERROR, "已经收藏过了");
        }
        if (targetType == TARGET_POST) {
            postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                    .eq(Post::getId, targetId)
                    .setSql("collect_count = collect_count + 1"));
            postService.refreshHotScore(targetId);
        }
    }

    @Transactional
    public void uncollect(int targetType, Long targetId) {
        Long userId = UserContext.requireUserId();
        cacheService.setRemove(String.format(COLLECT_KEY, targetType, targetId), String.valueOf(userId));
        int deleted = collectMapper.delete(Wrappers.<Collect>lambdaQuery()
                .eq(Collect::getUserId, userId)
                .eq(Collect::getTargetType, targetType)
                .eq(Collect::getTargetId, targetId));
        if (deleted > 0 && targetType == TARGET_POST) {
            postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                    .eq(Post::getId, targetId)
                    .setSql("collect_count = GREATEST(collect_count - 1, 0)"));
            postService.refreshHotScore(targetId);
        }
    }

    public boolean isCollected(Long userId, int targetType, Long targetId) {
        if (userId == null) {
            return false;
        }
        if (cacheService.setIsMember(String.format(COLLECT_KEY, targetType, targetId), String.valueOf(userId))) {
            return true;
        }
        Long c = collectMapper.selectCount(Wrappers.<Collect>lambdaQuery()
                .eq(Collect::getUserId, userId)
                .eq(Collect::getTargetType, targetType)
                .eq(Collect::getTargetId, targetId));
        return c != null && c > 0;
    }

    /* ================================================================== */
    /* 评论                                                               */
    /* ================================================================== */

    @Transactional
    public CommentVO addComment(Long postId, CommentCreateRequest req) {
        Long userId = UserContext.requireUserId();
        userService.requireVerifiedUser(userId);
        Post post = postService.requirePost(postId);

        ModerationService.ModerationResult audit = moderationService.check(req.getContent());
        if (!audit.isWritable()) {
            throw new BizException(ResultCode.CONTENT_REJECTED, audit.getMessage());
        }

        long parentId = req.getParentId() == null ? 0L : req.getParentId();
        long rootId = 0L;
        long replyToUserId = 0L;
        if (parentId > 0) {
            Comment parent = commentMapper.selectById(parentId);
            if (parent == null || !postId.equals(parent.getPostId())) {
                throw new BizException(ResultCode.COMMENT_NOT_FOUND);
            }
            // 二级回复统一挂到根评论下，便于「楼中楼」聚合
            rootId = parent.getRootId() != null && parent.getRootId() > 0 ? parent.getRootId() : parent.getId();
            replyToUserId = parent.getUserId();
        }

        Comment comment = new Comment();
        comment.setPostId(postId);
        comment.setUserId(userId);
        comment.setParentId(parentId);
        comment.setRootId(rootId);
        comment.setReplyToUserId(replyToUserId);
        comment.setContent(req.getContent());
        comment.setLikeCount(0);
        comment.setAuditLevel(audit.getLevel());
        boolean needReview = audit.getLevel() >= ModerationService.LEVEL_REVIEW
                && moderationService.isPrePublish();
        comment.setStatus(needReview ? 0 : 1);
        commentMapper.insert(comment);

        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, postId)
                .setSql("comment_count = comment_count + 1"));
        postService.refreshHotScore(postId);

        // 通知：动态作者
        User me = userMapper.selectById(userId);
        String who = me == null ? "有人" : me.getNickname();
        notificationService.push(post.getUserId(), NotificationService.TYPE_COMMENT,
                who + " 评论了你的动态", req.getContent(),
                NotificationService.TARGET_POST, postId, userId);
        // 通知：被回复人（与动态作者不同时）
        if (replyToUserId > 0 && !Long.valueOf(replyToUserId).equals(post.getUserId())) {
            notificationService.push(replyToUserId, NotificationService.TYPE_COMMENT,
                    who + " 回复了你", req.getContent(),
                    NotificationService.TARGET_POST, postId, userId);
        }

        // 装配返回 VO：需要评论人（以及被回复人）的简要信息，避免返回「用户2」这类兜底昵称
        Set<Long> briefIds = new HashSet<>();
        briefIds.add(userId);
        if (replyToUserId > 0) {
            briefIds.add(replyToUserId);
        }
        return toCommentVO(comment, userId, post.getUserId(),
                postService.briefMap(briefIds), Collections.emptySet());
    }

    /** 评论列表：一级评论分页，每条带前 2 条回复 */
    public PageResult<CommentVO> listComments(Long postId, long pageNo, long size) {
        Long me = UserContext.userIdOrNull();
        Post post = postService.requirePost(postId);

        Page<Comment> page = commentMapper.selectPage(new Page<>(pageNo, size),
                Wrappers.<Comment>lambdaQuery()
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getParentId, 0L)
                        .eq(Comment::getStatus, 1)
                        .orderByDesc(Comment::getId));
        List<Comment> roots = page.getRecords();
        if (roots.isEmpty()) {
            return PageResult.empty(pageNo, size);
        }

        List<Long> rootIds = roots.stream().map(Comment::getId).toList();
        // 一次性取出这些根评论下的全部回复，避免逐条查询
        List<Comment> allReplies = commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                .in(Comment::getRootId, rootIds)
                .eq(Comment::getStatus, 1)
                .orderByAsc(Comment::getId));

        Set<Long> userIds = new HashSet<>();
        roots.forEach(c -> userIds.add(c.getUserId()));
        allReplies.forEach(c -> userIds.add(c.getUserId()));
        allReplies.forEach(c -> {
            if (c.getReplyToUserId() != null && c.getReplyToUserId() > 0) {
                userIds.add(c.getReplyToUserId());
            }
        });
        Map<Long, UserBriefVO> userMap = postService.briefMap(userIds);

        Set<Long> commentIds = new HashSet<>(rootIds);
        allReplies.forEach(c -> commentIds.add(c.getId()));
        Set<Long> likedIds = likedCommentIds(me, commentIds);

        Map<Long, List<Comment>> replyGroup = allReplies.stream()
                .collect(Collectors.groupingBy(c -> c.getRootId() == null ? 0L : c.getRootId()));

        List<CommentVO> vos = new ArrayList<>(roots.size());
        for (Comment root : roots) {
            List<Comment> replies = replyGroup.getOrDefault(root.getId(), Collections.emptyList());
            CommentVO vo = toCommentVO(root, me, post.getUserId(), userMap, likedIds);
            vo.setReplyCount(replies.size());
            List<CommentVO> preview = replies.stream().limit(REPLY_PREVIEW)
                    .map(r -> toCommentVO(r, me, post.getUserId(), userMap, likedIds))
                    .toList();
            vo.setReplies(new ArrayList<>(preview));
            vos.add(vo);
        }
        return PageResult.of(page.getTotal(), pageNo, size, vos);
    }

    /** 某条根评论下的全部回复 */
    public List<CommentVO> listReplies(Long rootId) {
        Long me = UserContext.userIdOrNull();
        Comment root = commentMapper.selectById(rootId);
        if (root == null) {
            throw new BizException(ResultCode.COMMENT_NOT_FOUND);
        }
        Post post = postMapper.selectById(root.getPostId());
        List<Comment> replies = commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                .eq(Comment::getRootId, rootId)
                .eq(Comment::getStatus, 1)
                .orderByAsc(Comment::getId));

        Set<Long> userIds = new HashSet<>();
        replies.forEach(c -> {
            userIds.add(c.getUserId());
            if (c.getReplyToUserId() != null && c.getReplyToUserId() > 0) {
                userIds.add(c.getReplyToUserId());
            }
        });
        Map<Long, UserBriefVO> userMap = postService.briefMap(userIds);
        Set<Long> likedIds = likedCommentIds(me, replies.stream().map(Comment::getId).collect(Collectors.toSet()));
        Long postOwner = post == null ? 0L : post.getUserId();
        return replies.stream().map(c -> toCommentVO(c, me, postOwner, userMap, likedIds)).toList();
    }

    /** 删除评论：评论作者或动态作者均可删除 */
    @Transactional
    public void deleteComment(Long commentId) {
        Long me = UserContext.requireUserId();
        Comment comment = commentMapper.selectById(commentId);
        if (comment == null) {
            throw new BizException(ResultCode.COMMENT_NOT_FOUND);
        }
        Post post = postMapper.selectById(comment.getPostId());
        boolean isCommentOwner = me.equals(comment.getUserId());
        boolean isPostOwner = post != null && me.equals(post.getUserId());
        if (!isCommentOwner && !isPostOwner) {
            throw new BizException(ResultCode.FORBIDDEN, "只能删除自己的评论或自己动态下的评论");
        }
        commentMapper.update(null, Wrappers.<Comment>lambdaUpdate()
                .eq(Comment::getId, commentId)
                .set(Comment::getStatus, 2));
        postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                .eq(Post::getId, comment.getPostId())
                .setSql("comment_count = GREATEST(comment_count - 1, 0)"));
    }

    /* ================================================================== */
    /* 内部工具                                                            */
    /* ================================================================== */

    /** 更新目标对象的计数，返回更新后的值；评论计数落在 t_comment，其余落在各自表 */
    private int incrCount(int targetType, Long targetId, int delta) {
        cacheService.increment(String.format(COUNT_KEY, targetType, targetId), delta);
        String expr = delta >= 0
                ? "like_count = like_count + " + delta
                : "like_count = GREATEST(like_count - " + (-delta) + ", 0)";
        if (targetType == TARGET_POST) {
            postMapper.update(null, Wrappers.<Post>lambdaUpdate().eq(Post::getId, targetId).setSql(expr));
            Post post = postMapper.selectById(targetId);
            return post == null ? 0 : post.getLikeCount();
        }
        if (targetType == TARGET_COMMENT) {
            commentMapper.update(null, Wrappers.<Comment>lambdaUpdate().eq(Comment::getId, targetId).setSql(expr));
            Comment c = commentMapper.selectById(targetId);
            return c == null ? 0 : c.getLikeCount();
        }
        if (targetType == TARGET_ITEM) {
            // 商品没有 like_count 字段，语义映射到 want_count（想要数）
            String wantExpr = delta >= 0
                    ? "want_count = want_count + " + delta
                    : "want_count = GREATEST(want_count - " + (-delta) + ", 0)";
            itemMapper.update(null, Wrappers.<Item>lambdaUpdate().eq(Item::getId, targetId).setSql(wantExpr));
            Item item = itemMapper.selectById(targetId);
            return item == null ? 0 : item.getWantCount();
        }
        return 0;
    }

    private int currentCount(int targetType, Long targetId) {
        if (targetType == TARGET_POST) {
            Post post = postMapper.selectById(targetId);
            return post == null ? 0 : post.getLikeCount();
        }
        if (targetType == TARGET_COMMENT) {
            Comment c = commentMapper.selectById(targetId);
            return c == null ? 0 : c.getLikeCount();
        }
        if (targetType == TARGET_ITEM) {
            Item item = itemMapper.selectById(targetId);
            return item == null ? 0 : item.getWantCount();
        }
        return 0;
    }

    /**
     * 计数校准：以 t_like 为真值重算最近活跃动态的点赞数。
     * <p>正常情况下不会产生偏差（计数用的是原子 SQL），此任务用于兜底
     * 极端场景（手工改库、历史数据迁移、异常中断）。</p>
     */
    @Scheduled(fixedDelay = 600_000L, initialDelay = 600_000L)
    public void reconcileLikeCount() {
        try {
            List<Post> posts = postMapper.selectList(Wrappers.<Post>lambdaQuery()
                    .orderByDesc(Post::getId)
                    .last("limit 200"));
            int fixed = 0;
            for (Post post : posts) {
                Long real = likeMapper.selectCount(Wrappers.<Like>lambdaQuery()
                        .eq(Like::getTargetType, TARGET_POST)
                        .eq(Like::getTargetId, post.getId()));
                int realCount = real == null ? 0 : real.intValue();
                if (realCount != post.getLikeCount()) {
                    postMapper.update(null, Wrappers.<Post>lambdaUpdate()
                            .eq(Post::getId, post.getId())
                            .set(Post::getLikeCount, realCount));
                    cacheService.set(String.format(COUNT_KEY, TARGET_POST, post.getId()),
                            String.valueOf(realCount), Duration.ofHours(1));
                    fixed++;
                }
            }
            if (fixed > 0) {
                log.info("点赞计数校准完成，修正 {} 条", fixed);
            }
        } catch (Exception e) {
            log.warn("点赞计数校准失败：{}", e.getMessage());
        }
    }

    private Set<Long> likedCommentIds(Long userId, Set<Long> commentIds) {
        if (userId == null || commentIds.isEmpty()) {
            return Collections.emptySet();
        }
        return likeMapper.selectList(Wrappers.<Like>lambdaQuery()
                        .eq(Like::getUserId, userId)
                        .eq(Like::getTargetType, TARGET_COMMENT)
                        .in(Like::getTargetId, commentIds))
                .stream().map(Like::getTargetId).collect(Collectors.toSet());
    }

    private CommentVO toCommentVO(Comment comment, Long me, Long postOwnerId,
                                  Map<Long, UserBriefVO> userMap, Set<Long> likedIds) {
        CommentVO vo = new CommentVO();
        vo.setId(comment.getId());
        vo.setPostId(comment.getPostId());
        vo.setParentId(comment.getParentId());
        vo.setRootId(comment.getRootId());
        vo.setContent(comment.getContent());
        vo.setLikeCount(comment.getLikeCount());
        vo.setStatus(comment.getStatus());
        vo.setCreatedAt(comment.getCreatedAt());
        vo.setMine(me != null && me.equals(comment.getUserId()));
        vo.setLiked(likedIds.contains(comment.getId()));
        vo.setPostOwner(postOwnerId != null && postOwnerId.equals(comment.getUserId()));

        UserBriefVO author = userMap.get(comment.getUserId());
        if (author == null) {
            author = new UserBriefVO();
            author.setId(comment.getUserId());
            author.setNickname("用户" + comment.getUserId());
        }
        vo.setAuthor(author);

        if (comment.getReplyToUserId() != null && comment.getReplyToUserId() > 0) {
            UserBriefVO replyTo = userMap.get(comment.getReplyToUserId());
            if (replyTo != null) {
                vo.setReplyToNickname(replyTo.getNickname());
            }
        }
        return vo;
    }

    /** 供其他模块使用：批量查询当前用户对一批评论的点赞状态 */
    public Map<Long, Boolean> likedMap(Long userId, List<Long> commentIds) {
        Map<Long, Boolean> map = new HashMap<>();
        if (userId == null) {
            return map;
        }
        Set<Long> liked = likedCommentIds(userId, new HashSet<>(commentIds));
        commentIds.forEach(id -> map.put(id, liked.contains(id)));
        return map;
    }
}
