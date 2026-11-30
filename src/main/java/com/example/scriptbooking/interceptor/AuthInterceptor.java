package com.example.scriptbooking.interceptor;

import com.example.scriptbooking.model.User;
import com.example.scriptbooking.util.WebUtil;
import com.opensymphony.xwork2.ActionInvocation;
import com.opensymphony.xwork2.interceptor.AbstractInterceptor;
import org.apache.struts2.ServletActionContext;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 登录校验、角色校验与 CSRF 校验的 Struts 拦截器。
 * 取代原先写在 SecurityFilter 里的认证逻辑，请求是否放行由 struts.xml 的拦截器栈决定。
 */
public class AuthInterceptor extends AbstractInterceptor {
    private static final long serialVersionUID = 1L;

    /** 允许访问的角色，逗号分隔；为空表示不限制登录状态。 */
    private String roles;

    @Override
    public String intercept(ActionInvocation invocation) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        HttpSession session = request.getSession();

        if ("POST".equalsIgnoreCase(request.getMethod())
                && !constantTimeEquals((String) session.getAttribute("csrfToken"), request.getParameter("csrfToken"))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return "forbidden";
        }

        if (roles == null || roles.trim().isEmpty()) {
            return invocation.invoke();
        }

        User user = WebUtil.currentUser(request);
        if (user == null) {
            rememberTarget(request, session);
            return "login";
        }
        for (String role : roles.split(",")) {
            if (user.hasRole(role.trim())) {
                return invocation.invoke();
            }
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return "forbidden";
    }

    private boolean constantTimeEquals(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 记住被拦下的目标地址，登录成功后原路返回。
     * 放在 session 而不是 URL 参数里：登录页是 GET /login，表单 POST 回 /login，
     * 夹带查询参数要在 JSP 里多维护一个隐藏域，session 属性天然跨这两步。
     */
    private void rememberTarget(HttpServletRequest request, HttpSession session) {
        String contextPath = request.getContextPath();
        String target = request.getRequestURI();
        if (!contextPath.isEmpty() && target.startsWith(contextPath)) {
            target = target.substring(contextPath.length());
        }
        String query = request.getQueryString();
        if (query != null && !query.isEmpty()) target = target + "?" + query;
        if (WebUtil.safeNext(target, contextPath) != null) {
            session.setAttribute("loginNext", target);
        }
    }

    public String getRoles() {
        return roles;
    }

    public void setRoles(String roles) {
        this.roles = roles;
    }
}
