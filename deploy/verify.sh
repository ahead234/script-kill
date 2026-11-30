#!/usr/bin/env bash
# ============================================================
# 部署后验证脚本（实验七加固项一，Linux / macOS）
#
# 用法：
#   ./deploy/verify.sh
#   ./deploy/verify.sh http://192.168.1.20:8080/script-booking-system
#
# 退出码：0 全部通过；1 有检查项失败
# ============================================================
set -u

BASE="${1:-http://127.0.0.1:8080/script-booking-system}"
BASE="${BASE%/}"
FAILED=0

pass() { printf '  [PASS] %-18s %s\n' "$1" "$2"; }
fail() { printf '  [FAIL] %-18s %s\n' "$1" "$2"; FAILED=$((FAILED + 1)); }

echo
echo "验证目标: $BASE"
echo "-----------------------------------------------"

# 健康检查：同时拿状态码与响应体；--noproxy 避免本机代理把 127.0.0.1 送进代理
body=$(curl -sS --noproxy '*' -m 20 -w '\n%{http_code}' "$BASE/health" 2>/dev/null)
code=$(printf '%s' "$body" | tail -n 1)
json=$(printf '%s' "$body" | sed '$d')

if [ "$code" = "200" ]; then
    pass "健康检查 /health" "HTTP 200"
else
    fail "健康检查 /health" "HTTP $code"
fi

case "$json" in
    *'"status":"UP"'*) pass "应用状态" "status=UP" ;;
    *) fail "应用状态" "status 不为 UP，或响应不是 JSON" ;;
esac

case "$json" in
    *'"database":{"status":"UP"'*) pass "数据库连通" "database=UP" ;;
    *) fail "数据库连通" "database 不为 UP" ;;
esac

# 上下文路径回显：确认访问的就是目标部署，而不是另一份同名应用
ctx=$(printf '%s' "$json" | sed -n 's/.*"contextPath":"\([^"]*\)".*/\1/p')
[ -n "$ctx" ] && printf '  [INFO] contextPath=%s\n' "$ctx"

login_code=$(curl -sS --noproxy '*' -m 20 -o /dev/null -w '%{http_code}' "$BASE/login" 2>/dev/null)
if [ "$login_code" = "200" ] || [ "$login_code" = "302" ]; then
    pass "登录页 /login" "HTTP $login_code"
else
    fail "登录页 /login" "HTTP $login_code"
fi

css_code=$(curl -sS --noproxy '*' -m 20 -o /dev/null -w '%{http_code}' "$BASE/assets/css/app.css" 2>/dev/null)
if [ "$css_code" = "200" ]; then
    pass "静态资源 css" "HTTP 200"
else
    fail "静态资源 css" "HTTP $css_code"
fi

echo "-----------------------------------------------"
if [ "$FAILED" -eq 0 ]; then
    echo "结果: 全部通过"
    exit 0
else
    echo "结果: $FAILED 项失败，见 docs/troubleshooting.md"
    exit 1
fi
