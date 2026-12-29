package com.campus.market.common;

import lombok.Getter;

/**
 * 业务响应码。
 * <p>编码规则：1xxxx 通用；2xxxx 账号与认证；3xxxx 内容与互动；4xxxx 交易；5xxxx 社交与消息；6xxxx 治理。</p>
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "操作成功"),

    /* ---------- 通用 ---------- */
    PARAM_ERROR(10001, "参数不合法"),
    UNAUTHORIZED(10002, "请先登录"),
    FORBIDDEN(10003, "没有操作权限"),
    NOT_FOUND(10004, "对象不存在"),
    SYSTEM_ERROR(10005, "系统繁忙，请稍后再试"),
    TOO_MANY_REQUESTS(10006, "操作过于频繁，请稍后再试"),
    FILE_TYPE_NOT_ALLOWED(10007, "文件类型不支持"),
    FILE_TOO_LARGE(10008, "文件超出大小限制"),

    /* ---------- 账号与认证 ---------- */
    PHONE_EXISTS(20001, "该手机号已注册"),
    NICKNAME_EXISTS(20002, "该昵称已被占用"),
    STUDENT_NO_EXISTS(20003, "该学号已被认证"),
    LOGIN_FAILED(20004, "账号或密码错误"),
    ACCOUNT_DISABLED(20005, "账号已被封禁"),
    ACCOUNT_MUTED(20006, "账号处于禁言状态"),
    NOT_VERIFIED(20007, "请先完成学号认证"),
    VERIFY_PENDING(20008, "认证正在审核中"),
    OLD_PASSWORD_WRONG(20009, "原密码不正确"),

    /* ---------- 内容与互动 ---------- */
    POST_NOT_FOUND(30001, "动态不存在或已删除"),
    NOT_POST_OWNER(30002, "只能操作自己发布的内容"),
    CONTENT_REJECTED(30003, "内容包含违规信息，发布失败"),
    CONTENT_PENDING(30004, "内容已提交审核，通过后可见"),
    ALREADY_LIKED(30005, "已经点过赞了"),
    PUBLISH_TOO_FREQUENT(30006, "发布过于频繁，请稍后再试"),
    COMMENT_NOT_FOUND(30007, "评论不存在"),

    /* ---------- 交易 ---------- */
    ITEM_NOT_FOUND(40001, "商品不存在或已下架"),
    ITEM_NOT_ON_SALE(40002, "商品已售出或已被预订"),
    CANNOT_BUY_OWN_ITEM(40003, "不能购买自己发布的商品"),
    ORDER_NOT_FOUND(40004, "订单不存在"),
    ORDER_STATUS_ILLEGAL(40005, "订单当前状态不允许该操作"),
    VERIFY_CODE_WRONG(40006, "核销码不正确"),
    ALREADY_REVIEWED(40007, "该订单已评价过"),
    ITEM_REJECTED(40008, "商品信息包含违规内容"),
    ITEM_NOT_OWNER(40009, "只能操作自己发布的商品"),
    NOT_ORDER_PARTICIPANT(40010, "你不是该订单的参与方"),
    ORDER_EXPIRED(40011, "订单已超时关闭"),

    /* ---------- 社交与消息 ---------- */
    ALREADY_FRIEND(50001, "你们已经是好友了"),
    FRIEND_REQUEST_EXISTS(50002, "已发送过好友申请"),
    NOT_FRIEND(50003, "对方不是你的好友，无法私信"),
    USER_BLOCKED(50004, "对方已将你拉黑"),
    CANNOT_ADD_SELF(50005, "不能添加自己为好友"),
    MESSAGE_DUPLICATE(50006, "消息重复"),
    FRIEND_REQUEST_NOT_FOUND(50007, "好友申请不存在或已处理"),
    BLOCKED_EACH_OTHER(50008, "你们之间存在拉黑关系，无法进行该操作"),

    /* ---------- 治理 ---------- */
    REPORT_EXISTS(60001, "你已经举报过了"),
    NO_ADMIN_ROLE(60002, "需要管理员权限"),
    WORD_EXISTS(60003, "该词条已存在");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
