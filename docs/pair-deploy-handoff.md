# 配对部署交接单（实验七）

> 用途：把我的项目交给搭档独立部署，并回收可核对的回执。
> 对接人：吴学孟（24110741085）　仓库：https://github.com/ahead234/script-kill
> 交接版本：`6c79a0e`（含 `/health`、`deploy/` 模板与验证脚本）

## 一、你需要的东西

| 项 | 值 |
| --- | --- |
| JDK | 8 或 11（**不要 17+**，编译目标是 1.8） |
| Tomcat | **9.0.x**（不要 10，包名已改 `jakarta.*`） |
| MySQL | 8.0+，字符集 `utf8mb4` |
| Maven | 3.8+ |
| 端口 | 8080 被占就用 `setenv.bat` 的 `HTTP_PORT` 改，不必动 server.xml |

## 二、四步跑通

```bash
git clone https://github.com/ahead234/script-kill.git
cd script-kill
mvn clean package                     # 产出 target/script-booking-system.war
mysql -uroot -p < sql/schema.sql
mysql -uroot -p < sql/seed.sql
```

1. 复制 `deploy/setenv.bat.template` 到 `%CATALINA_BASE%\bin\setenv.bat`，只改三处：
   `JAVA_HOME`、`DB_PASSWORD`、以及与 `HTTP_PORT` 一致的端口值。
2. 复制 `deploy/tomcat/conf/server.xml.template` 覆盖 `%CATALINA_BASE%\conf\server.xml`
   （端口是占位符，由 `setenv.bat` 的 `-Dhttp.port` 注入）。
3. WAR 放进 `webapps\`，启动 `bin\startup.bat`。
4. 一条命令验证：

```powershell
powershell -ExecutionPolicy Bypass -File deploy\verify.ps1
# 或指定地址
powershell -ExecutionPolicy Bypass -File deploy\verify.ps1 -BaseUrl http://127.0.0.1:8080/script-booking-system
```

期望输出结尾是 `结果: 全部通过`，退出码 0。

## 三、回执请给我这四项

1. 结果：成功 / 部分成功 / 未成功，以及卡在哪一步；
2. 环境：OS、JDK、Tomcat、MySQL 版本，端口与上下文路径；
3. `verify.ps1` 的完整输出截图（或文本）；
4. 遇到的问题与你的处理方式——哪怕最后解决了也请写，我要用它改 `DEPLOY.md`。

## 四、我这边已知的坑（可对照）

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `/health` 404，`/login` 正常 | `struts.action.extension` 含空扩展名，`/health` 被当 action | 已在 `struts.xml` 配 `struts.action.excludePattern`，用新版即可 |
| 启动日志刷“不是内部或外部命令” | `setenv.bat` 含 UTF-8 中文注释 / LF 换行 | 模板已是纯 ASCII + CRLF |
| 覆盖 WAR 后 404 | Windows 文件锁导致旧目录删不干净 | 停实例 → 删 `webapps\script-booking-system` → 重启 |
| 想要根路径访问 | 描述符文件名才是路径 | 复制模板为 `conf\Catalina\localhost\ROOT.xml` |
| `curl localhost` 返回 502 | 本机全局代理 | 加 `--noproxy "*"` |
