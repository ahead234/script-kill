package com.example.scriptbooking.web;

import com.example.scriptbooking.util.Database;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 部署健康检查端点（实验七加固项一）。
 *
 * <p>只回答一个问题：这个实例现在能不能对外服务。判定标准有两条，
 * 缺一不可——进程活着、数据库连得上。任一条不满足返回 503，
 * 这样反向代理、容器编排、部署脚本都能用一个状态码判断，不必去猜页面。</p>
 *
 * <p>刻意不受登录保护：它不返回任何业务数据，只返回版本、耗时、连接状态，
 * 给运维和探活用。若挂到登录之后，探活请求反而会被重定向到登录页而误判为可用。</p>
 */
public class HealthServlet extends HttpServlet {

    private static final long STARTED_AT = System.currentTimeMillis();
    private static final String APP_VERSION = "1.0.0";
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ssXXX");

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        long begin = System.currentTimeMillis();
        String dbState = "UP";
        String dbDetail = null;
        long dbCost;

        try (Connection connection = Database.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT 1")) {
            resultSet.next();
            dbCost = System.currentTimeMillis() - begin;
        } catch (Exception e) {
            dbState = "DOWN";
            dbCost = System.currentTimeMillis() - begin;
            dbDetail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }

        boolean serving = "UP".equals(dbState);
        response.setStatus(serving ? HttpServletResponse.SC_OK : HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");

        StringBuilder json = new StringBuilder(320);
        json.append('{')
                .append("\"status\":\"").append(serving ? "UP" : "DOWN").append("\",")
                .append("\"app\":\"script-booking-system\",")
                .append("\"version\":\"").append(APP_VERSION).append("\",")
                .append("\"contextPath\":\"").append(escape(request.getContextPath())).append("\",")
                .append("\"server\":\"").append(escape(getServletContext().getServerInfo())).append("\",")
                .append("\"java\":\"").append(escape(System.getProperty("java.version"))).append("\",")
                .append("\"uptimeSeconds\":").append((System.currentTimeMillis() - STARTED_AT) / 1000).append(',')
                .append("\"time\":\"").append(OffsetDateTime.now().format(TIME_FORMAT)).append("\",")
                .append("\"checks\":{\"database\":{\"status\":\"").append(dbState)
                .append("\",\"costMs\":").append(dbCost);
        if (dbDetail != null) {
            json.append(",\"error\":\"").append(escape(dbDetail)).append('"');
        }
        json.append("}}}");

        PrintWriter writer = response.getWriter();
        writer.write(json.toString());
        writer.flush();
    }

    /**
     * 只做 JSON 字符串的最小转义：反斜杠、双引号、换行、制表符与控制字符。
     * 这里刻意不引第三方 JSON 库——健康检查是部署链路上最底层的一环，
     * 少一个依赖就少一个“类加载不到”的可能。
     */
    private static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '\\':
                    out.append("\\\\");
                    break;
                case '"':
                    out.append("\\\"");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        return out.toString();
    }
}
