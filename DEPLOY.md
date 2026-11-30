# 部署说明（DEPLOY.md）

剧本杀场次管理与预约系统 —— JavaEE 8 + Struts 2 + Tomcat 9 + MySQL 8。
本文主线是 **Windows 主机独立部署**（不使用 IntelliJ 的内置 Tomcat，应用以独立进程常驻），
附录 A 给出 Linux 服务器版本，附录 B 给出 Docker Compose 备选。

照着从上到下执行，即可从源码跑到局域网可访问的页面。

---

## 1. 环境前提

| 项目 | 本机实测值 | 检查命令 |
| --- | --- | --- |
| 操作系统 | Windows 11（10.0.26200） | `ver` |
| JDK | Temurin **1.8.0_504**，路径 `D:\appdata\jdk` | `java -version` |
| Tomcat | **9.0.122**（zip 发行版） | `bin\version.bat` |
| MySQL | 9.0，服务名 `MySQL90` | `mysql --version` |
| 数据库 | `script_booking`，字符集 `utf8mb4` | `SHOW VARIABLES LIKE 'character_set_server';` |
| 端口 | 8080（应用）、3306（数据库） | `netstat -ano \| findstr :8080` |
| 构建工具 | Maven 3.9.14 | `mvn -v` |

> 版本红线：**JDK 8 + Tomcat 9**。Tomcat 10 起 Servlet / JSP API 的包名已整体更换（新的 `jakarta` 命名空间），
> 本项目基于 `javax.*`，在 Tomcat 10 里无法启动。

---

## 2. 构建 WAR

```bash
git clone https://github.com/ahead234/script-kill.git
cd script-kill
mvn clean package
```

产物：`target/script-booking-system.war`（约 17 MB）。`pom.xml` 已固定 `maven.compiler.source/target=1.8`。

```bash
ls -lh target/script-booking-system.war
# -rw-r--r-- 1 user 197609 17M ... target/script-booking-system.war
```

---

## 3. 准备独立的 Tomcat 实例

**不要**复用 IDE 里配置的 `CATALINA_BASE`，否则端口、部署目录、日志都会和 IDE 抢。把发行版复制一份作为独立实例：

```powershell
New-Item -ItemType Directory -Path D:\deploy -Force
Copy-Item -Recurse "D:\appdata\tomcat\apache-tomcat-9.0.122-windows-x64\apache-tomcat-9.0.122" "D:\deploy\tomcat9"
```

写入 `D:\deploy\tomcat9\bin\setenv.bat`，让实例自带 JDK 与编码参数：

```bat
@echo off
set "JAVA_HOME=D:\appdata\jdk"
set "CATALINA_OPTS=-Xms256m -Xmx512m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"
```

`setenv.bat` 由 `catalina.bat` 自动调用，无需改系统环境变量。

> **两条硬约束（实验七踩到后补上）**
> 1. `setenv.bat` 只写 ASCII 字符，且用 CRLF 换行。cmd.exe 按 OEM 代码页（简体中文为 936）读批处理，
>    UTF-8 中文注释会被解成乱码，个别字节序列还会让 `rem` 行失去注释效果、被当成命令执行，
>    每次启动都刷一行“不是内部或外部命令”。
> 2. 端口不要直接改 `conf\server.xml`。仓库提供 `deploy\tomcat\conf\server.xml.template`，
>    四个端口写成 `${http.port}` 之类的占位符，由 `setenv.bat` 里的 `-Dhttp.port=...` 传入：
>
> ```powershell
> Copy-Item deploy\tomcat\conf\server.xml.template D:\deploy\tomcat9\conf\server.xml -Force
> ```
>
> 这样换端口只改 `setenv.bat` 的 `HTTP_PORT`，XML 永远不动；占位符没有默认值，漏传会启动失败，
> 属于“宁可启动不了，也不要默默监听错端口”。


---

## 4. 初始化数据库

```powershell
mysql -uroot -p < sql\schema.sql     # 建库建表（会 DROP 重建，仅全新安装用）
mysql -uroot -p < sql\seed.sql       # 灌演示数据
```

`schema.sql` 开头会 `SET FOREIGN_KEY_CHECKS=0` 并逐表 `DROP`，**不要对已有数据的库直接执行**；
`seed.sql` 先清空再插入，可重复导入。

