package com.example.scriptbooking.service;

import com.example.scriptbooking.dao.OperationLogDao;
import com.example.scriptbooking.dao.UserDao;
import com.example.scriptbooking.exception.BusinessException;
import com.example.scriptbooking.model.User;
import com.example.scriptbooking.util.LoginThrottle;
import com.example.scriptbooking.util.Validators;
import org.mindrot.jbcrypt.BCrypt;

import java.util.Collections;
import java.util.LinkedHashSet;

public class AuthService {
    private final UserDao userDao = new UserDao();
    private final OperationLogDao logDao = new OperationLogDao();

    /**
     * 校验账号口令。失败路径先过限流，再比对 BCrypt——BCrypt 每次要几十毫秒，
     * 不限流的话攻击者可以用错误口令把 CPU 打满。
     *
     * @param ip 来源 IP，用于按「账号 + IP」计数；取不到时传空串
     */
    public User authenticate(String username, String password, String ip) {
        String account = Validators.required(username, "账号", 50);
        String secret = Validators.required(password, "密码", 200);
        LoginThrottle.check(account, ip);

        User user = userDao.findByUsername(account).orElse(null);
        if (user == null || !BCrypt.checkpw(secret, user.getPasswordHash())) {
            LoginThrottle.onFailure(account, ip);
            // 只在“这次失败刚好触发锁定”时写一条审计，避免攻击者用大量错误口令放大数据库写入
            if (LoginThrottle.isLocked(account, ip)) auditLocked(account, ip);
            throw new BusinessException("账号或密码错误");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            // 禁用不是攻击信号：不计失败，避免管理员停用账号时顺带把玩家锁死
            throw new BusinessException("账号已被禁用");
        }
        LoginThrottle.onSuccess(account, ip);
        return user;
    }

    /**
     * 注册新玩家账号：校验格式与唯一性后写入 sys_user 并授予 PLAYER 角色。
     * 手机号要求 11 位；用户名、手机号的唯一性还会由数据库唯一索引兜底，防止并发重复注册。
     */
    public User register(String username, String phone, String password, String confirmPassword) {
        String account = Validators.username(username);
        String mobile = Validators.mobile(phone);
        String secret = Validators.password(password);
        Validators.samePassword(secret, confirmPassword);

        if (userDao.findByUsername(account).isPresent()) {
            throw new BusinessException("该用户名已被注册");
        }
        if (userDao.existsByPhone(mobile)) {
            throw new BusinessException("该手机号已被注册");
        }

        User user = new User();
        user.setUsername(account);
        user.setPhone(mobile);
        user.setDisplayName(account);
        user.setStatus("ACTIVE");
        user.setPasswordHash(BCrypt.hashpw(secret, BCrypt.gensalt(10)));
        user.setRoles(new LinkedHashSet<>(Collections.singletonList("PLAYER")));
        user.setId(userDao.insert(user));
        return user;
    }

    private void auditLocked(String account, String ip) {
        try {
            logDao.insert(null, "LOGIN_LOCKED", "USER", null,
                    "账号=" + account + "，连续失败达阈值，锁定 5 分钟", ip);
        } catch (RuntimeException ignored) {
            // 审计写不进去不能反过来影响登录响应
        }
    }
}
