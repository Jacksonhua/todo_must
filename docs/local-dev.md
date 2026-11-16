# 本地起服务

> 从零到"两个微信号互相监督"的一整套步骤。
> 后端：`backend/` · 前端：`miniprogram/`

---

## 0. 前置

| | 要求 | 本机现状 |
|---|---|---|
| JDK | **17+**（Spring Boot 3 要） | `C:\Program Files\Java\jdk-17` ✅ |
| Maven | 3.9+ | 需要装（我没动你的环境） |
| MySQL | 8.0 | `MySQL80` 服务已在跑 ✅（3306） |
| Redis | 5+ | `Redis` 服务已在跑 ✅（6379，免密） |
| 微信开发者工具 | 最新版 | 用于跑小程序 |

⚠️ **`JAVA_HOME` 现在指向 JDK 8**，构建前必须改：

```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

---

## 1. 建库建号

```sql
CREATE DATABASE duotodo      DEFAULT CHARACTER SET utf8mb4;
CREATE DATABASE duotodo_test DEFAULT CHARACTER SET utf8mb4;

CREATE USER 'duotodo'@'localhost' IDENTIFIED BY 'duotodo';
GRANT ALL ON duotodo.*      TO 'duotodo'@'localhost';
GRANT ALL ON duotodo_test.* TO 'duotodo'@'localhost';
FLUSH PRIVILEGES;
```

> 表结构**不用手动建** —— Flyway 会在应用启动时自动跑 `db/migration/V1__init.sql` ✓

---

## 2. 环境变量

**凭据一律走环境变量，不进代码、不进 `application.yml`**（`AGENTS.md` §4）。

```powershell
# 数据库
$env:DB_HOST     = "127.0.0.1"
$env:DB_PORT     = "3306"
$env:DB_NAME     = "duotodo"
$env:DB_USER     = "duotodo"
$env:DB_PASSWORD = "duotodo"

# Redis
$env:REDIS_HOST     = "127.0.0.1"
$env:REDIS_PORT     = "6379"
$env:REDIS_PASSWORD = ""

# 微信小程序
$env:WX_APPID  = "wx你的AppID"
$env:WX_SECRET = "你的AppSecret"

# JWT 密钥：至少 32 字节，否则应用【启动即失败】
$env:JWT_SECRET = "随便来32个字节以上的一串字符比如这样"
```

| 变量 | 用途 | 必填 |
|---|---|---|
| `DB_*` | MySQL 连接 | ✅ |
| `REDIS_*` | Redis 连接 | ✅ |
| `WX_APPID` / `WX_SECRET` | 微信 code2Session | ✅ |
| `JWT_SECRET` | 签发 JWT | ✅ **≥32 字节** |
| `WX_SUBSCRIBE_TEMPLATE_ID` | 订阅消息模板 id | 推送要真发时必填 |
| `SPRING_PROFILES_ACTIVE` | `dev` / `prod` | 默认 `dev` |

---

## 3. 起后端

```bash
cd backend
mvn -q verify          # 构建 + 测试 + 覆盖率门禁（不需要数据库）
mvn spring-boot:run    # 启动
```

启动后：
- `http://127.0.0.1:8080/actuator/health` → `{"status":"UP"}`
- Flyway 日志里应该看到 `Migrating schema to version 1` 和 7 张表建好

---

## 4. 起小程序

1. 微信开发者工具 → 导入项目 → 目录选 `miniprogram/`
2. **必做：详情 → 本地设置 → 勾选「不校验合法域名、web-view（业务域名）、TLS 版本以及 HTTPS 证书」**
   —— 不勾会报 `request:fail url not in domain list` 或
   `Cannot send network request to localhost`，而且 **Network 面板里看不到任何请求**
   （请求在离开开发者工具之前就被拦了）
   > `project.config.json` 里的 `urlCheck: false` 理论上是等价的，但**开发者工具的 UI 设置优先级更高**，
   > 存在用户目录里，会覆盖项目文件 —— 所以**必须手动勾**
3. **必做：配 AppID** —— `project.config.json` 的 `appid` 填你的真实 AppID
   （开发者工具里「详情 → 基本信息」也能改）。游客模式（`touristappid`）下 `wx.login` 不可用，
   登录请求根本发不出去
4. `miniprogram/config.js` 里改 `BASE_URL`：
   - **模拟器**：`http://127.0.0.1:8080`（默认就是）
   - **真机调试**：改成**电脑的局域网 IP**，比如 `http://192.168.1.4:8080`
     （手机访问不到 `127.0.0.1`；查 IP：PowerShell 里 `ipconfig`）
     后端默认监听所有网卡，**不用**改后端配置；手机和电脑要在同一个 Wi-Fi 下