Windows 下 `<` 重定向可能因控制台代码页把中文灌成乱码，推荐改用 `source`：

```powershell
mysql -uroot -p --default-character-set=utf8mb4 -e "source D:/.../sql/schema.sql"
mysql -uroot -p --default-character-set=utf8mb4 -e "source D:/.../sql/seed.sql"
```

已有数据升级时不要跑 `schema.sql`，改用增量脚本：

```powershell
mysql -uroot -p < sql\upgrade-room.sql
mysql -uroot -p < sql\upgrade-booking-reschedule.sql
```

核对（应为 9 张表）：

```powershell
mysql -uroot -p -e "USE script_booking; SHOW TABLES;"
```

```
booking  play_session  review  room  script_book
sys_operation_log  sys_role  sys_user  sys_user_role
```

### 4.1 演示账号

`seed.sql` 导入后，下列账号口令均为 `123456`（BCrypt 存储，仅本地教学演示用）：

| 账号 | 角色 | 用途 |
| --- | --- | --- |
| `admin` | 系统管理员 | 后台全部功能 |
| `manager` | 店长 | 剧本 / 场次 / 预约 / 评价管理 |
| `staff` | 店员 | 到店、完成、未到店等现场操作 |
| `player` | 玩家 | 前台浏览、预约、评价 |
| `viewer` | 只读用户 | 只读验证 |
| `disabled` | 玩家（已禁用） | 验证禁用账号无法登录 |

上线前必须删除或改掉这批账号，见第 10 节安全检查清单。

---

## 5. 部署 WAR

```powershell
Copy-Item target\script-booking-system.war D:\deploy\tomcat9\webapps\
```

上下文路径由 WAR 文件名决定，访问地址为 `http://<主机IP>:8080/script-booking-system/`。
Tomcat 的 `autoDeploy=true` 会在启动时自动展开 WAR；若目录已存在且时间戳落后于 WAR，会先删除旧目录再重新展开。

### 5.1 图片资源与持久化

| 路径 | 存放位置 | 随 WAR 打包 | 重新部署后 | 访问控制 |
| --- | --- | --- | --- | --- |
| `/assets/img/...` | `src/main/webapp/assets/img/` | 是 | 永久保留 | 匿名可访问 |
| `/uploads/covers/...` | Tomcat 部署目录（运行时生成） | 否 | **会丢失** | 仅登录用户 |

后台「剧本管理 → 编辑剧本」上传的封面写入部署目录的 `uploads/covers/`，文件名由服务端生成为
`script-` + 12 位随机串 + 扩展名，数据库 `cover_path` 记相对路径。因此**重新部署前要备份 `uploads/`**；
本项目的正式封面直接放进 `webapp/assets/img/`，再用 `sql/upgrade-script-covers.sql` 把库指过去，
避开这个坑。这是当前实现的已知限制，若要根治应把上传目录外置并用 Servlet 提供读取。

---

## 6. 数据库连接与外部配置

`util/Database` 按 **环境变量 > `db.properties` > 代码默认值** 的顺序取参数：

| 环境变量 | 覆盖的键 | 说明 |
| --- | --- | --- |
| `DB_URL` | `db.url` | JDBC 连接串 |
| `DB_USERNAME` | `db.username` | 数据库账号 |
| `DB_PASSWORD` | `db.password` | 数据库口令 |

生产环境建议用环境变量注入，不要把口令写进 WAR。在 `setenv.bat` 里追加：

```bat
set "DB_PASSWORD=你的数据库口令"
```

本机演示直接使用 `src/main/resources/db.properties` 中的本地配置（该文件已被 `.gitignore` 排除，
仓库里只有 `db.properties.example`）。

### 6.1 所有可外置项（实验七加固）

