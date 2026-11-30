package com.example.scriptbooking.util;

import com.example.scriptbooking.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录限流的边界：阈值前放行、阈值后锁定、成功清零、按 IP 隔离。
 * 锁定时间用 5 分钟常量，测试里不等待真实时间，只断言状态与提示文案。
 */
class LoginThrottleTest {

    @BeforeEach
    void setUp() {
        LoginThrottle.reset();
    }

    @Test
    void allowsAttemptsBeforeThreshold() {
        for (int i = 1; i < LoginThrottle.MAX_FAILURES; i++) {
            LoginThrottle.onFailure("player", "10.0.0.7");
            LoginThrottle.check("player", "10.0.0.7");
        }
        assertFalse(LoginThrottle.isLocked("player", "10.0.0.7"));
    }

    @Test
    void locksAfterThresholdAndReportsMinutes() {
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            LoginThrottle.onFailure("player", "10.0.0.7");
        }
        assertTrue(LoginThrottle.isLocked("player", "10.0.0.7"));
        BusinessException e = assertThrows(BusinessException.class,
                () -> LoginThrottle.check("player", "10.0.0.7"));
        assertTrue(e.getMessage().contains("分钟"), e.getMessage());
    }

    @Test
    void successClearsFailures() {
        for (int i = 0; i < LoginThrottle.MAX_FAILURES - 1; i++) {
            LoginThrottle.onFailure("player", "10.0.0.7");
        }
        LoginThrottle.onSuccess("player", "10.0.0.7");
        LoginThrottle.onFailure("player", "10.0.0.7");
        assertFalse(LoginThrottle.isLocked("player", "10.0.0.7"));
    }

    @Test
    void thresholdIsPerAccountAndIp() {
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            LoginThrottle.onFailure("player", "10.0.0.7");
        }
        assertTrue(LoginThrottle.isLocked("player", "10.0.0.7"));
        assertFalse(LoginThrottle.isLocked("player", "10.0.0.8"), "换 IP 不应被同一账号的失败拖累");
        assertFalse(LoginThrottle.isLocked("manager", "10.0.0.7"), "别的账号不应被牵连");
    }

    @Test
    void accountIsNormalized() {
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) {
            LoginThrottle.onFailure("  PLAYER ", "10.0.0.7");
        }
        assertTrue(LoginThrottle.isLocked("player", "10.0.0.7"));
    }
}
