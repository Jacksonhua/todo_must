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

## 2. 凭据与环境变量

**凭据一律走环境变量，不进代码、不进 `application.yml`**（`AGENTS.md` §4）。
`application.yml` 里所有秘密项都是 `${XXX:}` 空默认值 —— 不设就是启动失败，而不是悄悄用某个写死的值。

### 2.1 本机：用 `application-local.yml`（推荐）

`backend/application-local.yml` **已被 `.gitignore` 排除**，专门放本机凭据。
`application.yml` 的 profile 默认值是 `dev,local`，Spring Boot 的默认配置搜索路径又包含
`file:./`，所以只要在 `backend/` 目录下启动，它就会被自动加载：

```yaml
# backend/application-local.yml
spring:
  datasource:
    password: "你的 MySQL 口令"

app:
  jwt:
    secret: "至少 32 字节的一串字符"     # 换掉它 = 所有人都要重新登录
  wx:
    secret: "微信公众平台 → 开发管理 → 开发设置 → AppSecret"
  tos:
    enabled: true
    endpoint: "tos-cn-beijing.volces.com"
    region: "cn-beijing"
    bucket: "你的桶名"
    access-key: "你的 AK"
    secret-key: "你的 SK"
    # 对象 key 前缀，和 /uploads/ 的 URL 前缀对应；一般不用改
    key-prefix: uploads/
```

> **为什么放在 `backend/` 而不是 `backend/src/main/resources/`**
> 放在 `resources/` 里会被 Maven **打进 jar** —— 那等于把凭据发到生产环境。
> 放在 `backend/`（工作目录）只被本地启动读到，永远不进构建产物。
>
> `application.yml` 里用 `spring.config.import` 同时试 `./application-local.yml` 和
> `./backend/application-local.yml`，所以**在 `backend/` 下启动和在仓库根目录启动都能读到**
> （IDEA 的运行配置工作目录可能不是模块目录）。
>
> 已验证：`jar tf` 里没有它；两个工作目录都能起；文件不存在且没有环境变量时**直接失败**
> （报 `未配置 app.jwt.secret，拒绝启动`），不会静默用别的值跑起来。

换机器、换微信号只改这一个文件。**不要**把它提交进 git。

### 2.2 或者：全部用环境变量

```powershell
# 数据库
$env:DB_HOST     = "127.0.0.1"
$env:DB_PORT     = "3306"
$env:DB_NAME     = "duotodo"
$env:DB_USER     = "duotodo"
$env:DB_PASSWORD = "你的 MySQL 口令"

# Redis
$env:REDIS_HOST     = "127.0.0.1"
$env:REDIS_PORT     = "6379"
$env:REDIS_PASSWORD = ""

# 微信小程序
$env:WX_APPID  = "wx你的AppID"
$env:WX_SECRET = "你的AppSecret"

# 头像对象存储（火山引擎 TOS）。AK/SK 是秘密。
$env:TOS_ENABLED    = "true"
$env:TOS_ENDPOINT   = "tos-cn-beijing.volces.com"
$env:TOS_REGION     = "cn-beijing"
$env:TOS_BUCKET     = "你的桶名"
$env:TOS_ACCESS_KEY = "你的 AK"
$env:TOS_SECRET_KEY = "你的 SK"

# JWT 密钥：至少 32 字节，否则应用【启动即失败】
$env:JWT_SECRET = "随便来32个字节以上的一串字符比如这样"
```

| 变量 | 用途 | 必填 |
|---|---|---|
| `DB_*` | MySQL 连接（只有 `DB_PASSWORD` 是秘密） | ✅ |
| `REDIS_*` | Redis 连接 | ✅ |
| `WX_APPID` | 小程序 AppID（**不是秘密**，前端 `project.config.json` 里本来就公开） | ✅ |
| `WX_SECRET` | AppSecret（**是秘密**） | ✅ |
| `JWT_SECRET` | 签发 JWT | ✅ **≥32 字节** |
| `TOS_ENABLED` | 是否启用对象存储，生产必须 `true` | ✅ |
| `TOS_ENDPOINT` / `TOS_REGION` / `TOS_BUCKET` | TOS 连接信息（不是秘密） | 启用时必填 |
| `TOS_ACCESS_KEY` / `TOS_SECRET_KEY` | TOS AK/SK（**是秘密**） | 启用时必填 |
| `WX_TEMPLATE_DAILY_ID` | 订阅消息模板 id（只有一个模板，日常与断卡共用） | 推送要真发时必填 |
| `SPRING_PROFILES_ACTIVE` | 默认 `dev,local`；**生产必须设 `prod`** | — |

