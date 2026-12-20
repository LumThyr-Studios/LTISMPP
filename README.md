# LTISMPP

LTISMPP 是一套面向自建网站账号系统的 Minecraft 服务端工具。同一个仓库里保存了三个独立实现，功能相同，分别运行在 Forge、Fabric 和 Paper 上：

- 把网站账号与 Minecraft 离线服玩家绑定；
- 玩家进服时查询绑定状态并显示欢迎语、未绑定提示，或踢出 `frozen` 玩家；
- 向网站后端上报在线玩家名单、服务器上线与离线状态。

三个项目都只包含 Minecraft 服务端代码和 HTTP 客户端，**不包含网站后端、数据库、登录页或绑定码生成页面**。要完整使用，需要在你自己的网站上实现本文约定的接口。项目采用 GPL-3.0-only，详见文末“[许可证](#许可证)”。

## 一、三个项目与运行环境

| 目录 | 平台 | 游戏与加载器 | Java | Gradle | 配置文件 |
|---|---|---|---|---|---|
| [LTISMPP](LTISMPP/) | Forge 服务端模组 | Minecraft 1.20.1 / Forge 47.4.28 | 17 | 8.8 | `config/ltismpp.json` |
| [LTISMPP-Fabric](LTISMPP-Fabric/) | Fabric 服务端模组 | Minecraft 1.20.1 / Fabric Loader 0.16.10 / Fabric API 0.91.1+1.20.1 | 17（Gradle 可用 17 或 21） | 8.14.3 | `config/ltismpp.json` |
| [LTISMPP-Bukkit](LTISMPP-Bukkit/) | Paper 服务端插件 | Minecraft **1.21.1** / Paper API 1.21.1 | 21 | 8.8 | `plugins/LTISMPP/config.yml` |

注意：

- `LTISMPP-Bukkit` 虽保留 Bukkit 目录名，但代码使用了 Paper 自带的 Adventure API，`api-version` 为 `1.21`，不能直接装到 1.20.1 或传统 Spigot 服务端。
- 三个项目都需要安装在**服务端**，客户端不需要安装。
- `LTISMPP-Fabric/legacy-fabric` 和 `LTISMPP-Bukkit/legacy-bukkit` 只是历史源码归档，不参与当前构建，不要部署。
- 仓库不附带 Gradle Wrapper；请先安装系统 Gradle，并把 `JAVA_HOME` 指向对应 JDK。

仓库根目录结构：

```text
LTISMPP/
├── README.md
├── LICENSE
├── LTISMPP/             # Forge 1.20.1
├── LTISMPP-Fabric/      # Fabric 1.20.1
└── LTISMPP-Bukkit/      # Paper 1.21.1
```

## 二、网络端口与调用方向

**本工具不会监听任何 TCP/UDP 端口，也不需要给 Minecraft 服务器开放新的入站端口。** 它只作为 HTTP 客户端，从 Minecraft 服务端主动访问你配置的 `apiBase`。

```text
Minecraft 服务端（Forge / Fabric / Paper）
        │  HTTPS 出站请求，默认 443；也可在 apiBase 中指定自定义 https 端口
        ▼
你自建网站的 API 前缀 apiBase
  ├─ POST /api/mc/bind
  ├─ GET  /api/mc/status
  ├─ POST /api/mc/heartbeat
  └─ POST /api/mc/serveronline
```

- Minecraft 服务端必须能解析并访问你填写的域名，放行对应的出站 HTTPS；如果使用自定义端口，直接写进 `apiBase`，例如 `https://api.example.com:8443`。
- 浏览器和游戏客户端都不会直接调用上述接口；它们由服务端模组/插件调用，因此不需要为这些接口配置 CORS。网站前端读取在线状态时，请调用你自己的站内接口，不要把 `X-Server-Token` 发给浏览器。
- `apiBase` 是不带末尾 `/` 的 API 根地址，可以带路径前缀，例如 `https://example.com`；模组会在其后拼接 `/api/mc/...`。
- 接口使用 HTTP，但生产环境必须使用 HTTPS，因为每次请求都会携带服务令牌。令牌保存在服务端配置文件中，请限制该文件的读取权限，不要提交到 Git。

## 三、部署流程

### 1. 准备网站后端

在部署模组前，网站后端至少要准备好：

1. 一个可访问的 HTTPS API 根地址，例如 `https://api.example.com`。
2. 一个服务令牌，例如用安全随机数生成的长字符串；配置到模组/插件的 `serverToken`，并让后端从环境变量或密钥管理读取。
3. 为每台 Minecraft 服务器登记一个唯一名称，例如 `survival-1`。该名称填入 `serverName` / `server-name`，后端保存在线名单时也以它区分服务器。
4. 实现本文第五节列出的四个端点。后端也可为每台服务器签发不同令牌，只需对应修改各服配置。

网站页面还需要一个**由网站登录态保护的绑定码生成流程**，例如登录后点击“生成绑定码”。这个生成接口只由你的网站自己调用，不属于模组请求协议。建议绑定码至少满足：高随机性、有有效期、一次性使用、数据库只存哈希、绑定成功后立即作废。

> **离线服安全提醒：** 离线模式下 UUID 可由玩家名推导，改名即可冒充已绑定玩家。绑定时后端应使用玩家名重新计算离线 UUID 并核对；生产服务器建议再配合 AuthMe 等登录模组，在玩家完成登录后再做绑定状态检查。当前代码只实现了进服后的异步检查，不是白名单门禁，也不是完整防作弊系统。

### 2. 构建

三个项目分别构建，不要在根目录直接运行 `gradle build`。首次构建需要联网下载对应加载器、Minecraft 和测试依赖。

```bash
# Forge（JDK 17，Gradle 8.8）
cd LTISMPP
gradle clean build

# Fabric（JDK 17 或 21，Gradle 8.14.3）
cd ../LTISMPP-Fabric
gradle clean test build

# Paper（JDK 21，Gradle 8.8）
cd ../LTISMPP-Bukkit
gradle clean test build
```

产物分别是：

- `LTISMPP/build/libs/LTISMPP-1.1.0.jar`
- `LTISMPP-Fabric/build/libs/LTISMPP-Fabric-1.1.0.jar`
- `LTISMPP-Bukkit/build/libs/LTISMPP-Bukkit-1.1.0.jar`

Forge 的 jar 会经过 `reobfJar` 重混淆，Fabric 的 jar 会经过 Loom `remapJar`，两者应使用最终构建出的生产 jar，不要只复制 `build/classes`。`build/`、`.gradle/` 等目录已被 `.gitignore` 忽略，不需要提交。

Windows 中文路径下如果 Gradle 测试 worker 报 `ClassNotFoundException: GradleWorkerMain`，这是 Gradle `@argfile` 编码问题，可只对当前命令临时使用：

```powershell
gradle "-Dorg.gradle.jvmargs=-Xmx2G -Dfile.encoding=GBK" test build
```

### 3. 安装到服务器

- **Forge：** 安装 Forge 1.20.1-47.4.28，把 `LTISMPP-1.1.0.jar` 放进服务端 `mods/`。
- **Fabric：** 安装 Fabric Loader 0.16.10 或更新版本，把 Fabric API 0.91.1+1.20.1 和 `LTISMPP-Fabric-1.1.0.jar` 一起放进服务端 `mods/`。
- **Paper：** 安装 Paper 1.21.1 并用 Java 21 启动，把 `LTISMPP-Bukkit-1.1.0.jar` 放进服务端 `plugins/`。

同一服务端不要同时安装多个实现或旧归档。

### 4. 填写配置

首次启动生成模板后正常停服，再编辑配置文件。仓库里的模板已清空令牌、地址和服务器名，必须由部署者填写。

Forge 与 Fabric 使用 `config/ltismpp.json`：

```json
{
  "serverToken": "<与服务端后端一致的共享令牌>",
  "apiBase": "https://api.example.com",
  "serverName": "survival-1",
  "timeoutMs": 8000,
  "heartbeatSeconds": 120
}
```

Paper 使用 `plugins/LTISMPP/config.yml`：

```yaml
server-token: "<与服务端后端一致的共享令牌>"
api-base: "https://api.example.com"
server-name: "survival-1"
timeout-ms: 8000
heartbeat-seconds: 120
```

| 含义 | JSON 键（Forge / Fabric） | YAML 键（Paper） | 默认值 | 说明 |
|---|---|---|---|---|
| 服务令牌 | `serverToken` | `server-token` | `""` | 每次请求放在 `X-Server-Token` 头中；读取时去首尾空白。 |
| API 根地址 | `apiBase` | `api-base` | `""` | 自建后端地址，不带末尾 `/`；读取时去首尾空白和末尾 `/`。 |
| 服务器名称 | `serverName` | `server-name` | `""` | 后端登记的本服名称，必须匹配；用于上下线报告和心跳。 |
| HTTP 超时 | `timeoutMs` | `timeout-ms` | `8000` | 毫秒；小于 1000 回退为 8000。 |
| 心跳周期 | `heartbeatSeconds` | `heartbeat-seconds` | `120` | 秒；小于 5 回退为 120。 |

`serverName` / `server-name` 的约定规则是去除首尾空白后长度 1–64、不含 U+0000–U+001F 和 U+007F 控制字符，中文和空格可用。Fabric 与 Paper 会在本地校验；Forge 只做 `trim()`，后端仍需自行校验。

**各实现对空名称和热重载的处理不同，务必注意：**

| 行为 | Forge | Fabric | Paper |
|---|---|---|---|
| `serverName` 为空 | 跳过 `serveronline` / `offline`；心跳仍发送并带 `"server":""` | 跳过 `serveronline` / `offline`；心跳省略 `server` 字段 | 视为无效，记录 WARN；暂停全部上下线与心跳，`/bind` 和进服状态查询仍可用 |
| `/ltimc reload` | 立即采用新配置、新地址、新周期；改名不会给旧名补发 `offline` | 地址、令牌、周期立即更新；运行中的服务器名仍使用启动时值，改名只警告，重启后生效 | 重建服务对象并重启心跳；若名称或接口目标变化，先给旧身份发 `offline`，再给新身份发 `online` |

Forge 修改服务器名时，建议先停服并确认旧身份在线记录已处理。

### 5. 命令与权限

先执行 `/ltimc reload`。如果改了 `serverName`，Fabric 必须重启才会采用新名称；Forge 建议直接安排重启。

| 命令 | 作用 | Forge / Fabric | Paper |
|---|---|---|---|
| `/bind <code>` | 提交绑定码 | 所有玩家 | 权限节点 `ltismpp.bind`，默认 `true` |
| `/ltimc reload` | 重载配置 | OP / 权限等级 2 | 权限节点 `ltismpp.admin`，默认 OP |

Forge 和 Fabric 的 `/bind` 没有单独的权限节点；Paper 支持权限插件覆盖默认节点。绑定码在后端生成，客户端只做去除首尾空白并转大写，不限定具体前缀。

### 6. 部署验收

1. 启动服务器，确认控制台出现 `LTISMPP` 启动横幅并生成配置；填好配置重载或重启后，后端应先收到 `online`，随后收到首次 `heartbeat`。
2. 在网站登录并生成绑定码，在游戏内执行 `/bind <code>`。成功时后端收到 `POST /api/mc/bind`，玩家收到绑定成功提示；失败时玩家看到后端 `error` 字段的内容。
3. 用已绑定、未绑定、`frozen` 三种账号进服，确认分别收到欢迎语、未绑定提示、被踢出。
4. 玩家下线、等待一次心跳、正常执行 `/stop`，确认后端依次观察到名单变化和最后的 `offline`。服务器崩溃或强杀时 `onDisable` 不执行，可能保留最后在线状态，后端可按自己的业务需要增加心跳超时清理。

## 四、HTTP 接口约定

### 通用规则

- 根地址：部署者配置的 `apiBase`；下表路径都相对于它。
- 所有请求都必须带 `X-Server-Token: <serverToken>` 和 `Accept: application/json`。
- 所有 POST 都带 `Content-Type: application/json` 和 UTF-8 JSON 请求体。
- 任何 `2xx` 被视为成功。失败时建议返回非 2xx 和 `{"error":"可读的错误信息"}`；客户端会把 `error` 用于日志或玩家提示。返回非 JSON 会导致部分路径按不可达处理，因此后端应始终返回 JSON。
- 用户提供的服务器名、角色名和错误信息进入游戏提示或日志，后端不要回显令牌、绑定码哈希、数据库信息等敏感内容。

### 1. `POST /api/mc/bind`

玩家执行 `/bind <code>` 时由游戏服务端调用。

请求：

```json
{"name":"Steve","uuid":"069a79f4-44e9-4726-a5be-fca90e38aaf5","code":"ABCD1234"}
```

`name` 为玩家名，`uuid` 为服务端取得的 UUID 字符串，`code` 为转大写的绑定码。成功返回示例：

```json
{"ok":true,"siteUsername":"alice"}
```

客户端只需要 `2xx`；成功提示会使用 `siteUsername`，缺失时显示通用站点账号文案。后端应校验：令牌正确；绑定码存在、未过期、未使用且与网站登录用户对应；`uuid` 与根据 `name` 重算的离线 UUID 一致；账号绑定唯一性符合你的规则。绑定与消费绑定码应放在同一个数据库事务中。

### 2. `GET /api/mc/status?name=<name>&uuid=<uuid>`

玩家进服时调用；`name`、`uuid` 由客户端做 URL 编码。返回示例：

```json
{"bound":true,"role":"Member","status":"active","uuidMatch":true,"username":"alice"}
```

| 字段 | 客户端默认值 | 用途 |
|---|---|---|
| `bound` | `false` | 是否已绑定。 |
| `role` | `"Member"` | 已绑定正常玩家进服时显示在欢迎语中的角色名。 |
| `status` | `"active"` | 当 `bound=true` 且值按大小写不敏感比较等于 `frozen` 时，玩家会被踢出。 |
| `uuidMatch` | `true` | 当前客户端只解析、不强制拦截；后端应自行保证匹配，或在响应中返回不可正常进入的结果。 |
| `username` | `null` | 网站用户名，写入服务端日志。 |

客户端处理分支：

- HTTP 非 2xx、非 JSON 对象或网络异常：记为不可达，只在控制台日志提示，不踢人、不发未绑定提示。
- `bound=false`：向玩家显示灰色“尚未绑定网站账号”的提示。
- `bound=true` 且 `status=frozen`：以红色原因踢出。
- 其他已绑定状态：显示 `Welcome back! Linked as <role>.` 并记录用户名。

这是进服时的异步检查，玩家在收到结果前可能已经进入服务器；如需严格白名单/登录门禁，需要自行扩展连接阶段逻辑或结合其他登录模组。

### 3. `POST /api/mc/heartbeat`

在服务器启动、玩家进服、玩家下线以及定时兜底时调用，上报的是**该服务器的完整在线快照**，不是增量列表。

```json
{
  "server": "survival-1",
  "players": [
    {"name": "Steve", "uuid": "069a79f4-44e9-4726-a5be-fca90e38aaf5"}
  ],
  "count": 1,
  "serverTime": 1781923200000
}
```

- `count` 等于 `players.length`；`serverTime` 是游戏服务端生成的 Unix 毫秒时间戳，仅供展示/辅助判断，不应作为安全凭据。
- Forge 即使 `serverName` 为空也会发送 `server: ""`；Fabric 名称为空时省略该字段；Paper 名称为空/无效时不会发送心跳，其他情况下总是带 `server`。
- 后端收到后应把该 `server` 的在线名单原子替换为这次 `players`，返回 `2xx`（例如 `{"ok":true}`）。后端应要求生产环境的 `server` 是非空且已登记的名称，并限制单次数组大小。在线名单不应由不可信客户端任意改名扩大。

### 4. `POST /api/mc/serveronline`

在服务器启动完成、正常关闭前以及 Paper 重载切换身份时调用。

在线：

```json
{"server":"survival-1","status":"online"}
```

离线：

```json
{"server":"survival-1","status":"offline"}
```

`status` 只接受小写 `online` 或 `offline`。后端收到 `online` 时把该服务器标为在线并清空旧名单，随后客户端会发首次心跳填入当前名单；收到 `offline` 时标为离线并清空名单。这个清理顺序是客户端启动时先排 `online` 再排心跳、关闭时停止新增心跳并处理完已有任务后才发 `offline` 的设计前提。成功可返回 `{"ok":true,"server":"survival-1","status":"online"}`，客户端主要检查 HTTP 状态码。

### 响应与错误约定

- 缺少或错误的令牌：返回 `403` 和 `{"error":"unauthorized"}`。
- 名称、状态、字段缺失或业务校验失败：返回 `400` 和 `{"error":"原因"}`；绑定码无效等可返回 `400`，频率限制可返回 `429`，服务异常返回 `500`。
- 校验令牌时应使用常量时间比较（框架提供的安全比较函数），令牌只放服务端环境变量，不返回给浏览器。
- 如果你希望网站前端展示“某玩家在线/在哪台服务器”，由网站自己的登录态接口读取数据库即可。`/api/mc/online` 之类的公开查询接口**不是模组要求**，由你的网站自行设计。

### 后端最小路由骨架（伪代码）

下面只表示各端点应完成的动作，省略数据库事务、限流和框架细节，不能直接当作完整生产实现：

```js
app.use(express.json({ limit: "256kb" }));
app.use("/api/mc", requireValidServerToken); // 校验 X-Server-Token，失败 403 {"error":"unauthorized"}

app.post("/api/mc/bind", async (req, res) => {
  const { name, uuid, code } = req.body ?? {};
  if (!validPlayer(name, uuid) || uuid !== offlineUuid(name)) {
    return res.status(400).json({ error: "invalid player identity" });
  }
  // 事务：查未过期未使用的 code → 标记已使用 → 写入/更新网站账号与 MC 玩家绑定
  const result = await bindByCode({ code, name, uuid });
  if (!result.ok) return res.status(400).json({ error: result.reason });
  return res.json({ ok: true, siteUsername: result.siteUsername });
});

app.get("/api/mc/status", async (req, res) => {
  const row = await findBindingByMc(req.query.name, req.query.uuid);
  if (!row) return res.json({ bound: false });
  return res.json({
    bound: true, role: row.role, status: row.status,
    uuidMatch: row.uuid === req.query.uuid, username: row.siteUsername
  });
});

app.post("/api/mc/heartbeat", async (req, res) => {
  const { server, players, count } = req.body ?? {};
  if (!validRegisteredServer(server) || !Array.isArray(players) || players.length !== count) {
    return res.status(400).json({ error: "invalid roster" });
  }
  await replaceOnlineRoster(server, players, Date.now()); // 原子替换该服名单
  return res.json({ ok: true });
});

app.post("/api/mc/serveronline", async (req, res) => {
  const { server, status } = req.body ?? {};
  if (!validRegisteredServer(server) || !["online", "offline"].includes(status)) {
    return res.status(400).json({ error: "invalid server status" });
  }
  await setServerStatusAndClearRoster(server, status, Date.now());
  return res.json({ ok: true, server, status });
});
```

其中 `offlineUuid(name)` 应按 Minecraft 离线模式规则计算：对 `OfflinePlayer:<name>` 的 UTF-8 字节取 MD5，按 UUID v3 设置版本和变体位；`bindByCode` 必须先验证绑定码有效期/一次性消费，再写绑定记录。网站上的绑定码生成页面应使用网站登录态和 CSRF 防护，绝不能只凭知道玩家名就为任意账号生成或绑定。

## 五、修改模组以契合自己网站的教程

### 原则：优先让后端适配现有协议

三个项目都只是客户端，最省维护成本的做法是在你的网站新增一个协议适配层，让后端接受本文第四节的路径、请求头和 JSON 字段。只要后端返回约定响应，就**不需要修改 Java 代码**，只需填 `serverToken`、`apiBase`、`serverName`。如果现有网站只是字段名或路径不同，也优先在 Web 框架路由层做转换。

如果网站已有不可更改的接口，才需要修改模组。三个项目没有共享库，业务代码是三份相近实现；改协议时要么三份同步改，要么明确只维护你要部署的那一种。

### 1. 修改接口路径、HTTP 方法和请求体

入口都在 `service` 包中：

| 目的 | Forge | Fabric | Paper |
|---|---|---|---|
| 绑定、状态查询 | [BindingService.java](LTISMPP/src/main/java/com/ltigamestudios/mcbind/service/BindingService.java) | [BindingService.java](LTISMPP-Fabric/src/main/java/com/ltigamestudios/mcbind/service/BindingService.java) | [BindingService.java](LTISMPP-Bukkit/src/main/java/com/ltigamestudios/mcbind/service/BindingService.java) |
| 心跳 | [HeartbeatService.java](LTISMPP/src/main/java/com/ltigamestudios/mcbind/service/HeartbeatService.java) | [HeartbeatService.java](LTISMPP-Fabric/src/main/java/com/ltigamestudios/mcbind/service/HeartbeatService.java) | [HeartbeatService.java](LTISMPP-Bukkit/src/main/java/com/ltigamestudios/mcbind/service/HeartbeatService.java) |
| 上下线 | [ServerStatusService.java](LTISMPP/src/main/java/com/ltigamestudios/mcbind/service/ServerStatusService.java) | [ServerStatusService.java](LTISMPP-Fabric/src/main/java/com/ltigamestudios/mcbind/service/ServerStatusService.java) | [ServerStatusService.java](LTISMPP-Bukkit/src/main/java/com/ltigamestudios/mcbind/service/ServerStatusService.java) |
| HTTP 传输与解析 | [ApiClient.java](LTISMPP/src/main/java/com/ltigamestudios/mcbind/web/ApiClient.java) | [ApiClient.java](LTISMPP-Fabric/src/main/java/com/ltigamestudios/mcbind/web/ApiClient.java) | [ApiClient.java](LTISMPP-Bukkit/src/main/java/com/ltigamestudios/mcbind/web/ApiClient.java) |

`BindingService.bind` 和 `status` 里直接拼路径与 JSON；`HeartbeatService.report` 组装 `players/count/serverTime`；`ServerStatusService` 负责 `online/offline`。如果只是改字段名，在对应 `JsonObject body` 的 `addProperty` / `add` 处改；改路径就改 `client.post(...)` / `client.get(...)` 的字符串。`ApiClient` 只负责 `apiBase + path`、超时、请求头、HTTP 发送和把响应尽量解析为 `JsonObject`，通常不要在这里写业务判断。

### 2. 修改鉴权头

当前每个 `ApiClient.authedBuilder(...)` 添加：

```java
.header("X-Server-Token", config.getServerToken())
```

如果自己的网站使用 `Authorization: Bearer <token>`，就在三个 `ApiClient` 中改为：

```java
.header("Authorization", "Bearer " + config.getServerToken())
```

`config.getServerToken()` 已经来自服务端配置，不要把令牌写入源码或发给浏览器。若使用 HMAC 签名、多把令牌或刷新令牌，改 `authedBuilder` 并保留 `Accept` 等公共头即可；同时修改 `src/test` 中对应请求头断言。

### 3. 修改返回数据映射

`BindingService.status` 解析 `bound`、`role`、`status`、`uuidMatch`、`username`，`bind` 读取 `siteUsername`。若后端改成例如 `{"linked":true,"title":"Admin","state":"frozen","siteName":"alice"}`，应改 `BindingService` 的字段名，并保持 `StatusResult` 内部语义不变。`handlePlayerStatus`（Forge/Fabric 在 `LTISMPPMod`，Paper 在 `LTISMPPPlugin`）根据 `reachable/bound/status/role` 决定提示或踢出；要改角色权限逻辑、踢出文案、欢迎语，就改对应主类方法。

注意当前代码**不强制检查 `uuidMatch`**，也没有在玩家在线期间持续轮询封禁状态。如果你的站点依赖更强的身份校验或实时封禁，应在后端 status 里直接返回 `bound=false` / `status=frozen`，或自行扩展 `handlePlayerStatus` 及定时任务。

### 4. 修改心跳/上下线语义或新增配置项

- 心跳结构在 `HeartbeatService.report`；如果后端希望不同字段，改这里并同步调整 `ServerStatusService` 与主类生命周期调用。
- JSON 配置字段在 Forge/Fabric 的 `config/ModConfig`，Bukkit 在 `config/PluginConfig`；Bukkit 默认模板在 `src/main/resources/config.yml`。新增字段时同时修改这些类、示例配置和测试。不要把真实令牌或私网地址写回默认模板。
- 要改服务器名称、地址规则，优先改 `normalize*` / `isValidServerName`；要改命令或权限，改 `command/` 下类以及 Paper 的 `plugin.yml`、Fabric 的 `fabric.mod.json`。

### 5. 一个具体的字段适配示例

假设你的网站只有：

```http
POST https://api.mysite.com/v1/minecraft/link
Authorization: Bearer <网站发放给 Minecraft 服务端的令牌>
Content-Type: application/json

{"player":{"name":"Steve","id":"<uuid>"},"linkCode":"ABCD1234"}
```

成功返回 `{"ok":true,"displayName":"alice"}`。则需把 `BindingService.bind` 的请求体改成：

```java
JsonObject player = new JsonObject();
player.addProperty("name", name);
player.addProperty("uuid", uuid);
JsonObject body = new JsonObject();
body.add("player", player);
body.addProperty("linkCode", code);
ApiClient.ApiResponse resp = client.post("/v1/minecraft/link", body);
```

再把成功分支读取的字段从 `siteUsername` 改为 `displayName`，把 `ApiClient` 的鉴权头改为上文的 `Authorization`。`status`、`heartbeat`、`serveronline` 也要按你的实际接口做同样的路径、字段和响应适配；不要把同一个旧协议路径当成已经适配。以上是 Forge 的示意，Fabric 和 Paper 的对应类要同步修改。不要修改 `legacy-*` 归档来部署。

### 6. 测试与打包

1. 更新 `LTISMPP-Fabric/src/test`、`LTISMPP-Bukkit/src/test` 里 mock 服务器断言（Forge 当前没有单元测试）。
2. 分别运行 `gradle test build`；Forge 至少运行 `gradle clean build`。确认产物是重新映射/重混淆后的 `build/libs/*.jar`。
3. 先在测试服务器验证登录、绑定、解绑、重复绑定、过期码、错误令牌、状态查询和正常停服；再检查后端日志不包含完整令牌或绑定码。
4. 不要把 `build/`、`.gradle/`、真实配置文件或密钥提交到仓库。

## 六、常见问题

- **启动日志说 `api-base` 未配置或连接失败：** 检查 `apiBase` 是否为空、是否带末尾斜杠、域名和协议是否正确，以及服务器是否能出站访问该 HTTPS 地址。
- **后端一直返回 403：** 比较配置文件里的令牌与后端环境变量；配置文件读取时只去除首尾空白，中间字符必须完全一致。
- **启动后没有 `online` 或心跳：** 先检查 `serverName` / `server-name` 是否为空或非法。Forge/Fabric 留空时的兼容行为、Paper 留空时直接暂停上报的差异见第三节配置表。
- **玩家进服没有被踢出：** 检查 `bound` 是否为 true、`status` 是否严格为 `frozen`（大小写不敏感），以及状态接口是否为 2xx JSON。
- **热重载后名称没变：** Fabric 的服务器名固定到重启；Forge 改名不会自动旧名下线；Paper 则实现旧名 `offline` → 新名 `online`。
- **Paper 插件为何不能运行在 1.20.1：** 它按 Paper 1.21.1 API 和 Java 21 编译，并使用了 Adventure 组件；1.20.1 请用 Forge 或 Fabric 版。

## 许可证

本项目采用 **GNU General Public License v3.0 only**（SPDX：`GPL-3.0-only`）授权，完整条款见 [LICENSE](LICENSE)。Forge 的 `mod_license` 与两个 Fabric 元数据中的 `license` 已设为 `GPL-3.0-only`。Paper 的 `plugin.yml` 没有许可证字段，以仓库根目录的 LICENSE 和本说明为准。
