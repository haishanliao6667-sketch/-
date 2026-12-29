package com.campus.market.util;

/**
 * 敏感信息脱敏工具。
 * <p>手机号、学号等字段在展示时必须脱敏，避免个人信息泄露。</p>
 */
public final class MaskUtil {

    private MaskUtil() {
    }

    /** 138****8888 */
    public static String phone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /** 1624****23 */
    public static String studentNo(String no) {
        if (no == null || no.length() < 6) {
            return no;
        }
        return no.substring(0, 4) + "****" + no.substring(no.length() - 2);
    }

    /** 邮箱：a***@nuaa.edu.cn */
    public static String email(String email) {
        if (email == null || !email.contains("@")) {
            return email;
        }
        int at = email.indexOf('@');
        String name = email.substring(0, at);
        if (name.length() <= 1) {
            return email;
        }
        return name.charAt(0) + "***" + email.substring(at);
    }

    /** 姓名：张*、李** */
    public static String realName(String name) {
        if (name == null || name.isEmpty()) {
            return name;
        }
        return name.charAt(0) + "*".repeat(Math.max(1, name.length() - 1));
    }

    /** 卡号等长数字：保留首尾各 4 位 */
    public static String cardNo(String no) {
        if (no == null || no.length() < 10) {
            return no;
        }
        return no.substring(0, 4) + "**********" + no.substring(no.length() - 4);
    }
}
