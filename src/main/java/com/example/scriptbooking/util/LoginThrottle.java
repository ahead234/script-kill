package com.example.scriptbooking.util;

import com.example.scriptbooking.exception.BusinessException;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败限流：同一「账号 + 来源 IP」在 10 分钟内连续失败 5 次，锁定 5 分钟。
 *
 * <p>为什么放在内存里而不是库里：这类计数只对本实例的在线攻击有意义，多实例部署时
 * 应按实例各自计数（或后续换 Redis）；把它写进数据库反而会给登录路径增加一次写操作，
 * 攻击者用错误口令就能放大数据库压力，正好帮了倒忙。
 *
 * <p>锁定期间直接抛业务异常，不再去查库、也不再做 BCrypt 校验——BCrypt 是故意慢的，
 * 不限流时攻击者可以用它把 CPU 打满。
 */
public final class LoginThrottle {

    /** 窗口内允许的失败次数，达到即锁定。 */
    static final int MAX_FAILURES = 5;
    /** 计数窗口：10 分钟。 */
    static final long WINDOW_MILLIS = 10 * 60 * 1000L;
    /** 锁定时长：5 分钟。 */
    static final long LOCK_MILLIS = 5 * 60 * 1000L;
    /** 键数量上限，防止攻击者用随机账号把内存撑爆。 */
    private static final int MAX_KEYS = 5000;

    private static final Map<String, Entry> ENTRIES = new ConcurrentHashMap<>();

    private LoginThrottle() {
    }

    /**
     * 登录前调用：处于锁定状态则直接拒绝。
     *
     * @param username 账号（小写归一化后作为键的一部分）
     * @param ip       来源 IP，取不到时传空串
     */
    public static void check(String username, String ip) {
        Entry entry = ENTRIES.get(key(username, ip));
        if (entry == null) return;
        long now = System.currentTimeMillis();
        if (entry.lockedUntil > now) {
            long minutes = Math.max(1, (entry.lockedUntil - now + 59999) / 60000);
            throw new BusinessException("登录失败次数过多，请 " + minutes + " 分钟后再试");
        }
        if (entry.lockedUntil != 0 || now - entry.firstAt > WINDOW_MILLIS) {
            ENTRIES.remove(key(username, ip));
        }
    }

    /** 记一次失败；达到阈值即锁定。 */
    public static void onFailure(String username, String ip) {
        String key = key(username, ip);
        if (ENTRIES.size() > MAX_KEYS) evictExpired();
        Entry entry = ENTRIES.computeIfAbsent(key, k -> new Entry());
        long now = System.currentTimeMillis();
        synchronized (entry) {
            if (entry.lockedUntil > now) return;
            if (entry.count == 0 || now - entry.firstAt > WINDOW_MILLIS) {
                entry.count = 1;
                entry.firstAt = now;
            } else {
                entry.count++;
            }
            entry.lastFailureAt = now;
            if (entry.count >= MAX_FAILURES) {
                entry.lockedUntil = now + LOCK_MILLIS;
            }
        }
    }

    /** 登录成功后清除该账号的失败记录。 */
    public static void onSuccess(String username, String ip) {
        ENTRIES.remove(key(username, ip));
    }

    /** 该账号当前是否处于锁定状态（只读，供健康检查与测试使用）。 */
    public static boolean isLocked(String username, String ip) {
        Entry entry = ENTRIES.get(key(username, ip));
        return entry != null && entry.lockedUntil > System.currentTimeMillis();
    }

    /** 清空全部计数，仅用于单元测试。 */
    static void reset() {
        ENTRIES.clear();
    }

    private static String key(String username, String ip) {
        String account = username == null ? "" : username.trim().toLowerCase();
        String source = ip == null ? "" : ip.trim();
        return account + "@" + source;
    }

    /**
     * 清理过期记录。只在表超过上限时触发，避免每次失败都遍历全表；
     * 清完仍超限就整体丢弃——计数是可重建的，内存不能被它拖垮。
     */
    private static void evictExpired() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Entry>> it = ENTRIES.entrySet().iterator();
        while (it.hasNext()) {
            Entry entry = it.next().getValue();
            if (entry.lockedUntil <= now && now - entry.lastFailureAt > WINDOW_MILLIS) {
                it.remove();
            }
        }
        if (ENTRIES.size() > MAX_KEYS) ENTRIES.clear();
    }

    private static final class Entry {
        private int count;
        private long firstAt;
        private long lastFailureAt;
        private long lockedUntil;
    }
}
