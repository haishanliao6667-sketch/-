package com.campus.market.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.dto.MessageSendRequest;
import com.campus.market.entity.Conversation;
import com.campus.market.entity.Message;
import com.campus.market.entity.User;
import com.campus.market.mapper.ConversationMapper;
import com.campus.market.mapper.MessageMapper;
import com.campus.market.mapper.UserMapper;
import com.campus.market.service.moderation.ModerationService;
import com.campus.market.vo.ConversationVO;
import com.campus.market.vo.MessagePageVO;
import com.campus.market.vo.MessageVO;
import com.campus.market.vo.UserBriefVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 私信：会话、三态消息、离线补齐、未读计数。
 *
 * <h3>为什么 seq 要用会话行锁来分配</h3>
 * <p>客户端要靠 {@code seq} 排序与断线补齐，所以同一会话内必须严格单调、不能重号。
 * 做法是先把 {@code t_conversation} 那一行 {@code SELECT ... FOR UPDATE} 锁住，
 * 再取 {@code max(seq)+1}。同一会话的并发发送因此被串行化，
 * 不同会话之间互不影响；比「用 Redis 计数器」更省事，也不怕缓存重启丢号。</p>
 *
 * <h3>消息三态</h3>
 * <pre>
 *   0 发送中 —— 只在客户端本地存在（乐观 UI），服务端不落这种状态
 *   1 已送达 —— 服务端已持久化，即本类写入时的状态
 *   2 已读   —— 接收方调用「标记已读」后回写
 * </pre>
 * <p>接入 WebSocket 后，「已送达」可以在推送成功时再置位；当前实现以「落库成功」
 * 作为送达标准，先保证不丢、不重、不乱序这三件事。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    /* 内容类型 */
    public static final int CONTENT_TEXT = 1;
    public static final int CONTENT_IMAGE = 2;
    public static final int CONTENT_ITEM_CARD = 3;

    /* 消息状态 */
    public static final int MSG_DELIVERING = 0;
    public static final int MSG_DELIVERED = 1;
    public static final int MSG_READ = 2;
    public static final int MSG_FAILED = 3;

    private static final int MAX_CONTENT_LENGTH = 2000;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int PREVIEW_LENGTH = 120;

    private final ConversationMapper conversationMapper;
    private final MessageMapper messageMapper;
    private final UserMapper userMapper;
    private final FriendService friendService;
    private final ModerationService moderationService;

    /* ================================================================== */
    /* 发送                                                               */
    /* ================================================================== */

    @Transactional
    public MessageVO send(MessageSendRequest req) {
        Long me = UserContext.requireUserId();
        assertSenderAvailable(userMapper.selectById(me));

        Long to = req.getToUserId();
        if (to == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择接收人");
        }
        if (to.equals(me)) {
            throw new BizException(ResultCode.PARAM_ERROR, "不能给自己发私信");
        }
        User receiver = userMapper.selectById(to);
        if (receiver == null) {
            throw new BizException(ResultCode.NOT_FOUND, "该用户不存在");
        }
        if (receiver.getStatus() != null && receiver.getStatus() == 2) {
            throw new BizException(ResultCode.FORBIDDEN, "对方账号已被封禁，无法接收私信");
        }

        // 拉黑：对方拉黑我 → 我被挡；我拉黑对方 → 客户端不该发，也挡住
        if (friendService.isBlocked(to, me)) {
            throw new BizException(ResultCode.USER_BLOCKED);
        }
        if (friendService.isBlocked(me, to)) {
            throw new BizException(ResultCode.BLOCKED_EACH_OTHER);
        }
        // 准入：仅好友可发起；非好友需要对方打开「允许陌生人私信」
        boolean friend = friendService.isFriend(me, to);
        if (!friend && (receiver.getAllowStrangerMsg() == null || receiver.getAllowStrangerMsg() == 0)) {
            throw new BizException(ResultCode.NOT_FRIEND);
        }

        int contentType = req.getContentType() == null ? CONTENT_TEXT : req.getContentType();
        if (contentType < CONTENT_TEXT || contentType > CONTENT_ITEM_CARD) {
            throw new BizException(ResultCode.PARAM_ERROR, "消息类型不支持");
        }
        String content = req.getContent() == null ? "" : req.getContent().trim();
        if (content.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "消息内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BizException(ResultCode.PARAM_ERROR, "消息不能超过 " + MAX_CONTENT_LENGTH + " 字");
        }
        // 私信同样过机审（M6-10）
        if (contentType == CONTENT_TEXT) {
            ModerationService.ModerationResult audit = moderationService.check(content);
            if (!audit.isWritable()) {
                throw new BizException(ResultCode.CONTENT_REJECTED, audit.getMessage());
            }
        }

        String clientMsgId = StringUtils.hasText(req.getClientMsgId())
                ? req.getClientMsgId().trim() : UUID.randomUUID().toString();

        // 幂等：同一个 clientMsgId 重发，直接返回已经存下的那条
        Message duplicated = messageMapper.selectOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getFromUserId, me)
                .eq(Message::getClientMsgId, clientMsgId)
                .last("limit 1"));
        if (duplicated != null) {
            log.info("私信重复提交，返回已存在的消息 {}（clientMsgId={}）", duplicated.getId(), clientMsgId);
            return toVO(duplicated, me);
        }

        Conversation conversation = lockConversation(me, to);
        Long seq = nextSeq(conversation.getId());

        Message message = new Message();
        message.setConversationId(conversation.getId());
        message.setSeq(seq);
        message.setFromUserId(me);
        message.setToUserId(to);
        message.setClientMsgId(clientMsgId);
        message.setContentType(contentType);
        message.setContent(content);
        message.setStatus(MSG_DELIVERED);
        messageMapper.insert(message);

        touchConversation(conversation, me, message, preview(contentType, content));

        log.info("用户 {} → {} 发送私信 seq={} type={}", me, to, seq, contentType);
        return toVO(message, me);
    }

    /* ================================================================== */
    /* 会话列表                                                           */
    /* ================================================================== */

    public List<ConversationVO> conversations() {
        Long me = UserContext.requireUserId();
        List<Conversation> list = conversationMapper.selectList(Wrappers.<Conversation>lambdaQuery()
                .and(w -> w.eq(Conversation::getUserA, me).or().eq(Conversation::getUserB, me))
                .orderByDesc(Conversation::getLastMsgTime)
                .orderByDesc(Conversation::getId));
        if (list.isEmpty()) {
            return new ArrayList<>();
        }
        List<Conversation> visible = list.stream()
                .filter(c -> c.getLastMsgId() != null && c.getLastMsgId() > 0)
                .filter(c -> !isDeletedBy(c, me))
                .collect(Collectors.toList());
        if (visible.isEmpty()) {
            return new ArrayList<>();
        }

        List<Long> peerIds = visible.stream()
                .map(c -> peerId(c, me))
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, User> userMap = userMapper.selectBatchIds(peerIds).stream()
                .collect(Collectors.toMap(User::getId, u -> u));

        List<ConversationVO> result = new ArrayList<>(visible.size());
        for (Conversation c : visible) {
            ConversationVO vo = new ConversationVO();
            vo.setId(c.getId());
            vo.setPeer(UserBriefVO.of(userMap.get(peerId(c, me))));
            vo.setLastMsgId(c.getLastMsgId());
            vo.setLastMsgText(c.getLastMsgText());
            vo.setLastMsgTime(c.getLastMsgTime());
            vo.setUnread(unreadOf(c, me));
            vo.setDeleted(Boolean.FALSE);
            result.add(vo);
        }
        return result;
    }

    /* ================================================================== */
    /* 消息拉取（离线补齐）                                                */
    /* ================================================================== */

    /**
     * 按 seq 往后拉消息。
     *
     * @param afterSeq 只取 seq 大于它的消息；不传则从头取（客户端首次打开会话）
     */
    public MessagePageVO messages(Long conversationId, Long afterSeq, long size) {
        Long me = UserContext.requireUserId();
        requireMember(conversationId, me);
        int safeSize = (int) Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        LambdaQueryWrapper<Message> wrapper = Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId);
        if (afterSeq != null && afterSeq > 0) {
            wrapper.gt(Message::getSeq, afterSeq);
        }
        wrapper.orderByAsc(Message::getSeq).last("limit " + safeSize);

        List<MessageVO> records = messageMapper.selectList(wrapper).stream()
                .map(m -> toVO(m, me))
                .collect(Collectors.toList());
        return MessagePageVO.of(records, safeSize);
    }

    /* ================================================================== */
    /* 已读与未读                                                         */
    /* ================================================================== */

    @Transactional
    public void markRead(Long conversationId, Long lastSeq) {
        Long me = UserContext.requireUserId();
        Conversation conversation = requireMember(conversationId, me);

        LambdaQueryWrapper<Message> condition = Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId)
                .eq(Message::getToUserId, me)
                .lt(Message::getStatus, MSG_READ);
        if (lastSeq != null && lastSeq > 0) {
            condition.le(Message::getSeq, lastSeq);
        }

        List<Message> unread = messageMapper.selectList(condition);
        if (!unread.isEmpty()) {
            List<Long> ids = unread.stream().map(Message::getId).collect(Collectors.toList());
            messageMapper.update(null, Wrappers.<Message>lambdaUpdate()
                    .in(Message::getId, ids)
                    .set(Message::getStatus, MSG_READ)
                    .set(Message::getReadAt, LocalDateTime.now()));
        }

        boolean meIsA = me.equals(conversation.getUserA());
        conversationMapper.update(null, Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getId, conversationId)
                .setSql(meIsA ? "a_unread = 0" : "b_unread = 0"));

        log.debug("用户 {} 已读会话 {} 的 {} 条消息", me, conversationId, unread.size());
    }

    /** 全部会话的未读总数，给底部导航红点用 */
    public long unreadTotal() {
        Long me = UserContext.requireUserId();
        List<Conversation> list = conversationMapper.selectList(Wrappers.<Conversation>lambdaQuery()
                .and(w -> w.eq(Conversation::getUserA, me).or().eq(Conversation::getUserB, me)));
        long sum = 0;
        for (Conversation c : list) {
            if (isDeletedBy(c, me)) {
                continue;
            }
            sum += unreadOf(c, me);
        }
        return sum;
    }

    /* ================================================================== */
    /* 删除会话                                                           */
    /* ================================================================== */

    /** 只删自己那一侧，对方不受影响；对方再发消息时会话重新出现 */
    @Transactional
    public void deleteConversation(Long conversationId) {
        Long me = UserContext.requireUserId();
        Conversation conversation = requireMember(conversationId, me);
        boolean meIsA = me.equals(conversation.getUserA());
        conversationMapper.update(null, Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getId, conversationId)
                .setSql(meIsA ? "a_deleted = 1" : "b_deleted = 1")
                .setSql(meIsA ? "a_unread = 0" : "b_unread = 0"));
        log.info("用户 {} 删除会话 {}", me, conversationId);
    }

    /* ================================================================== */
    /* 内部方法                                                           */
    /* ================================================================== */

    private void assertSenderAvailable(User sender) {
        if (sender == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        if (sender.getStatus() != null && sender.getStatus() == 2) {
            throw new BizException(ResultCode.ACCOUNT_DISABLED);
        }
        if (sender.getStatus() != null && sender.getStatus() == 1) {
            if (sender.getBanUntil() == null || sender.getBanUntil().isAfter(LocalDateTime.now())) {
                throw new BizException(ResultCode.ACCOUNT_MUTED);
            }
        }
    }

    /**
     * 取得会话并加行锁；不存在则先建。
     * <p>{@code user_a} 存较小 ID、{@code user_b} 存较大 ID，
     * 这样同一对用户只有一条会话记录，唯一键 uk_conv 才能真正生效。</p>
     */
    private Conversation lockConversation(Long me, Long to) {
        Long a = Math.min(me, to);
        Long b = Math.max(me, to);
        Conversation conversation = conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserA, a)
                .eq(Conversation::getUserB, b)
                .last("limit 1"));
        if (conversation == null) {
            Conversation created = new Conversation();
            created.setUserA(a);
            created.setUserB(b);
            created.setLastMsgId(0L);
            created.setAUnread(0);
            created.setBUnread(0);
            created.setADeleted(0);
            created.setBDeleted(0);
            try {
                conversationMapper.insert(created);
                conversation = created;
            } catch (DuplicateKeyException e) {
                // 并发建会话，别人先插了，重新读
                conversation = conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                        .eq(Conversation::getUserA, a)
                        .eq(Conversation::getUserB, b)
                        .last("limit 1"));
            }
        }
        if (conversation == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR);
        }
        // 行锁：同一会话的 seq 分配串行化
        return conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getId, conversation.getId())
                .last("for update"));
    }

    private Long nextSeq(Long conversationId) {
        Message last = messageMapper.selectOne(Wrappers.<Message>lambdaQuery()
                .eq(Message::getConversationId, conversationId)
                .orderByDesc(Message::getSeq)
                .last("limit 1"));
        return last == null || last.getSeq() == null ? 1L : last.getSeq() + 1;
    }

    private void touchConversation(Conversation conversation, Long senderId, Message message, String preview) {
        boolean senderIsA = senderId.equals(conversation.getUserA());
        var update = Wrappers.<Conversation>lambdaUpdate()
                .eq(Conversation::getId, conversation.getId())
                .set(Conversation::getLastMsgId, message.getId())
                .set(Conversation::getLastMsgText, truncate(preview))
                .set(Conversation::getLastMsgTime,
                        message.getCreatedAt() == null ? LocalDateTime.now() : message.getCreatedAt());
        if (senderIsA) {
            // 接收方是 B：B 的未读 +1，并把 B 删掉的会话重新激活
            update.setSql("b_unread = b_unread + 1").set(Conversation::getBDeleted, 0);
        } else {
            update.setSql("a_unread = a_unread + 1").set(Conversation::getADeleted, 0);
        }
        conversationMapper.update(null, update);
    }

    private Conversation requireMember(Long conversationId, Long me) {
        Conversation conversation = conversationMapper.selectById(conversationId);
        if (conversation == null) {
            throw new BizException(ResultCode.NOT_FOUND, "会话不存在");
        }
        if (!me.equals(conversation.getUserA()) && !me.equals(conversation.getUserB())) {
            throw new BizException(ResultCode.FORBIDDEN, "你不在该会话中");
        }
        return conversation;
    }

    private Long peerId(Conversation conversation, Long me) {
        return me.equals(conversation.getUserA()) ? conversation.getUserB() : conversation.getUserA();
    }

    private boolean isDeletedBy(Conversation conversation, Long me) {
        Integer flag = me.equals(conversation.getUserA())
                ? conversation.getADeleted() : conversation.getBDeleted();
        return flag != null && flag == 1;
    }

    private int unreadOf(Conversation conversation, Long me) {
        Integer value = me.equals(conversation.getUserA())
                ? conversation.getAUnread() : conversation.getBUnread();
        return value == null ? 0 : value;
    }

    private String preview(int contentType, String content) {
        return switch (contentType) {
            case CONTENT_IMAGE -> "[图片]";
            case CONTENT_ITEM_CARD -> "[商品卡片]";
            default -> content;
        };
    }

    private String truncate(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= PREVIEW_LENGTH ? text : text.substring(0, PREVIEW_LENGTH) + "…";
    }

    private MessageVO toVO(Message message, Long me) {
        MessageVO vo = new MessageVO();
        vo.setId(message.getId());
        vo.setConversationId(message.getConversationId());
        vo.setSeq(message.getSeq());
        vo.setFromUserId(message.getFromUserId());
        vo.setToUserId(message.getToUserId());
        vo.setContentType(message.getContentType());
        vo.setContent(message.getContent());
        vo.setStatus(message.getStatus());
        vo.setStatusText(MessageVO.statusText(message.getStatus()));
        vo.setReadAt(message.getReadAt());
        vo.setCreatedAt(message.getCreatedAt());
        vo.setMine(Objects.equals(me, message.getFromUserId()));
        vo.setClientMsgId(message.getClientMsgId());
        return vo;
    }

    /** 供测试或其他模块判断两人之间是否已有会话 */
    public List<MessageVO> conversationWith(Long otherId) {
        Long me = UserContext.requireUserId();
        Conversation conversation = conversationMapper.selectOne(Wrappers.<Conversation>lambdaQuery()
                .eq(Conversation::getUserA, Math.min(me, otherId))
                .eq(Conversation::getUserB, Math.max(me, otherId))
                .last("limit 1"));
        if (conversation == null) {
            return Collections.emptyList();
        }
        return messages(conversation.getId(), 0L, MAX_PAGE_SIZE).getRecords();
    }
}
