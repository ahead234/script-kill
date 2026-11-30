# 交付前审查记录

- 审查对象：雾灯剧场 · 剧本杀场次管理与预约系统（`script_kill`）
- 审查时间：2026-11-30
- 技术基线：JDK 8 + Tomcat 9.0.122 + MySQL 8 + Maven 3.8，`javax.*` 命名空间
- 审查方式：在干净克隆里执行命令，以命令输出为准，不凭记忆判断

## 1. 检查清单

| # | 检查项 | 判定 | 证据（命令 → 结果） |
| --- | --- | --- | --- |
| 1 | `README.md` 含简介、技术栈、功能、本地启动、`DEPLOY.md` 入口 | 通过 | 提交 `642dd32` 重写；`head -1 README.md` → `# 雾灯剧场 · 剧本杀场次管理与预约系统` |
| 2 | `DEPLOY.md` 可从零复现 | 通过 | 干净克隆 + 独立实例 18080 根路径七步走通（实验七表 7）；`bash deploy/verify.sh` 五项全过 |
| 3 | 分层结构完整，无“只在报告里存在”的文件 | 通过 | `git ls-files` 151 个；`*.java` 57、`*.jsp` 32；action/service/dao/model/filter/interceptor/util/web 八层齐备 |
| 4 | 数据库初始化脚本 | 通过 | `sql/schema.sql`（9 张表，`CREATE TABLE` 计数 9）、`sql/seed.sql`、6 个增量升级脚本 |
| 5 | 配对部署证据（README 设“配对部署验证”小节） | 部分 | 小节已建；我 → 搭档方向有实验六证据；搭档 → 我方向**待回执**，未写成“已成功” |
| 6 | 累计有意义提交 ≥ 15 | 通过 | `git rev-list --count HEAD` → 23；其中功能/修复/重构/perf 13 次、文档 7 次、合并 1 次、其余 2 次 |
| 7 | 无 Tomcat 10+ 依赖、无新命名空间包名 | 通过 | `grep -rn "jakarta" src pom.xml deploy Dockerfile docker-compose.yml sql` → 0 行；`grep -rn "tomcat-10\|10\.0\."` → 0 行 |
| 8 | 单元测试全绿 | 通过 | `mvn -B clean package` → `Tests run: 20, Failures: 0, Errors: 0` |
| 9 | 部署后健康检查 | 通过 | `curl .../health` → `status=UP`、`database=UP`、`contextPath=/script-booking-system` |
| 10 | 仓库无构建产物、崩溃转储、IDE 状态 | 通过 | 提交 `499a68e`：`.idea/`、`hs_err_pid*.log`、`replay_pid*.log` 解除跟踪 |

## 2. 本轮发现并修掉的问题

| # | 现象 | 影响 | 处理 | 提交 |
| --- | --- | --- | --- | --- |
| 1 | `README.md` 的内容是部署手册（首行 `# 部署文档`，末尾还指向 `../README.md`） | 克隆后第一眼看不到项目是什么、怎么跑；检查项 1 直接不通过 | 重写为项目首页；原文件独有的演示账号、图片持久化、安全检查清单并入 `DEPLOY.md`（新增 4.1 / 5.1 / 10 节） | `642dd32` |
| 2 | 登录接口无失败限制，可无限次试口令 | 弱口令 + BCrypt 慢哈希，既可能被撞库，也能被用来打满 CPU | 新增 `LoginThrottle`：按「账号 + IP」10 分钟 5 次失败锁 5 分钟，锁定期间不查库不校验；只在被锁那一刻写一条审计 | `595346b` |
| 3 | 会话超时后从深链接进登录，成功后只能落到角色首页 | 用户要自己再找一遍原来的页面 | 拦截器把目标地址记进 session，登录成功优先回跳；回跳参数做站内白名单校验，拒绝 `//host`、绝对 URL、反斜杠与换行 | `a87ff2c` |

另外两处小改：静态资源加缓存头（`56286e4`，`Cache-Control: public, max-age=86400`），
崩溃日志与 IDE 配置退出跟踪（`499a68e`）。

## 3. 未闭环项

- **搭档回执**：`docs/pair-deploy-handoff.md` 已交付，等待吴学孟回四件事（结果、环境版本、`verify.sh` 输出、遇到的问题）。
  回执到位前，README 的「配对部署验证」第三行保持“待回执”，不写成成功。
- **上传目录外置**：封面仍写在部署目录，重部署会丢（`DEPLOY.md` 5.1 已记录规避方式）。根治需要独立读取
  Servlet，本轮未做，列入 `docs/known-limitations.md`。
- **容器路线**：`docker-compose.yml` 配置完整但未实跑——本机 Docker 依赖 WSL2，`wsl.exe` 被安全策略禁用。

## 4. 提交分布

| 类型 | 次数 | 说明 |
| --- | --- | --- |
| feat | 7 | 房间、排期校验、改期、健康检查、配置外置、登录限流、登录回跳 |
| docs | 7 | 部署手册、AI 审查留痕、交接单、README 归位、本文件 |
| chore | 2 | 端口与口令外置、仓库降噪 |
| refactor / style / perf | 3 | 分层重构、只读字段样式、静态资源缓存 |
| 初始提交 | 1 | 项目骨架 |
| 合并 | 1 | 合并远端 `main` |
| 其他 | 2 | README 建立后删除重建（早期操作遗留，已保留历史不重写） |
