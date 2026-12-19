# CampusFlow 本地运行与后续开发指南

这份指南写给在本机继续维护项目的同学。项目已经完成「校园社区」模块，并配置好两种本地运行方式：

| 模式 | 地址 | 数据库 | 启动脚本 |
| --- | --- | --- | --- |
| MySQL 模式 | http://127.0.0.1:8087/ | 本机独立 MySQL 8 实例，端口 3316，库名 `campusflow` | `start-mysql.cmd` |
| H2 演示模式 | http://127.0.0.1:8086/ | 项目自带 H2 文件数据库，`instance/demo` | `start-demo.cmd` |

两个 `.cmd` 都在项目根目录，双击即可。脚本会自动重新编译并启动服务；**同一时间只运行一种模式**，正在运行时不要再次双击，否则会因端口占用或 jar 被占用而失败。要切换模式时，先关闭启动后留下的黑色窗口（或在窗口里按 `Ctrl+C`），再双击另一个脚本。

> 目前本机已经创建好 `.env`、`instance/mysql`、`instance/demo` 和 `instance/live`。这些都在 `.gitignore` 中，不会被提交到 GitHub。

## 1. 打开源码

项目目录：`E:\web\Web-main`

本机已安装 IntelliJ IDEA 和 VS Code，可以直接打开：

```powershell
# IntelliJ IDEA（推荐，Spring Boot 项目）
idea64.exe E:\web\Web-main

# 或者 VS Code
code E:\web\Web-main
```

也可以在开始菜单打开 IntelliJ IDEA → **Open** → 选择 `E:\web\Web-main` → 等待 Maven 索引完成。项目 SDK 使用 JDK 17 或更新版本（本机当前 Java 27 可正常编译运行）。

重点源码位置：

| 想改什么 | 文件 |
| --- | --- |
| 社区后端接口、校验、权限 | [Community.java](../src/main/java/org/campusflow/Community.java) |
| 社区前端页面与交互 | [community.js](../src/main/resources/static/community.js) |
| 左侧导航、路由、登录框架 | [app.js](../src/main/resources/static/app.js)、[ui.js](../src/main/resources/static/ui.js) |
| 全站与社区样式 | [style.css](../src/main/resources/static/style.css) |
| 数据表结构（含 `community_*` 表） | [schema.sql](../src/main/resources/schema.sql) |
| 项目总说明 | [README.md](../README.md) |
| 校园社区交付说明与截图 | [campus-community.md](campus-community.md) |

## 2. 启动与重新编译

### 双击启动（适合自己查看）

- 双击项目根目录的 `start-mysql.cmd`：自动启动 3316 的 MySQL（如果还没运行）和 8087 应用。
- 双击 `start-demo.cmd`：启动 8086 的 H2 演示模式，不需要 MySQL。

脚本内部调用 `start.ps1 -Build` / `start.ps1 -Demo -Build`，因此**修改 Java、JS、CSS 后重新双击脚本即可看到最新效果**。如果本次窗口正在运行，请先关掉它。

### 用终端启动

Windows 可能禁止直接运行 `.ps1`，用下面带 `-ExecutionPolicy Bypass` 的方式即可：

```powershell
# MySQL 模式（8087），先编译再启动
powershell -NoProfile -ExecutionPolicy Bypass -File E:\web\Web-main\start.ps1 -Build

# H2 演示模式（8086）
powershell -NoProfile -ExecutionPolicy Bypass -File E:\web\Web-main\start.ps1 -Demo -Build
```

只想在已经编译好的情况下启动，可以去掉 `-Build`。

> 注意：不带 `-Demo` 且没有 `-Build` 时，启动的是现有 jar，不会包含你刚改的源码。开发时请用上面的 `.cmd`（它带 `-Build`）或者手动运行 `mvn package` 后再启动。

手动编译命令（项目根目录执行）：

```powershell
cd E:\web\Web-main
mvn --batch-mode --no-transfer-progress -DskipTests package
```

### 登录账号

- **MySQL 模式**的初始密码在 `instance\live\setup\school-1-initial-accounts.tsv` ～ `school-5-initial-accounts.tsv`，每次初始化 MySQL 演示库时生成。
- **H2 演示模式**的初始密码在 `instance\demo\setup\school-*-initial-accounts.tsv`。
- 学校管理员登录入口：`/school-admin`；平台管理员登录入口：`/platform`（账号 `platform-admin`，首次密码来自本机 `.env` 的 `CAMPUSFLOW_PLATFORM_PASSWORD`）。

## 3. 数据库

### 查看 MySQL 数据

MySQL 8 客户端在 `C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe`。账号 `campusflow`、端口 3316，密码在项目根目录 `.env` 的 `CAMPUSFLOW_DB_PASSWORD` 中。

```powershell
& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' --protocol=TCP --host=127.0.0.1 --port=3316 --user=campusflow --password --default-character-set=utf8mb4 campusflow
```

