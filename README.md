# 雾灯剧场 · 剧本杀场次管理与预约系统

面向单店剧本杀门店的排期与预约系统：后台管剧本、房间、场次、预约与评价，前台供玩家浏览剧本、选场次、下单、改期、评价。课程项目，技术栈固定为 **Java EE 8（`javax.*`）+ Struts 2 + JSP + MySQL 8 + Tomcat 9**，打包为 WAR 部署，不使用 Spring Boot，不使用 Tomcat 10 及以上版本（其 Servlet 命名空间已更换，本项目不适用）。

- 部署方式：[DEPLOY.md](DEPLOY.md)（从零可复现：独立 Tomcat 实例、端口与路径外置、健康检查）
- 部署交接单：[docs/pair-deploy-handoff.md](docs/pair-deploy-handoff.md)
- 已知限制：[docs/known-limitations.md](docs/known-limitations.md)

## 技术栈

| 层 | 选型 | 说明 |
| --- | --- | --- |
| 运行时 | JDK 8、Tomcat 9.0.x | Servlet 4.0 / JSP 2.3，`javax.servlet.*` |
| Web 框架 | Struts 2.5.26 | 空扩展名约定（`action.extension=",action"`），拦截器做登录与 CSRF 校验 |
| 视图 | JSP + JSTL + EL | 不使用脚本片段拼业务逻辑 |
| 持久层 | JDBC + `PreparedStatement` | 手写 DAO，事务边界在 Service 层 |
| 数据库 | MySQL 8.0，`utf8mb4` | `booked_count` 与预约同事务更新 |
| 口令 | BCrypt（cost 10） | 不存明文，不存可逆摘要 |
| 构建 / 测试 | Maven 3.8+、JUnit 5 | `mvn clean package` 产出 `target/script-booking-system.war` |
| 前端 | 原生 CSS + 少量原生 JS、ECharts（本地） | 不依赖 CDN，离线可演示 |

## 功能

**玩家端**：剧本列表与详情（类型、人数、时长、难度、标签、评分）→ 场次列表（按时间排序、实时余位）→ 提交预约（人数、联系人、手机号）→ 我的预约（详情、取消、改期）→ 评价（仅已完成场次可评，一单一评）。

**管理端**：数据报表（预约状态分布、趋势、热门剧本、评价与场次状态）、剧本管理（含封面上传）、房间管理（可用 / 检修）、场次排期、预约管理（到店、完成、未到店、代客取消）、评价审核、操作日志、用户管理。

**主要业务规则**（均由 Service 层校验，不依赖前端）：

| 规则 | 约束 |
| --- | --- |
| 容量 | 预约人数 ≤ 剧本最多人数 且 ≤ 场次余位；`booked_count` 在事务内更新 |
| 场次可约 | 仅 `OPEN` 且开演时间在当前时间之后 |
| 重复预约 | 同一用户在同一场次只能有一笔有效预约（库级唯一约束兜底） |
| 取消 | 仅 `CONFIRMED` 且开演前可取消，取消后名额归还 |
| 改期 | 仅本人、仅 `CONFIRMED`、开演前 2 小时截止、每笔一次、同剧本、目标余位足够 |
| 排期 | 房间为检修状态不可排期，时间区间不得重叠，容量不得低于已预约人数 |
| 评价 | 仅已完成场次的预约可评价，一单一评，评分 1–5 |
| 登录 | 失败按「账号 + IP」限流：10 分钟内 5 次失败锁定 5 分钟 |

## 角色

| 账号（演示） | 角色 | 可见范围 |
| --- | --- | --- |
| `admin` | 系统管理员 | 全部后台功能 |
| `manager` | 店长 | 剧本、场次、预约、评价 |
| `staff` | 店员 | 现场到店 / 完成 / 未到店 |
| `player` | 玩家 | 前台浏览、预约、评价 |
| `viewer` | 只读用户 | 只读页面 |
| `disabled` | 已禁用玩家 | 无法登录（用于验证拦截） |

演示口令统一为 `123456`，仅用于本地教学，上线前必须清理（见 DEPLOY.md 第 10 节）。

## 本地开发启动

```bash
# 1. 环境：JDK 8、Maven 3.8+、MySQL 8、Tomcat 9
java -version && mvn -v

# 2. 初始化数据库（schema.sql 会 DROP 重建，勿对已有数据的库执行）
mysql -uroot -p --default-character-set=utf8mb4 -e "source sql/schema.sql"
mysql -uroot -p --default-character-set=utf8mb4 -e "source sql/seed.sql"

# 3. 配置数据库连接（仓库只有 example，真实口令不入库）
cp src/main/resources/db.properties.example src/main/resources/db.properties
#    或改用环境变量：DB_URL / DB_USERNAME / DB_PASSWORD

# 4. 构建并测试
mvn clean package          # 20 个单元测试随构建执行

# 5. 部署到 Tomcat 9
cp target/script-booking-system.war $CATALINA_HOME/webapps/
$CATALINA_HOME/bin/startup.sh

# 6. 访问
#    http://localhost:8080/script-booking-system/login
#    http://localhost:8080/script-booking-system/health   → status=UP
```

