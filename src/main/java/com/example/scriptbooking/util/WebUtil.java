package com.example.scriptbooking.util;

import com.example.scriptbooking.exception.BusinessException;
import com.example.scriptbooking.model.User;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

public final class WebUtil {
    private WebUtil() {
    }

    public static long longParam(HttpServletRequest request, String name) {
        try {
            return Long.parseLong(request.getParameter(name));
        } catch (NumberFormatException e) {
            throw new BusinessException("参数 " + name + " 不正确");
        }
    }

    public static int intParam(HttpServletRequest request, String name) {
        try {
            return Integer.parseInt(request.getParameter(name));
        } catch (NumberFormatException e) {
            throw new BusinessException("参数 " + name + " 不正确");
        }
    }

    public static Integer optionalInt(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        if (value == null || value.trim().isEmpty()) return null;
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            throw new BusinessException("参数 " + name + " 不正确");
        }
    }

    public static int page(HttpServletRequest request) {
        String value = request.getParameter("page");
        if (value == null || value.trim().isEmpty()) return 1;
        try {
            return Math.max(1, Math.min(100000, Integer.parseInt(value)));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    public static LocalDateTime dateTime(HttpServletRequest request, String name) {
        try {
            return LocalDateTime.parse(request.getParameter(name));
        } catch (DateTimeParseException | NullPointerException e) {
            throw new BusinessException("时间参数 " + name + " 不正确");
        }
    }

    public static LocalDate optionalDate(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        if (value == null || value.trim().isEmpty()) return null;
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BusinessException("日期参数 " + name + " 不正确");
        }
    }

    public static User currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : (User) session.getAttribute("currentUser");
    }

    /**
     * 是否已登录。过滤器、拦截器、Action 三处都需要这个判断，
     * 统一放在这里，避免各处自行取 session 后判断属性名写错。
     */
    public static boolean isSignedIn(HttpServletRequest request) {
        return currentUser(request) != null;
    }

    public static void flash(HttpServletRequest request, String type, String message) {
        request.getSession().setAttribute("flashType", type);
        request.getSession().setAttribute("flashMessage", message);
    }

    public static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr();
    }

    /**
     * 登录后回跳地址的白名单校验：只接受本站的绝对路径。
     *
     * <p>回跳参数是攻击者可控的，直接 `sendRedirect` 就是把本站当跳板做开放重定向，
     * 钓鱼页只要发一条 `/login?next=//evil.com` 的链接，用户看到的域名就是本站。
     * 因此只放行以单个 `/` 开头、不含反斜杠与换行的路径，并剥掉上下文前缀
     * （调用方拼跳转地址时会再加一次，留着会变成 `/app/app/bookings`）。
     *
     * @return 可用的站内路径；不合法时返回 null，由调用方回落到角色首页
     */
    public static String safeNext(String raw, String contextPath) {
        if (raw == null) return null;
        String target = raw.trim();
        if (target.isEmpty() || target.length() > 512) return null;
        if (!target.startsWith("/") || target.startsWith("//")) return null;
        if (target.indexOf('\\') >= 0 || target.indexOf('\r') >= 0 || target.indexOf('\n') >= 0) return null;
        if (contextPath != null && !contextPath.isEmpty() && target.startsWith(contextPath + "/")) {
            target = target.substring(contextPath.length());
        }
        return target;
    }
}