按提示输入密码后可以执行：

```sql
SHOW TABLES LIKE 'community_%';
SELECT id, user_id, LEFT(body, 30), state, created FROM community_posts ORDER BY created DESC;
SELECT kind, title, seen FROM community_notifications ORDER BY created DESC LIMIT 10;
```

也可以用 MySQL Workbench 或 IDEA 的 Database 工具连接：

```text
Host: 127.0.0.1
Port: 3316
User: campusflow
Database: campusflow
Password: 看 E:\web\Web-main\.env 的 CAMPUSFLOW_DB_PASSWORD
```

### 停止本机独立 MySQL（一般不用手动停）

```powershell
& 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqladmin.exe' --protocol=TCP --host=127.0.0.1 --port=3316 --user=root shutdown
```

下次运行 `start-mysql.cmd` 时，`start.ps1` 会自动重新启动 `instance\mysql` 下的 MySQL。`instance\mysql.log` 是它的日志。

### 数据表

- 新表定义追加在 `src/main/resources/schema.sql`，应用每次启动都会为每所学校执行 `CREATE TABLE IF NOT EXISTS`。
- 新增表不需要手动建库；但**修改已存在表的列**（比如改字段类型）不会自动迁移，需要自己 `ALTER TABLE`，或者只在演示数据可丢时重建本机 `instance\mysql` / `instance\demo`。
- `instance/`、`.env`、`target/`、`.idea/` 都被 `.gitignore` 忽略，不要把本机数据库、密码和临时文件提交到 GitHub。

## 4. 以后的开发方式

1. 用 IntelliJ IDEA 打开 `E:\web\Web-main`。
2. 要改社区功能，先从 [community.js](../src/main/resources/static/community.js) 找到对应页面，再从里面调用的 `/api/community/...` 接口到 [Community.java](../src/main/java/org/campusflow/Community.java) 定位后端。
3. 改完代码后，重新双击 `start-mysql.cmd`（或 `start-demo.cmd`）即可自动编译并启动。
4. 浏览器打开对应地址，登录后按 [campus-community.md](campus-community.md) 的验收步骤测试。
5. 提交到 GitHub 时，**永远不要直接推 `main`**；等确定小组仓库和分支名后，把改动提交到自己的分支（例如 `feature/campus-community`）。

### 前端如何工作

前端没有 npm 构建，全部是浏览器原生 ES Module：

- `app.js` 负责登录后的 hash 路由（`#community/...`）和整体外壳。
- 路由 `#community` 进入 `community.js` 的 `communityView()`，内部再按 `#community/following`、`#community/post/...`、`#community/user/...`、`#community/notices`、`#community/messages/...`、`#community/reports` 分发到不同页面。
- 请求统一用 `ui.js` 的 `api()` / `post()`，写操作自动带 `X-CSRF-Token`。
- 用户内容渲染前都要过 `h()` 做 HTML 转义，不要直接把用户输入拼进 `innerHTML`。

### 后端如何工作

- Spring Boot 3 项目，接口是 `@RestController`，通过 `Db` 组件访问 `JdbcTemplate`；`SchoolSql.scoped()` 自动处理每所学校的表名前缀，所以不要在 SQL 里硬编码学校前缀。
- 登录用户从 `access.actor(request)` 取，管理员接口用 `access.role(request, "admin")`。
- 所有异常用 `throw bad("提示")` / `forbidden()` / `Problem` 返回统一 JSON `{ "error": "..." }`。
- 新增/修改查询时请同时考虑 H2 演示模式与 MySQL 模式；社区模块两边都验证过。

## 5. 常见问题

| 问题 | 处理 |
| --- | --- |
| 双击脚本提示无法加载 `start.ps1` / 禁止运行脚本 | 用根目录的 `.cmd` 启动，或在终端用 `powershell -NoProfile -ExecutionPolicy Bypass -File ...` |
| 页面打不开或端口被占用 | 检查是不是已经启动过：先关掉之前的黑色启动窗口；或先打开 http://127.0.0.1:8087/ / http://127.0.0.1:8086/ 看是否已在运行 |
| 8087 提示数据库连接失败 | 等待几秒后刷新；确认 `instance\mysql` 存在、`instance\mysql.log` 没有报错；重新双击 `start-mysql.cmd` 会尝试自动拉起 MySQL |
| 改了代码但页面没变化 | 重新运行带 `-Build` 的 `.cmd` 或 `start.ps1 -Build`；浏览器强制刷新 `Ctrl+F5` |
| 登录密码不对 | H2 模式看 `instance\demo\setup\`，MySQL 模式看 `instance\live\setup\` 下的 `school-*-initial-accounts.tsv` |
| 想把项目给别人 | 只提交 Git 中的源码；不要提交 `.env`、`instance\`、`target\`。对方需要自己创建 `.env` 并初始化自己的 MySQL/H2 数据 |
