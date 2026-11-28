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

> 版本红线：**JDK 8 + Tomcat 9**。Tomcat 10 起包名改为 `jakarta.*`，本项目基于 `javax.*`，在 Tomcat 10 里无法启动。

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

---

## 4. 初始化数据库

```powershell
mysql -uroot -p < sql\schema.sql     # 建库建表（会 DROP 重建，仅全新安装用）
mysql -uroot -p < sql\seed.sql       # 灌演示数据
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

---

## 5. 部署 WAR

```powershell
Copy-Item target\script-booking-system.war D:\deploy\tomcat9\webapps\
```

上下文路径由 WAR 文件名决定，访问地址为 `http://<主机IP>:8080/script-booking-system/`。
Tomcat 的 `autoDeploy=true` 会在启动时自动展开 WAR；若目录已存在且时间戳落后于 WAR，会先删除旧目录再重新展开。

---

## 6. 数据库连接配置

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

本机演示直接使用 `src/main/resources/db.properties` 中的本地配置。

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
# 1) 端口监听
netstat -ano | findstr :8080

# 2) 本机访问（注意加 --noproxy，否则本机 HTTP 代理会返回 502）
curl.exe --noproxy "*" -I http://127.0.0.1:8080/script-booking-system/login

# 3) 局域网地址
curl.exe --noproxy "*" -I http://192.168.163.57:8080/script-booking-system/login
```

两者都应返回 `HTTP/1.1 200`。浏览器打开局域网地址，用演示账号登录：

| 账号 | 密码 | 角色 | 可做什么 |
| --- | --- | --- | --- |
| `admin` | `123456` | 系统管理员 | 用户与角色、房间、剧本、场次 |
| `manager` | `123456` | 店长 | 房间、剧本、场次、预约核销 |
| `staff` | `123456` | 店员 | 到店核销、预约查询 |
| `player` | `123456` | 玩家 | 浏览剧本、预约、改期、评价 |

> 演示口令为 BCrypt 存储的 `123456`，仅用于教学；对外发布前必须改掉。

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

## 10. 常见问题（本次部署实际踩到的）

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
`netstat -ano | findstr :8080` 查到 PID 后 `taskkill /PID <pid> /F`，或把 `conf\server.xml` 的 `<Connector port="8080"` 改成 8081 并放行新端口。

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
mvn clean package
docker compose up -d --build
docker compose ps          # sk-mysql 应为 healthy，sk-web 映射 8081:8080
curl -I http://localhost:8081/script-booking-system/login
```

数据库首次启动自动执行 `sql/schema.sql` 与 `sql/seed.sql`。宿主机端口用 8081，避开 IDE 的 8080。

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