| 配置项 | 落在哪 | 怎么改 | 默认值 |
| --- | --- | --- | --- |
| JDK 路径 | `bin\setenv.bat` | `JAVA_HOME` | 无，必须显式指定 |
| HTTP / shutdown / HTTPS 端口 | `bin\setenv.bat` | `HTTP_PORT` 等 + `server.xml.template` 占位符 | 8080 / 8005 / 8443 |
| 上下文路径 | `conf\Catalina\localhost\<名字>.xml` | 文件名即路径：`ROOT.xml` → `/`，`sk.xml` → `/sk` | WAR 文件名 |
| 数据库地址/账号/口令 | `bin\setenv.bat` 或外部 `db.properties` | `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | 见代码默认值 |
| 容器部署口令 | 仓库根目录 `.env` | `MYSQL_ROOT_PASSWORD`、`WEB_PORT`，模板见 `.env.example` | 无，缺值 compose 报错 |

上下文路径外置的做法（部署到根路径）：

```powershell
# 1) WAR 放到 webapps 之外
New-Item -ItemType Directory -Path D:\deploy\apps -Force
Copy-Item target\script-booking-system.war D:\deploy\apps\
# 2) 描述符指定 docBase；文件名决定上下文路径（ROOT.xml = 根路径，sk.xml = /sk）
Copy-Item deploy\tomcat\conf\Catalina\localhost\app.xml.template `
          D:\deploy\tomcat9\conf\Catalina\localhost\ROOT.xml
# 3) 删掉 webapps 里的同名 WAR，避免同一应用被自动部署两份
Remove-Item D:\deploy\tomcat9\webapps\script-booking-system.war -ErrorAction SilentlyContinue
```

之后访问 `http://<主机IP>:8080/` 即进入应用；想换回子路径只改描述符文件名，不重新打包。
`path` 属性在这里无效（Tomcat 以文件名为准），写了也会被忽略——`app.xml` 对应的就是 `/app`。


---

## 7. 启动与验证

```powershell
cd D:\deploy\tomcat9\bin
startup.bat
```

启动日志（`logs\catalina.<日期>.log`）关键三行：

```
VersionLoggerListener.log CATALINA_HOME:     D:\deploy\tomcat9
HostConfig.deployWAR ... script-booking-system.war 的部署已在[15,563]ms内完成
Catalina.start [16663]毫秒后服务器启动
```

验证顺序：

```powershell
# 0) 健康检查：进程 + 数据库都正常才 200，任一项异常返回 503
curl.exe --noproxy "*" -i http://127.0.0.1:8080/script-booking-system/health

# 1) 端口监听
netstat -ano | findstr :8080

# 2) 本机访问（注意加 --noproxy，否则本机 HTTP 代理会返回 502）
curl.exe --noproxy "*" -I http://127.0.0.1:8080/script-booking-system/login

# 3) 局域网地址
curl.exe --noproxy "*" -I http://192.168.163.57:8080/script-booking-system/login
```

`/health` 的正常响应（字段含义见 7.1）：

```json
{"status":"UP","app":"script-booking-system","version":"1.0.0",
 "contextPath":"/script-booking-system","server":"Apache Tomcat/9.0.122",
 "java":"1.8.0_504","uptimeSeconds":23,"time":"2026-11-30 17:28:33+08:00",
 "checks":{"database":{"status":"UP","costMs":578}}}
```

其余两项都应返回 `HTTP/1.1 200`。浏览器打开局域网地址，用演示账号登录：

| 账号 | 密码 | 角色 | 可做什么 |
| --- | --- | --- | --- |
| `admin` | `123456` | 系统管理员 | 用户与角色、房间、剧本、场次 |
| `manager` | `123456` | 店长 | 房间、剧本、场次、预约核销 |
| `staff` | `123456` | 店员 | 到店核销、预约查询 |
| `player` | `123456` | 玩家 | 浏览剧本、预约、改期、评价 |

> 演示口令为 BCrypt 存储的 `123456`，仅用于教学；对外发布前必须改掉。

### 7.1 健康检查与一键验证

`/health` 是唯一不参与业务鉴权的入口，只回三样东西：应用是否起来、数据库是否连得上、连一次花多久。
判定规则是“进程活着 **且** 数据库可用”，任一条件不满足返回 **503**——这样负载均衡和部署脚本
可以只看状态码，不必解析页面。

| 字段 | 含义 |
| --- | --- |
| `status` | `UP` / `DOWN`，`DOWN` 时 HTTP 状态码为 503 |
| `contextPath` | 当前上下文路径，用来确认访问到的就是目标部署 |
| `server` / `java` | Tomcat 与 JDK 版本，换机器后第一眼要看的两项 |
| `uptimeSeconds` | 距本次启动的秒数，判断是不是刚重启过 |
| `checks.database.costMs` | 取一次连接并执行 `SELECT 1` 的耗时；持续变大说明连接池或库有问题 |
| `checks.database.error` | 仅 `DOWN` 时出现，是脱敏后的异常摘要 |

