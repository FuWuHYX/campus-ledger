package com.fuwuhyx.campusledger.util;

import android.text.TextUtils;

/** 手机号校验：11 位、1 开头、第二位 3-9，符合中国大陆手机号真实号段。 */
public final class PhoneUtil {

    private static final String PHONE_REGEX = "1[3-9]\\d{9}";

    private PhoneUtil() {
    }

    /** 选填：空值返回 true；非空则必须是合法手机号 */
    public static boolean isValidOptional(String phone) {
        return TextUtils.isEmpty(phone) || isValid(phone);
    }

    /** 严格校验：必须为合法 11 位手机号 */
    public static boolean isValid(String phone) {
        return phone != null && phone.matches(PHONE_REGEX);
    }
}