5. `miniprogram/config.js` 里把 `SUBSCRIBE_TEMPLATE_ID` 填上（和后端一致）；
   留空的话前端会跳过订阅弹窗直接建关系（本地开发方便，但没有微信推送）
6. **后端要先起来**（§3），否则小程序会报"网络好像不太通"
7. 改完 `config.js` 要**重新编译**，否则跑的还是旧 bundle

---

## 5. 两个微信号实测（完整剧本）

> 需要**两个真实的微信号**（A 和 B），各自在开发者工具/真机上登录。
> 一个人没法自己跟自己建关系。

### 5.1 建关系

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 我的 → 邀请一个人监督我 → 写目标「背单词」→ 生成邀请码 → 发给 B | 拿到一个邀请码 |
| **B** | 点开 A 的分享卡片 → 看到「A 想请你监督 TA」 | 落地页正常 |
| **B** | 点「接受并开启提醒」 | **弹出一次微信授权**（只弹这一次） |
| **B** | 授权后 | 关系建立，首页出现 A，额度 +1 |

### 5.2 打卡与推送

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 首页 → 去打卡 → 写心得 → **填下一个目标** → 完成打卡 | 提示"打卡成功" |
| **A** | — | 首页显示新的当前目标 + 到期日 |
| **B** | 微信 | **收到订阅消息**（点进去是事件详情） |
| **B** | 事件详情 → 写评论 → 评论并确认 | **弹一次授权**（这条事件没确认过） |
| **B** | — | 提示"已确认，还能提醒 N 次"，额度 +1 |

### 5.3 21:00 催促

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 不打卡，等 21:00（或临时把 cron 改早） | — |
| **B** | 微信 | 收到「还没完成」 |

> 快速验证：改 `application.yml` 的 `app.schedule.expiry-cron` 成 `0 */2 * * * ?`（每 2 分钟），
> 测完改回去。

### 5.4 改期

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 打卡页 → 今天真做不了，改期 → 选新日期 → 改到这一天 | 目标到期日变了 |
| **B** | — | **不会**收到微信推送（改期不消耗额度、不推送），但站内能看到 |

### 5.5 额度耗尽

| 谁 | 做什么 | 预期 |
|---|---|---|
| **B** | 把额度用完（不点确认） | 之后 A 打卡，B **收不到微信**，但站内有消息 |

---

## 6. 跑测试

```bash
cd backend
mvn -q verify                    # 单元 + 接口测试（不需要数据库）
mvn -q verify -Pintegration      # 集成测试（要真 MySQL，见 docs/todo.md）

cd ..
node miniprogram/test/index.js   # 前端测试（零依赖）
```

---

## 7. 常见问题

| 现象 | 原因 |
|---|---|
| **Cannot send network request to localhost** | **Windows 系统代理开着**（Clash Verge 等）。开发者工具的渲染进程会把"连自己的本地代理"也交给系统代理，Clash 拒绝转发 localhost → 这句报错。<br/>**而且 Network 面板里一条请求都没有、8080 端口上一点连接都没有** —— 请求死在开发者工具内部，连 TCP 都没建。<br/>修：`Set-ItemProperty -Path 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Internet Settings' -Name ProxyEnable -Value 0`，然后**完全退出开发者工具再打开**。<br/>💡 **真机调试不受影响**（真机直连电脑的局域网 IP，不经过开发者工具的代理）—— 所以手机能用、模拟器不能用，就是这个原因 |
| 开发者工具 → 本地设置 里找不到「不校验合法域名」 | 新版 UI 位置变了。**关键是让模拟器能发请求**：关掉系统代理后，通常不用勾也能通。真机则完全不需要这个开关 |
| 启动报「未配置 app.jwt.secret」 | `JWT_SECRET` 没设或短于 32 字节 —— 这是**故意的**，弱密钥比不启动更糟 |
| 启动报「端口 3306 连接失败」 | `DB_*` 不对，或 MySQL 服务没起 |
| 微信弹窗不出现 | `SUBSCRIBE_TEMPLATE_ID` 没配（前端 `config.js`）→ 前端会跳过弹窗直接建关系 |
| 推送报 `47003` | 模板 id 或**字段名**和微信后台对不上 —— 看 `docs/todo.md` 的 P0 |
| 推送报 `43101` | 微信侧额度用完了（服务端计数偏高）→ 看 `docs/todo.md` 的技术债「额度对账」 |
| 小程序请求 404/域名非法 | 开发者工具没勾「不校验合法域名」，或 `config.js` 的地址错了 |
| 真机调试连不上 | 手机访问不到 `127.0.0.1` —— `config.js` 改成电脑的局域网 IP（`ipconfig` 查） |