部署脚本已经把上述检查串成一条命令，退出码 0 表示全部通过：

```powershell
# Windows
powershell -ExecutionPolicy Bypass -File deploy\verify.ps1
powershell -ExecutionPolicy Bypass -File deploy\verify.ps1 -BaseUrl http://192.168.1.20:8080/script-booking-system
```

```bash
# Linux / Git Bash
./deploy/verify.sh
./deploy/verify.sh http://192.168.1.20:8080/script-booking-system
```

正常输出：

```
验证目标: http://127.0.0.1:8080/script-booking-system
-----------------------------------------------
  [PASS] 健康检查 /health       HTTP 200
  [PASS] 应用状态               status=UP version=1.0.0
  [PASS] 数据库连通              database=UP costMs=8
  [INFO] server=Apache Tomcat/9.0.122 java=1.8.0_504 contextPath=/script-booking-system uptime=20s
  [PASS] 登录页 /login         HTTP 200
  [PASS] 静态资源 css           HTTP 200
-----------------------------------------------
结果: 全部通过
```

> `verify.ps1` 必须存成 **UTF-8 with BOM**。Windows PowerShell 5.1 读无 BOM 的 UTF-8 脚本时按
> GBK 解码，中文注释会把引号截断，报“字符串缺少终止符”，看起来像语法错误，其实是编码问题。

---


## 8. 开放局域网访问

Windows 防火墙默认拦截入站 8080。首次启动 Tomcat 时系统会弹出“允许访问”提示，勾选**专用网络**即可；错过提示则用管理员 PowerShell 补一条规则：

```powershell
New-NetFirewallRule -DisplayName "Tomcat8080-Lab5" -Direction Inbound `
  -Protocol TCP -LocalPort 8080 -Action Allow -Profile Private
```

主机 IP 用 `ipconfig` 查（本机 WLAN 为 `192.168.163.57`）。手机连同一个 Wi-Fi，
访问 `http://192.168.163.57:8080/script-booking-system/` 即可，无需任何客户端。

---

## 9. 运维

```powershell
# 看日志
Get-Content D:\deploy\tomcat9\logs\catalina.2026-11-26.log -Tail 50 -Wait

# 优雅重启
D:\deploy\tomcat9\bin\shutdown.bat
D:\deploy\tomcat9\bin\startup.bat

# 热更新：覆盖 WAR 后等 Tomcat 重新展开（约 15 s）
Copy-Item 新的.war D:\deploy\tomcat9\webapps\script-booking-system.war -Force
```

常驻化（可选）：用 `bin\service.bat install` 注册为 Windows 服务，需管理员权限；或用任务计划程序在登录时运行 `startup.bat`。

---

## 10. 安全检查清单（上线前逐条确认）

- 删除或修改全部演示账号（`admin`、`manager`、`staff`、`player`、`viewer`、`disabled`）。
- `db.properties` 不要带真实口令入库；用 `DB_*` 环境变量注入，仓库里只保留 `db.properties.example`。
- 数据库账号遵循最小权限：应用账号只授予 `script_booking` 库的 SELECT / INSERT / UPDATE / DELETE，不要用 root。
- 确认 `struts.devMode=false`（仓库默认已关闭）。
- 统一 JVM、Tomcat、MySQL 时区为 `Asia/Shanghai`，否则“页面时间对、入库时间错”。
- HTTPS：在 Tomcat 配 TLS，或置于反向代理之后，并确认 `X-Forwarded-Proto` 传递。
- MySQL 8 的 `caching_sha2_password` 需要 JDBC 串保留 `allowPublicKeyRetrieval=true`（默认配置已含）。
- 登录接口已按「账号 + IP」限流（10 分钟 5 次失败锁 5 分钟），多实例部署时该计数按实例独立，如需全局一致要换成共享存储。

---

## 11. 常见问题（本次部署实际踩到的）

**Q1 启动脚本一闪而过、8080 没有监听**
`startup.bat` 依赖一个控制台窗口，窗口被关闭进程就退出。验证阶段用 `catalina.bat run` 前台运行看报错，稳定后再交给服务/计划任务托管。