完整部署（独立实例、端口与上下文路径外置、Linux / 容器备选、12 条故障分支）见 **[DEPLOY.md](DEPLOY.md)**。

## 目录结构

```
script_kil/
├── pom.xml                 Maven 配置（war，finalName=script-booking-system，编译级别 1.8）
├── README.md               本文件
├── DEPLOY.md               部署手册：从零复现 + 故障分支
├── Dockerfile              容器镜像（备选路线）
├── docker-compose.yml      MySQL 8 + 应用，口令走 .env
├── deploy/                 端口模板、setenv 模板、上下文描述符模板、验证脚本
├── docs/                   架构、库表、路由、测试报告、AI 审查留痕、配对交接单
├── sql/                    建库建表、演示数据、增量升级脚本
└── src/
    ├── main/java/com/example/scriptbooking/
    │   ├── action/         Struts Action（前台与后台）
    │   ├── service/        业务规则与事务边界
    │   ├── dao/            JDBC 数据访问
    │   ├── filter/         编码、安全响应头、上传目录登录保护
    │   ├── interceptor/    登录、角色、CSRF 校验
    │   ├── model/ util/    实体与工具（校验、分页、限流、连接）
    │   └── web/            HealthServlet（/health）
    ├── main/resources/     struts.xml、db.properties(.example)
    ├── main/webapp/        JSP 视图、静态资源、WEB-INF/web.xml
    └── test/java/          JUnit 5 单元测试
```

## 配对部署验证

双向部署，两个方向分别记录，不合并表述：

| 方向 | 执行人 | 状态 | 证据 |
| --- | --- | --- | --- |
| 我部署搭档的项目 | 张兴利 → 吴学孟（24110741085）的 `tax-business-mangement` | 已完成 | 实验六：独立实例 `D:\deploy\tomcat-tax`（JDK 11 / 18082），登录页 200，申报—审核闭环落库，金额合计 1,678,000 → 4,203,000 |
| 搭档部署本项目 | 吴学孟 → 本项目 | 已完成 | 实验七：本机独立部署（Windows 11 + JDK 11 + Tomcat 9），`deploy/verify.sh` 五项全过、退出码 0；交接单见 [docs/pair-deploy-handoff.md](docs/pair-deploy-handoff.md) |

两个方向均已闭环。本项目由吴学孟在其本机（Windows 11 + JDK 11 + Tomcat 9）按 `DEPLOY.md` 独立部署成功，
部署后 `deploy/verify.sh` 五项检查全过。整个过程不用我的机器、不看我的运行结果，
只凭仓库里的文档与脚本就能跑起来——这才是这一栏要证明的事。

## 质量与验证

| 项 | 现状 |
| --- | --- |
| 单元测试 | 20 个 / 4 个测试类（校验规则、注册校验、登录限流、回跳白名单），`mvn test` 全绿 |
| 健康检查 | `/health` 进程 + 数据库双条件，任一项异常返回 503 |
| 部署验证 | `deploy/verify.sh` / `verify.ps1` 五项检查，失败退出码 1 |
| 基线合规 | 源码与配置中无 Tomcat 10+ 依赖、无新命名空间包名 |
| 版本控制 | 单一 `main` 分支，提交按 `feat/fix/docs/chore/test` 前缀分类 |

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [DEPLOY.md](DEPLOY.md) | 部署手册：环境、初始化、实例、配置外置、验证、故障分支、附录 |
| [docs/development-spec.md](docs/development-spec.md) | 分层、状态机、容量与并发设计 |
| [docs/database-design.md](docs/database-design.md) | 9 张表的结构与关系 |
| [docs/routes.md](docs/routes.md) | 路由清单与权限 |
| [docs/test-report.md](docs/test-report.md) | 测试用例与结果 |
| [docs/ai-review.md](docs/ai-review.md) | AI 初稿、基线冲突与逐条审查结论 |
| [docs/pair-deploy-handoff.md](docs/pair-deploy-handoff.md) | 配对部署交接单 |
| [docs/known-limitations.md](docs/known-limitations.md) | 已知限制（上传目录、单实例、无 HTTPS 等） |

## 已知限制

- 上传封面存放在部署目录，重新部署会丢失（规避方式见 DEPLOY.md 5.1）。
- 登录限流计数在 JVM 内存中，多实例部署时按实例独立。
- 未实现邮件 / 短信通知与在线支付，评价不含图片。
- 演示账号口令为弱口令，仅限教学环境。
