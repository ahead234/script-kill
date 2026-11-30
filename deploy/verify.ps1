# ============================================================
# 部署后验证脚本（实验七加固项一，Windows / PowerShell 5.1+）
#
# 用法：
#   powershell -ExecutionPolicy Bypass -File deploy\verify.ps1
#   powershell -ExecutionPolicy Bypass -File deploy\verify.ps1 -BaseUrl http://192.168.1.20:8080/script-booking-system
#
# 退出码：0 全部通过；1 有检查项失败（可直接用于 CI / 部署流水线）
# ============================================================
param(
    [string]$BaseUrl = "http://127.0.0.1:8080/script-booking-system",
    [int]$TimeoutSec = 20
)

$ErrorActionPreference = "Stop"
$BaseUrl = $BaseUrl.TrimEnd('/')
$failed = 0

# 本机常配置全局 HTTP 代理（http_proxy 指向 127.0.0.1:xxxx），会把 127.0.0.1 的请求
# 也送进代理导致 502。这里把每个请求的 Proxy 置空，等价于 curl 的 --noproxy "*"。
function Get-Http {
    param([string]$Url)
    $request = [System.Net.HttpWebRequest]::Create($Url)
    $request.Proxy = $null
    $request.Timeout = $TimeoutSec * 1000
    $request.AllowAutoRedirect = $false
    $request.UserAgent = "script-booking-verify/1.0"
    try {
        $response = $request.GetResponse()
        $code = [int]$response.StatusCode
        $body = (New-Object System.IO.StreamReader($response.GetResponseStream(), [System.Text.Encoding]::UTF8)).ReadToEnd()
        $response.Close()
    } catch [System.Net.WebException] {
        if ($_.Exception.Response) {
            $code = [int]$_.Exception.Response.StatusCode
            $body = (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream(), [System.Text.Encoding]::UTF8)).ReadToEnd()
        } else {
            $code = 0
            $body = $_.Exception.Message
        }
    }
    return @{ Code = $code; Body = $body }
}

function Report {
    param([string]$Name, [bool]$Ok, [string]$Detail)
    if ($Ok) {
        Write-Host ("  [PASS] {0,-18} {1}" -f $Name, $Detail) -ForegroundColor Green
    } else {
        Write-Host ("  [FAIL] {0,-18} {1}" -f $Name, $Detail) -ForegroundColor Red
        $script:failed++
    }
}

Write-Host ""
Write-Host "验证目标: $BaseUrl" -ForegroundColor Cyan
Write-Host "-----------------------------------------------"

# 1) 健康检查：进程 + 数据库
$health = Get-Http "$BaseUrl/health"
Report "健康检查 /health" ($health.Code -eq 200) "HTTP $($health.Code)"
if ($health.Code -eq 200 -and $health.Body.TrimStart().StartsWith('{')) {
    $json = $health.Body | ConvertFrom-Json
    Report "应用状态" ($json.status -eq "UP") "status=$($json.status) version=$($json.version)"
    Report "数据库连通" ($json.checks.database.status -eq "UP") "database=$($json.checks.database.status) costMs=$($json.checks.database.costMs)"
    Write-Host ("  [INFO] server={0} java={1} contextPath={2} uptime={3}s" -f `
        $json.server, $json.java, $json.contextPath, $json.uptimeSeconds) -ForegroundColor DarkGray
} else {
    Report "应用状态" $false "响应不是 JSON，可能仍部署在旧版本或上下文路径不对"
}

# 2) 登录页：确认 Struts 与 JSP 链路可用（不跟随重定向，只看首跳）
$login = Get-Http "$BaseUrl/login"
Report "登录页 /login" ($login.Code -eq 200 -or $login.Code -eq 302) "HTTP $($login.Code)"

# 3) 静态资源：确认 JSP 编码配置没有误伤 CSS
$css = Get-Http "$BaseUrl/assets/css/app.css"
Report "静态资源 css" ($css.Code -eq 200) "HTTP $($css.Code)"

Write-Host "-----------------------------------------------"
if ($failed -eq 0) {
    Write-Host "结果: 全部通过" -ForegroundColor Green
    exit 0
} else {
    Write-Host "结果: $failed 项失败，见 docs/troubleshooting.md" -ForegroundColor Red
    exit 1
}