**Q2 `curl http://localhost:8080` 返回 502**
不是 Tomcat 的问题。本机设置了全局 HTTP 代理（`http_proxy=127.0.0.1:62900`），curl 把本地请求也走了代理。加 `--noproxy "*"` 即可。

**Q3 页面 404**
先看 `logs\catalina.<日期>.log` 有没有 `deployWAR ... 部署已在[15,563]ms内完成`。WAR 名就是上下文路径：叫 `script-booking-system.war` 就要访问 `/script-booking-system/`，只有改名为 `ROOT.war` 才是根路径。

**Q4 `ClassNotFoundException: javax.servlet.*`**
JDK 或 Tomcat 版本不对，必须 JDK 8 + Tomcat 9。

**Q5 中文乱码**
三处同时对齐：JDBC 的 `characterEncoding=UTF-8`、库的 `utf8mb4`、JVM 的 `-Dfile.encoding=UTF-8`。

**Q6 时间差 8 小时**
`-Duser.timezone=Asia/Shanghai` 与 JDBC 的 `serverTimezone=Asia/Shanghai` 必须同时设，否则“页面时间对、入库时间错”。

**Q7 端口被占用**
`netstat -ano | findstr :8080` 查到 PID 后 `taskkill /PID <pid> /F`；或把 `setenv.bat` 的
`HTTP_PORT` 与 `SHUTDOWN_PORT` 改成别的值（例如 8081 / 8006）并放行新端口。不要直接编辑
`server.xml`——模板里的端口是占位符，改 XML 反而会被下次覆盖掉。

**Q8 `/health` 返回 404，但 `/login` 正常**
不是 Servlet 没注册，而是被 Struts 拦下了。本项目 `struts.action.extension` 含空扩展名，
`/health` 没有扩展名就被当成 action 去找映射，找不到就 404。正确做法是在 `struts.xml` 里配
`<constant name="struts.action.excludePattern" value="/health.*"/>`。
**注意：写在 web.xml 的 filter `<init-param>` 里无效**——Struts 2.5 的 `InitOperations`
只从上述常量读取（可用 `javap -c` 在 `InitOperations.buildExcludedPatternsList` 里看到
`ldc "struts.action.excludePattern"`）。之前 `/assets/*.css` 能访问是假象：它们带扩展名，
本来就不匹配 action 规则。

**Q9 `/health` 返回 503，`checks.database.error` 有内容**
说明 Tomcat 起来了但连不上库。按顺序核对：MySQL 服务是否启动、`DB_URL` 的库名与端口、
`DB_PASSWORD` 是否被 `setenv.bat` 覆盖成了错值。503 而不是 500 是有意的：反代据此摘流量。

**Q10 覆盖 WAR 后热部署报“无法被彻底删除”**
Windows 上 JVM 持有 `WEB-INF\lib` 里的 jar 句柄，Tomcat 删不掉旧目录，新旧文件混在一起，
表现为“部署完成但页面 404”。处理方式：`shutdown.bat` → 删除 `webapps\script-booking-system` 目录
→ 再 `startup.bat`。生产环境应停实例再发布，不要依赖热部署。

**Q11 启动日志出现“‘xx’ 不是内部或外部命令”**
`setenv.bat` / `startup.bat` 里有 UTF-8 中文注释或 LF 换行。改成纯 ASCII + CRLF 即可。

**Q12 上下文路径对不上**
WAR 名就是上下文路径；用 `conf\Catalina\localhost\ROOT.xml`（或 `sk.xml`）可以覆盖成根路径或任意前缀，
文件名即路径，`path` 属性不生效。访问 404 时先看 `/health` 返回的 `contextPath` 字段，它直接告诉你
应用挂在哪——实验七第一次把描述符写成 `app.xml` 却按 `/` 访问，就是这个原因。


---

## 附录 A：Linux 服务器部署

```bash
sudo apt install -y openjdk-8-jdk mysql-server
sudo mkdir -p /opt/tomcat9
sudo tar -xzf apache-tomcat-9.0.122.tar.gz -C /opt/tomcat9 --strip-components=1
sudo chown -R $USER:$USER /opt/tomcat9

mysql -uroot -p < sql/schema.sql
mysql -uroot -p < sql/seed.sql
cp target/script-booking-system.war /opt/tomcat9/webapps/
```

`bin/setenv.sh`：

```bash
export JAVA_HOME=/usr/lib/jvm/java-8-openjdk-amd64
export DB_PASSWORD='你的数据库口令'
export CATALINA_OPTS="-Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"
```