> **TOS 桶权限**：后端用 AK/SK 读写，桶可以是**私有**的。
> 小程序不直接访问桶，而是访问后端 `/uploads/**`，所以不需要把桶设成公共读，
> 也不需要把 TOS 域名加进小程序的 downloadFile 合法域名。

> **怎么确认 AppSecret 是有效的**（不用真机，一条命令）：
> ```powershell
> curl.exe -s "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid=wx91271f406653953a&secret=你的Secret"
> ```
> 返回 `access_token` = 有效；返回 `{"errcode":40125}` = Secret 不对。
> 这一步能排掉一大半"登录失败"的误判 —— 后端报 `50301` 时先跑它。

> **重置数据库之后，换一个 `JWT_SECRET`。**
> 令牌里只有 `userId`，而 `sys_user.id` 是自增的 —— 库重来一遍，id 会从 1 重新发，
> 手机里那张旧令牌就可能对上**另一个人**的行。换密钥能让所有旧令牌立刻失效，
> 客户端收到 401 会自动重登，用户无感。同理：**生产和本地不要共用同一个密钥**。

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

## 5. 让别人也能打开（体验版）

> 这一段是**真机联调最容易卡住**的地方。
> 症状：你自己手机上好好的，把卡片分享给朋友，朋友点开是白屏 / 提示未上线 / 一直让你扫码。

### 5.1 先搞清楚四种"版本"

微信小程序同一个代码，有四种身份，**只有两种能被别人打开**：

| 版本 | 谁能打开 | 域名校验 | 分享卡片给别人能用吗 |
|---|---|---|---|
| **开发版**（开发者工具里点「预览」） | 只有扫码的那个人 | 可关 | ❌ 别人点开无效 |
| **真机调试** | 只有开发者自己 | 可关 | ❌ 别人点开无效 |
| **体验版** | **体验成员**（白名单） | 只有开了调试模式才免校验 | ✅ 体验成员可以 |
| **正式版**（提交审核并发布） | 所有人 | 强制 HTTPS 合法域名 | ✅ |

**关键认知**：分享卡片本身不携带"身份"。B 点开卡片时，微信是拿 **B 自己的身份**
去判断"这个人能不能打开这个小程序"，跟你从哪个版本分享出去**几乎无关**。

所以：
- 你从**开发版 / 真机调试**分享出去 → B 一定打不开，微信会让他去扫码 / 提示未上线
- 你从**体验版**分享出去，但 B 不在**体验成员**名单里 → 一样打不开

### 5.2 发布一个体验版（三步，每次改代码都要重做）

