# 本机工具与路径

> **单一来源。** 会话里发现的工具、路径、启动命令都记在这里。
> 新会话先看这个文件，不要重新全盘搜索。
> 执行中又发现了新工具，**顺手补一行**（位置 + 验证命令），下次就不用再问用户。

最后更新：2026-11-27

## 构建 / 运行

| 工具 | 位置 | 验证 | 备注 |
|---|---|---|---|
| JDK 17 | `C:\Program Files\Java\jdk-17` | `& "C:\Program Files\Java\jdk-17\bin\java.exe" -version` | 系统 `JAVA_HOME` 可能仍指向 JDK 8，**构建前必须临时改** |
| Maven 3.9.9 | `%TEMP%\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd` | `& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -v` | **不在 PATH**；`%TEMP%` 可能被清理，路径失效时问用户 |
| Node.js | PATH 上的 `node` | `node -v` | 前端测试用，无 npm 依赖 |

### 后端构建（2026-11-27 验证通过）

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-17'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
& "$env:TEMP\opencode\tools\apache-maven-3.9.9\bin\mvn.cmd" -q verify
```

> Maven 默认会用 JDK 8 启动，直接跑会编译失败。`JAVA_HOME` 和 `PATH` 两行都不能省。

> 默认 `mvn verify` **不需要 MySQL / Redis**：mapper SQL 测试跑在内存 H2 上。
> 只有 `-Pintegration` 那层才要真 MySQL（库 `duotodo_test`）。

### 前端测试

```powershell
node miniprogram/test/index.js
```

## 数据库 / Redis 客户端

| 工具 | 位置 | 验证 | 备注 |
|---|---|---|---|
| `mysql` | `C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe` | `& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" --version` | **不在 PATH** |
| `mysqldump` | 同上目录 `mysqldump.exe` | 同上 | 备份用 |
| `redis-cli` | `C:\Program Files\Redis\redis-cli.exe` | `& "C:\Program Files\Redis\redis-cli.exe" PING` | **不在 PATH**；应回 `PONG` |

> 这三个都是 2026-11-27 实测存在的完整路径。**不要再为找它们做全盘搜索。**

## 服务

| 服务 | 位置 / 端口 | 验证 | 备注 |
|---|---|---|---|
| MySQL 8.0.37 | 服务 `MySQL80`，`127.0.0.1:3306`，库 `duotodo` | `Get-Service MySQL80` | 账号 `duotodo`；密码在 `backend/application-local.yml`，**不记进仓库** |
| Redis 5.0.14 | 服务 `Redis`，`127.0.0.1:6379` | `Get-Service Redis` | 免密 |

## 还没记录的

- 微信开发者工具安装路径（真机预览 / 上传时可能需要）
- IDEA / VS Code 等编辑器路径

需要时给用户一条能复制的命令（如 `where.exe 程序名`），拿到输出后补进上表。