systemd 托管：

```ini
[Unit]
Description=Tomcat 9
After=network.target mysql.service

[Service]
Type=forking
EnvironmentFile=-/opt/tomcat9/bin/setenv.sh
ExecStart=/opt/tomcat9/bin/startup.sh
ExecStop=/opt/tomcat9/bin/shutdown.sh
Restart=on-failure

[Install]
WantedBy=multi-user.target
```

云服务器还需在控制台安全组放行 8080，或用 Nginx 反代到 80：

```nginx
location / { proxy_pass http://127.0.0.1:8080; proxy_set_header Host $host; }
```

---

## 附录 B：Docker Compose（备选）

仓库根目录提供 `Dockerfile`、`docker-compose.yml`、`.dockerignore`：

```bash
cp .env.example .env        # 先填 MYSQL_ROOT_PASSWORD 与 WEB_PORT，仓库里没有可用口令
mvn clean package
docker compose up -d --build
docker compose ps          # sk-mysql / sk-web 都应显示 healthy
curl -I http://localhost:8081/script-booking-system/login
```

数据库首次启动自动执行 `sql/schema.sql` 与 `sql/seed.sql`。宿主机端口用 8081，避开 IDE 的 8080。
`sk-web` 的 healthcheck 直接请求 `/health` 并检查状态行是否为 200，因此“容器在跑但库断了”会显示
`unhealthy`，而不是骗人的 `running`。


> 本机 Docker Desktop 的 WSL2 后端被安全策略禁用（`wsl.exe` 在黑名单），引擎无法启动，因此本次部署未走容器路线，改用第 3–7 节的独立 Tomcat 实例。

---

## 附录 C：部署检查清单

- [ ] `java -version` 为 1.8，`bin\version.bat` 为 9.0.x
- [ ] `CATALINA_HOME` 指向独立实例 `D:\deploy\tomcat9`，不是 IDE 目录
- [ ] 库 `script_booking` 有 9 张表，`play_session` 有数据
- [ ] `logs\catalina.*.log` 出现 `部署已在[...]ms内完成` 与 `服务器启动`
- [ ] `curl --noproxy "*" -I http://127.0.0.1:8080/script-booking-system/login` 为 200
- [ ] 手机/另一台设备能打开局域网地址并登录
- [ ] `player` 能提交预约，场次余位减少
- [ ] `player` 能改期，原场次余位恢复、目标场次减少
- [ ] 重启 Tomcat 后数据仍在（数据库独立于应用）
- [ ] `deploy\verify.ps1`（或 `deploy/verify.sh`）退出码为 0

---

## 附录 D：部署工件清单

| 工件 | 仓库路径 | 作用 |
| --- | --- | --- |
| 容器镜像定义 | `Dockerfile` | 基于 `tomcat:9.0-jdk8-temurin`，把 WAR 部署为 ROOT |
| 一键编排 | `docker-compose.yml` | MySQL 8 + 应用两容器，含双健康检查 |
| 容器环境变量模板 | `.env.example` | 口令与宿主机端口，复制为 `.env` 使用 |
| 容器忽略清单 | `.dockerignore` | 不把 `target/`、`.git/`、日志打进构建上下文 |
| 部署手册 | `DEPLOY.md` | 本文，Windows 主线 + Linux / 容器附录 |
| 数据库初始化 | `sql/schema.sql`、`sql/seed.sql` | 建库建表、演示数据 |
| 增量升级脚本 | `sql/upgrade-*.sql` | 已有库的结构变更（房间、封面、改期等） |
| Tomcat 配置模板 | `deploy/tomcat/conf/server.xml.template` | 端口占位符，配合 `-Dhttp.port` |
| 上下文路径模板 | `deploy/tomcat/conf/Catalina/localhost/app.xml.template` | 把应用挂到 `/` 或任意前缀 |
| 实例参数模板 | `deploy/setenv.bat.template`、`deploy/setenv.sh.template` | JDK、端口、数据库、JVM 参数集中处 |
| 部署后验证 | `deploy/verify.ps1`、`deploy/verify.sh` | 一条命令验证健康检查、登录页、静态资源 |
| 配置示例 | `src/main/resources/db.properties.example` | 本地开发配置模板（真文件不入库） |

