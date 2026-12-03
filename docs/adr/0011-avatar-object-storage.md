# 头像走对象存储，URL 契约不变

头像文件从本机磁盘迁到火山引擎 TOS。**对小程序和 HTTP 接口完全透明**：
上传仍是 `POST /api/v1/users/avatar`，返回的仍是 `/uploads/xxx.png`，
数据库里存的也仍是这个相对路径。变化只在后端内部：

- 上传：`AvatarStorage.store` 用 TOS SDK `putObject`，对象 key 是 `uploads/<uuid>.<ext>`。
- 读取：`GET /uploads/<filename>` 由 `AvatarFileController` 从 TOS 取流返回；
  TOS 返回 404 时再回退 `backend/uploads/` 里的历史文件。

**为什么不让前端直连 TOS**：直连要把 TOS/CDN 域名加进小程序的 downloadFile
合法域名，接口就得返回绝对 URL，或者让前端再维护一份 TOS 域名配置；
换桶、换 CDN、加私有读都会牵动前端和数据库。后端代理后，桶可以保持**私有**，
AK/SK 只在后端，小程序只认 `BASE_URL + /uploads/...` 一个地址。

**为什么不改数据库**：库里存的是 URL 路径，不是存储实现。`/uploads/` 既能映射本地盘，
也能映射 TOS key，换存储不用写迁移、不用批量更新 `sys_user.avatar_url`。
老文件留在本地只读兜底，不会因为上线当天 TOS 还没同步就集体裂图。

**代价**：所有头像流量都经过后端，会占后端带宽和连接；头像上限 2MB，
当前规模可接受。TOS 故障时头像读取返回 `50303`，页面会退回首字母头像，不影响主流程。
上传失败也是 `50303`，不会静默退回本地盘。

**考虑过的替代方案**：

- 前端直连 TOS / CDN：少一层代理，但要改小程序域名白名单、接口返回绝对 URL，
  且桶必须公共读或发签名 URL；换域名会污染数据库里的地址。
- 继续用本地盘 + 持久卷：单机简单，但多实例仍然看不到彼此的文件，容器迁移也麻烦。
- 把旧文件批量迁到 TOS 并改库：最干净，但要一次性迁移脚本和回滚方案；
  当前老数据量很小，先保留只读兜底更稳。

**配置**：`app.tos.enabled/endpoint/region/bucket/access-key/secret-key/key-prefix`。
AK/SK 只能来自环境变量或本机 `backend/application-local.yml`，不进仓库。
