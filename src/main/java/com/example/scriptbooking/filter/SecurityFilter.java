package com.example.scriptbooking.filter;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

import com.example.scriptbooking.util.WebUtil;

/**
 * HTTP 层通用处理：请求编码、安全响应头，以及 /uploads 下上传封面的登录保护。
 * 登录校验、角色校验与 CSRF 校验已迁移到 Struts 的 AuthInterceptor。
 */
public class SecurityFilter implements Filter {

    @Override
    public void init(FilterConfig filterConfig) {
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse,
                         FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;
        request.setCharacterEncoding("UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "same-origin");
        response.setHeader("Content-Security-Policy", "default-src 'self'; style-src 'self'; script-src 'self'; img-src 'self' data:; form-action 'self'; frame-ancestors 'none'");

        String path = request.getRequestURI().substring(request.getContextPath().length());
        /*
         * 静态文件不要设置响应字符集：一旦设置了字符集，Tomcat 的 DefaultServlet 会把 text/* 资源
         * 按平台默认编码（GBK）解码后再按 UTF-8 写出，JS/CSS 里的中文会变成乱码。
         * 动态页面（JSP/Servlet）仍需要 UTF-8。
         */
        if (!path.startsWith("/assets/") && !path.startsWith("/uploads/")) {
            response.setCharacterEncoding("UTF-8");
        }

        /*
         * 静态资源给缓存头。首页最重的是 echarts.min.js 与 11 张封面，原来每次刷新都重下，
         * 讲师在教室的弱网里演示时首屏要等好几秒。assets 下的文件名不随内容变化，只给一天，
         * 换图后不至于看到旧图；uploads 下的文件名是随机生成的，内容不会再变，给七天。
         */
        if (path.startsWith("/assets/")) {
            response.setHeader("Cache-Control", "public, max-age=86400");
        } else if (path.startsWith("/uploads/")) {
            response.setHeader("Cache-Control", "private, max-age=604800");
        }

        if (path.startsWith("/uploads/") && !WebUtil.isSignedIn(request)) {
            response.sendRedirect(request.getContextPath() + "/login");
            return;
        }

        // 实验三对照页直接由 JSP 渲染，不经过 Struts 拦截器，所以在这里补一次登录检查
        if (path.startsWith("/lab3/") && !WebUtil.isSignedIn(request)) {
            response.sendRedirect(request.getContextPath() + "/login");
            return;
        }

        chain.doFilter(request, response);
    }

    @Override
    public void destroy() {
    }
}
