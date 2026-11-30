package com.example.scriptbooking.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 回跳地址白名单：只放行站内绝对路径，其他一律返回 null。
 * 这几条用例的动机都来自同一个攻击面——next 参数由攻击者控制。
 */
class WebUtilTest {

    private static final String CTX = "/script-booking-system";

    @Test
    void keepsLocalPath() {
        assertEquals("/bookings/create", WebUtil.safeNext("/bookings/create", CTX));
        assertEquals("/", WebUtil.safeNext("/", CTX));
        assertEquals("/admin/sessions?page=2", WebUtil.safeNext("/admin/sessions?page=2", CTX));
    }

    @Test
    void stripsContextPathSoItIsNotDoubled() {
        assertEquals("/bookings/create",
                WebUtil.safeNext("/script-booking-system/bookings/create", CTX));
    }

    @Test
    void rejectsOpenRedirectTargets() {
        assertNull(WebUtil.safeNext("//evil.example/login", CTX));
        assertNull(WebUtil.safeNext("https://evil.example/", CTX));
        assertNull(WebUtil.safeNext("javascript:alert(1)", CTX));
    }

    @Test
    void rejectsHeaderInjectionAndBackslash() {
        assertNull(WebUtil.safeNext("/ok\r\nSet-Cookie: a=b", CTX));
        assertNull(WebUtil.safeNext("/ok\nLocation: //evil.example", CTX));
        assertNull(WebUtil.safeNext("\\evil", CTX));
    }

    @Test
    void rejectsBlankAndOverlong() {
        assertNull(WebUtil.safeNext(null, CTX));
        assertNull(WebUtil.safeNext("   ", CTX));
        StringBuilder longPath = new StringBuilder("/");
        for (int i = 0; i < 600; i++) longPath.append('a');
        assertNull(WebUtil.safeNext(longPath.toString(), CTX));
    }
}