1. **上传代码** —— 开发者工具右上角「上传」，填版本号（比如 `1.0.3`）和备注
2. **设为体验版** —— [mp.weixin.qq.com](https://mp.weixin.qq.com) → 管理 → **版本管理** →
   找到刚上传的开发版 → 「选为体验版」
   > 页面上应该出现一个**体验版二维码**。看不到二维码 = 还没设成体验版，第 1 步没做对
3. **加体验成员** —— 管理 → **成员管理** → **体验成员** → 添加 → 输入 **B 的微信号**

> ⚠️ **体验成员 ≠ 项目成员**。
> - 「项目成员」= 能进开发者工具写代码的人
> - 「体验成员」= 能用体验版的人（名额按小程序认证状态给，几十个够小团队用）
>
> 加错到「项目成员」里，B 照样打不开。

**B 的微信号在哪看**：微信 → 我 → 点自己的头像 → 「微信号」那一行（不是昵称）。

### 5.3 让 B 的手机放行 `http://192.168.x.x:8080`

体验版默认**只允许 HTTPS 合法域名**。我们本地后端是 `http://192.168.1.4:8080`，
所以必须让 B 的手机也进入调试模式 —— 这不是"开发者专属功能"，任何体验成员都能开。

| 谁 | 做什么 |
|---|---|
| **B** | 用微信扫体验版二维码（或点 A 分享的卡片）进入小程序 |
| **B** | 右上角「···」→ **开发调试** → **打开调试** |
| **B** | 小程序会**自动重启**，重启后屏幕上出现一个绿色 `vConsole` 按钮 = 成功了 |
| **B** | 这时再点 A 分享的卡片，就能正常发请求了 |

> 如果「···」菜单里**没有「开发调试」**：
> 说明 B 打开的不是体验版（可能还是开发版卡片），或者 B 不是体验成员。

### 5.4 还有三个前提，缺一个都不行

1. **两台手机连同一个 Wi-Fi** —— `192.168.1.4` 是内网地址，B 用 4G 一定连不上
2. **后端真的在跑，且监听所有网卡** —— 电脑上 `http://192.168.1.4:8080/actuator/health`
   能返回 `{"status":"UP"}` 才算通（`127.0.0.1` 能通不代表局域网能通，可能是防火墙拦了）
3. **Windows 防火墙放行 8080** —— 第一次启动 Java 时会弹窗，**必须勾"专用网络"点允许**。
   当时点了"取消"的话，去「Windows Defender 防火墙 → 允许应用通过防火墙」里补上

### 5.5 排错顺序（按这个顺序查，不要跳）

```
B 点开卡片
├─ 提示"该小程序未上线" / 让你扫码
│   → B 不在体验成员名单里（§5.2 第 3 步），或你分享的不是体验版（§5.1）
├─ 打开了，但白屏 / 一直"加载中"
│   → 进「···」→ 开发调试 → 打开调试，重启后再看（§5.3）
├─ 打开了，提示"网络好像不太通"
│   → 后端没起，或不在同一个 Wi-Fi，或防火墙拦了（§5.4）
├─ 打开了，vConsole 里报 `url not in domain list`
│   → 调试模式没开成（§5.3）
└─ 打开了、能请求，但登录报 503
    → 后端的 WX_SECRET 没配或无效，见 §2（用一条 curl 就能验）
```

> 判断"请求到底发出去没有"的黄金法则：
> **vConsole / Network 面板里一条请求都没有 → 死在客户端（域名校验、调试模式没开）**；
> **有请求但红了 → 真的网络问题（IP 错、防火墙、后端没起）**。

### 5.6 怎么确认手机上跑的是**新包**（这一条能省掉一半的排查时间）

改完代码、手机上看起来"没生效"，九成是**包没更新**，不是代码错了。别靠猜：

1. **看「我的」页底部** —— 那里印着 `v1.0.5 · 2026-11-25 22:00`。
   跟 `miniprogram/config.js` 里的 `APP_VERSION` / `BUILD_TIME` 对不上，就是旧包。
   每次改完代码上传前，把这两个值改掉。
2. **看后端访问日志** —— `backend/target/tomcat-access.*.log`，里面记着**每个请求的来源 IP**。
   手机和电脑不是同一个 IP，一眼能分清哪条是手机发的：

   ```
   192.168.1.3  POST /api/v1/users/avatar   200     ← 手机（上传成功）
   192.168.1.3  GET  /api/v1/auth/me        200     ← 手机
   127.0.0.1    GET  /uploads/xxx.jpg       200     ← 电脑上的 curl，不算
   ```

   **手机压根没请求这张图 = 前端根本没发出去**（相对路径被当成包内文件、
   或者绑定的字段是空的），跟服务端、跟网络、跟防火墙都没关系。
   这时候别去查 Nginx、别去查防火墙 —— 去查包。

> 这个判断方式反过来也成立：**日志里有请求但状态码不对，才是后端/网络的问题。**

---

## 6. 两个微信号实测（完整剧本）

> 需要**两个真实的微信号**（A 和 B），各自在开发者工具/真机上登录。
> 一个人没法自己跟自己建关系。

### 6.1 建关系

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 我的 → 邀请一个人监督我 → 写目标「背单词」→ 生成邀请码 → 发给 B | 拿到一个邀请码 |
| **B** | 点开 A 的分享卡片 → 看到「A 想请你监督 TA」 | 落地页正常 |
| **B** | 点「接受并开启提醒」 | **弹出一次微信授权**（只弹这一次） |
| **B** | 授权后 | 关系建立，首页出现 A，额度 +1 |

### 6.2 打卡与推送

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 首页 → 去打卡 → 写心得 → **填下一个目标** → 完成打卡 | 提示"打卡成功" |
| **A** | — | 首页显示新的当前目标 + 到期日 |
| **B** | 微信 | **收到订阅消息**（点进去是事件详情） |
| **B** | 事件详情 → 写评论 → 评论并确认 | **弹一次授权**（这条事件没确认过） |
| **B** | — | 提示"已确认，还能提醒 N 次"，额度 +1 |

### 6.3 21:00 催促

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 不打卡，等 21:00（或临时把 cron 改早） | — |
| **B** | 微信 | 收到「还没完成」 |

> 快速验证：改 `application.yml` 的 `app.schedule.expiry-cron` 成 `0 */2 * * * ?`（每 2 分钟），
> 测完改回去。

### 6.4 改期

| 谁 | 做什么 | 预期 |
|---|---|---|
| **A** | 打卡页 → 今天真做不了，改期 → 选新日期 → 改到这一天 | 目标到期日变了 |
| **B** | — | **不会**收到微信推送（改期不消耗额度、不推送），但站内能看到 |

### 6.5 额度耗尽

| 谁 | 做什么 | 预期 |
|---|---|---|
| **B** | 把额度用完（不点确认） | 之后 A 打卡，B **收不到微信**，但站内有消息 |

---

## 7. 跑测试

```bash
cd backend
mvn -q verify                    # 单元 + 接口测试（不需要数据库）
mvn -q verify -Pintegration      # 集成测试（要真 MySQL，见 docs/todo.md）

cd ..
node miniprogram/test/index.js   # 前端测试（零依赖）
```

---

## 8. 常见问题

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
| **分享给朋友的卡片，朋友点开打不开** | 你分享的是开发版 / 真机调试版，或者朋友不在**体验成员**名单里 —— 见 §5 |
| **朋友能打开，但一直"加载中" / 白屏** | 体验版没开调试模式，`http` 内网地址被域名校验拦了 —— 见 §5.3 |
| **朋友打开了，请求全红** | 不在同一个 Wi-Fi，或 Windows 防火墙没放行 8080 —— 见 §5.4 |
| 登录报 `503` / `50301` | 后端 `WX_SECRET` 没配或无效 —— 先按 §2 那条 curl 验 Secret，再看 `application-local.yml` 有没有被加载 |
| 启动报「JWT secret 至少 32 字节」 | `application-local.yml` 没被加载（profile 里少了 `local`），或 `JWT_SECRET` 短了 |
| 头像不显示 | 服务端存的是相对路径 `/uploads/xxx.jpg`，前端渲染前必须过 `utils/url.js` 的 `absolute()`；先看 Network 里 `/uploads/...` 是不是 200 |
| 上传头像报 `50303` | TOS 没启用或配置不全（`TOS_ENABLED`、endpoint/region/bucket/AK/SK），或 TOS 调用失败。看后端日志里的 `上传头像到 TOS 失败` |
| 启动报「已启用 TOS 但未配置 …」 | `TOS_ENABLED=true` 但缺 endpoint/region/bucket/AK/SK —— 这是故意的，避免带着半套配置跑 |
| 老头像能看、新头像 404 | 新图写进了 TOS，但读的时候 TOS 返回 404 且本地也没有。检查 `app.tos.key-prefix` 和上传时的 key 是否一致 |

---

## 9. 重置开发数据（清空所有业务数据）

> 用完一次真实流程，想从零再走一遍的时候用。
> **会删掉所有用户、关系、目标、打卡、事件、评论、清单、留言 —— 不可恢复。**

### 9.0 先备份（别跳）

```powershell
# 口令用你自己的，不要写进任何提交的文件
$env:MYSQL_PWD = "你的 DB 口令"
"\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe" `
  -u duotodo -h 127.0.0.1 --default-character-set=utf8mb4 `
  duotodo > "$env:TEMP\duotodo-backup.sql"
```

要反悔就 `mysql -u duotodo duotodo < $env:TEMP\duotodo-backup.sql`。

### 9.1 先停后端

不然清理过程中可能刚好有请求写进来（尤其是 21:00 定时任务）。

### 9.2 删 MySQL 数据

**外键是 `RESTRICT`，必须从子表往父表删。** 顺序错了会报 `1451`。

```powershell
$env:MYSQL_PWD = "你的 DB 口令"
$sql = @"
DELETE FROM comment;
DELETE FROM goal_note;
DELETE FROM goal_item;
DELETE FROM event;        -- 必须排在 completion 之前：event 同时引用 goal 和 completion
DELETE FROM completion;
DELETE FROM goal;
DELETE FROM relation;
DELETE FROM invitation;
DELETE FROM sys_user;

ALTER TABLE sys_user    AUTO_INCREMENT = 1;
ALTER TABLE goal        AUTO_INCREMENT = 1;
ALTER TABLE completion  AUTO_INCREMENT = 1;
ALTER TABLE event       AUTO_INCREMENT = 1;
ALTER TABLE comment     AUTO_INCREMENT = 1;
ALTER TABLE goal_item   AUTO_INCREMENT = 1;
ALTER TABLE goal_note   AUTO_INCREMENT = 1;
"@
$sql | & "\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u duotodo -h 127.0.0.1 -D duotodo --default-character-set=utf8mb4
```

> **`flyway_schema_history` 一行都不要删。** 删了下次启动 Flyway 会以为库是空的，
> 从 V1 重新建表 → 表已存在 → 启动失败。

### 9.3 核对

```powershell
& "\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u duotodo -h 127.0.0.1 -D duotodo -e "
SET SESSION information_schema_stats_expiry = 0;
SELECT 'sys_user' t, COUNT(*) n FROM sys_user
UNION ALL SELECT 'relation', COUNT(*) FROM relation
UNION ALL SELECT 'goal', COUNT(*) FROM goal
UNION ALL SELECT 'flyway_schema_history（应保留 5 行）', COUNT(*) FROM flyway_schema_history;
SELECT TABLE_NAME, AUTO_INCREMENT FROM information_schema.TABLES
WHERE TABLE_SCHEMA='duotodo' AND AUTO_INCREMENT IS NOT NULL;"
```

期望：业务表全 `0`，`flyway_schema_history` 是 5，所有 `AUTO_INCREMENT` 都是 `1`。

> ⚠️ 不设 `information_schema_stats_expiry = 0` 会读到**缓存值**（比如还显示
> `sys_user` 的自增是 37），看起来像没生效。实际已经生效了。

### 9.4 删头像文件

新头像在 TOS，数据库里删了用户之后对象会成为孤儿。开发期可以直接在
TOS 控制台按前缀 `uploads/` 批量清理，或用 SDK/CLI 删；**不要**把 AK/SK 写进脚本提交。

历史遗留的本地文件（只读兜底）可以这样清：

```powershell
Get-ChildItem "backend\uploads" -File | Remove-Item -Force
```

### 9.5 清 Redis 里的登录态

```powershell
$cli = "C:\Program Files\Redis\redis-cli.exe"
& $cli KEYS "wx:session:*"          # 先看一眼
& $cli DEL (& $cli KEYS "wx:session:*")   # 删
& $cli DBSIZE                       # 应该变成 0
```

只删 `wx:session:*`（微信 `session_key`）。**不要用 `FLUSHALL`** ——
这台 Redis 可能还有别的项目在用。

> 限流计数（`ratelimit:*`）有 60 秒 TTL，自己不删也会过期。

### 9.6 起后端确认

```powershell
cd backend
mvn spring-boot:run
```

日志里应该**看不到任何 `Migrating schema`**（schema 已是最新），
并且 `/actuator/health` 返回 `{"status":"UP"}`。

---

### 9.7 排错

| 现象 | 原因 |
|---|---|
| `ERROR 1451 ... Cannot delete or update a parent row` | 删除顺序错了（子表没先删）。按 §9.2 的顺序来 |
| `ERROR 1452 ... Cannot add or update a child row` | 插入了挂到不存在父行的数据 —— 这是外键**在正常工作**，不是 bug |
| 清完自增还是 37 | `information_schema` 缓存。加 `SET SESSION information_schema_stats_expiry = 0` 再看 |
| 启动报 `Table 'xxx' already exists` / Flyway 想从 V1 重跑 | `flyway_schema_history` 被删了。恢复备份，或手工把历史表补回去 |
| 清完之后旧的登录态还能用 | Redis 里的 `wx:session:*` 没删（但用户已删，访问会 40101，前端会自动重新登录） |
### 9.8 只清「目标和关系」（保留用户）

测试时常见：想重走一遍建关系 → 打卡的流程，但不想重新注册账号。

**注意**：`completion` / `event` / `goal_item` / `goal_note` 都通过外键指向 `goal`，
所以**删 goal 必然把它们一起删掉** —— 这条链的打卡记录和事件会一起没。
想留历史就别删 goal。

```sql
-- 顺序不能变：从子表往父表删（外键是 RESTRICT）
START TRANSACTION;

DELETE FROM comment;      -- 引用 event
DELETE FROM goal_note;    -- 引用 goal
DELETE FROM goal_item;    -- 引用 goal
DELETE FROM event;        -- 引用 goal 和 completion，必须排在 completion 之前
DELETE FROM completion;   -- 引用 goal
DELETE FROM goal;         -- 引用 relation
DELETE FROM relation;     -- 引用 sys_user

COMMIT;
```

可选：自增回到 1（DDL 自带隐式提交，单独跑）

```sql
ALTER TABLE goal        AUTO_INCREMENT = 1;
ALTER TABLE completion  AUTO_INCREMENT = 1;
ALTER TABLE event       AUTO_INCREMENT = 1;
ALTER TABLE comment     AUTO_INCREMENT = 1;
ALTER TABLE goal_item   AUTO_INCREMENT = 1;
ALTER TABLE goal_note   AUTO_INCREMENT = 1;
```

清完之后：用户还在（能直接登录），关系没了（首页显示「还没有搭子」，可以重新邀请）。
`invitation` 里的旧邀请码还留着 —— 想让邀请也从头来，再 `DELETE FROM invitation;`。