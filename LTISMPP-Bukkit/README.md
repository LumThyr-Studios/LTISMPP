# LTISMPP-Bukkit — LTI Game Studios SMP 插件（Paper / Bukkit 1.21.1）

把 LTI Game Studios 网站账号与 Minecraft 服务器（离线服）玩家绑定：
支持绑定码 `/bind`、进服欢迎/未绑定提示、`frozen` 封禁踢出、服务器上线/离线上报，
以及带服务器名称的事件驱动 + 定时心跳在线状态同步。

控制台输出名称为 **LTISMPP**，插件名为 **LTISMPP**，产物为 `build/libs/LTISMPP-Bukkit-1.1.0.jar`。

> 本目录是独立的同级项目（与 Forge 版 `../LTISMPP/`、独立 Fabric 版 `../LTISMPP-Fabric/` 并列）。
> 原来的 `LTISMPP/legacy-bukkit/` 已**整体移动到本目录的 [`legacy-bukkit/`](legacy-bukkit/)** 并原样保留，
> 只作历史对照，**不参与构建**。
> 真正参与构建的是本目录的 `src/`：它按当前 LTI SMPP 命名与协议把旧插件补齐成了一个
> 可直接编译、测试、部署的完整 Gradle Java 项目，行为与 Fabric / Forge 版保持一致。

## 1.1.0 更新内容

- 新增配置项 **`server-name`**（清理后的默认值为 `""`）：这台服务器在网站上的名称，必须是 1–64 个字符、
  无控制字符，并且与网站 `account/worker.js` 中 `MC_SERVER_PREVIEWS[].name` 完全一致。
- 新增 **服务器上线 / 离线上报** `ServerStatusService`：启动（`onEnable`）时上报一次
  `POST /api/mc/serveronline {"server":"<server-name>","status":"online"}`，
  关闭前（`onDisable`）上报一次 `{"server":"<server-name>","status":"offline"}`。
  离线上报会等待发送完成；顺序保证 `offline` 之后不会再有本服心跳到达 Worker。
- **心跳增加 `server` 字段**：`/api/mc/heartbeat` 请求体现在为
  `{"server":"<server-name>","players":[...],"count":N,"serverTime":...}`；
  网站可按服务器分别保存在线名单，`/api/mc/online` 返回的玩家会带 `server` 字段。
- `/ltimc reload` 支持服务器身份变更：改名 / 改 `api-base` / 改 `server-token` 会先上报旧名称
  `offline` 再上报新名称 `online`；名称与接口目标未变时不会重复上报 `online`；新名称无效时
  把旧名称置为 `offline` 并暂停上报，修正后 reload 即可恢复。详见[第六节](#六服务器上下线在线同步与线程模型)。
- `server-name` 无效（空字符串、超过 64 字符或含控制字符）时会记录明确警告，不发送上线/心跳请求
  （不会向 Worker 发送非法的 `server`）；`/bind`、绑定状态校验仍可正常使用。
- 版本号升至 **1.1.0**；测试从 24 个增加到 **33 个**，并新增真实 Paper 1.21.1 的上下线、
  心跳 `server` 字段、热重载改名与玩家分支回归验证（见第十一节）。

## 一、运行环境

| 组件 | 版本 / 说明 |
|------|-------------|
| 服务端 | **Paper 1.21.1**（本次用 build 133 实测；其它 Paper 1.21.x / 兼容分支未逐一实测） |
| 编译 API | `io.papermc.paper:paper-api:1.21.1-R0.1-SNAPSHOT`（`gradle.properties` 的 `paperApiVersion`） |
| Java | **21**（编译 toolchain、运行 Gradle 与运行服务端都是 JDK 21） |
| `plugin.yml` 的 `api-version` | `1.21` |
| 安装位置 | **仅服务端**：放进 `plugins/`；客户端无需安装任何东西 |
| 额外依赖 | 无。Gson、Adventure 等都由 Paper 服务端自带，不打进插件 jar |

## 二、目录结构

```text
LTISMPP-Bukkit/
├── build.gradle                         # Gradle 8.8 + java 插件 + Paper API + JUnit 5
├── settings.gradle                      # rootProject.name = LTISMPP-Bukkit
├── gradle.properties                    # Paper API 版本、Gradle 参数
├── .gitignore
├── README.md
├── src/main/
│   ├── java/com/ltigamestudios/mcbind/
│   │   ├── LTISMPPPlugin.java           # JavaPlugin 主入口（生命周期 / 心跳 / 异步任务 / 玩家状态处理）
│   │   ├── command/BindCommand.java     # /bind <code>
│   │   ├── command/ReloadCommand.java   # /ltimc reload + Tab 补全
│   │   ├── config/PluginConfig.java     # config.yml 快照读取与校验
│   │   ├── listener/JoinListener.java   # PlayerJoinEvent / PlayerQuitEvent
│   │   ├── service/BindingService.java  # /api/mc/bind、/api/mc/status
│   │   ├── service/HeartbeatService.java# /api/mc/heartbeat（带 server 字段，不依赖 Bukkit）
│   │   ├── service/ServerStatusService.java # /api/mc/serveronline（online / offline）
│   │   └── web/ApiClient.java           # JDK HttpClient + Gson
│   └── resources/
│       ├── plugin.yml                   # 插件描述、命令、权限节点
│       └── config.yml                   # 默认配置模板（UTF-8）
├── src/test/java/com/ltigamestudios/mcbind/
│   ├── config/PluginConfigTest.java
│   ├── service/BindingServiceTest.java
│   ├── service/HeartbeatServiceTest.java
│   ├── service/ServerStatusServiceTest.java
│   ├── web/ApiClientTest.java
│   └── support/TestApiServer.java       # 测试用本机模拟 Worker（JDK 自带 HttpServer）
└── legacy-bukkit/                       # 原样移来的旧 GMSSMPP 源码归档（不参与构建）
    ├── java/...                         # 旧式散放源码：java/com/gmgamestudios/mcbind/...
    └── resources/{plugin.yml,config.yml}
```

## 三、编译打包

要求 **JDK 21** 和已安装的 Gradle 8.8。首次构建需要联网，从 PaperMC Maven 仓库与 Maven Central 下载 Paper API 和 JUnit。
项目不附带 Gradle Wrapper，也不在 `gradle.properties` 中写死本机 JDK 路径；请把 `JAVA_HOME` 指向 JDK 21。

```bash
gradle clean build
```

- 产物：`build/libs/LTISMPP-Bukkit-1.1.0.jar`（只含插件类与资源，约 31 KB，不含依赖）。
- 单独跑单元测试：`gradle test`；报告在 `build/reports/tests/test/index.html`。
- 也可以直接用 IntelliJ IDEA 打开本目录（根 `build.gradle` 所在目录），等待 Gradle 同步后 Build。
- 源码编译与资源过滤显式使用 UTF-8；不同系统下 Gradle 测试 worker 的启动编码问题见总说明。

## 四、部署到服务器

1. 准备 **Paper 1.21.1** 服务端，使用 **Java 21** 启动。
2. 把 `build/libs/LTISMPP-Bukkit-1.1.0.jar` 放进服务端的 `plugins/` 目录。
   如果之前放过旧的 GMSSMPP 插件，请先移除，不要同时运行。
3. 启动服务器。控制台会打印 LTISMPP 横幅与 `LTISMPP enabled. API base: ...`，
   并自动生成 `plugins/LTISMPP/config.yml`。
4. **编辑 `plugins/LTISMPP/config.yml`**，确认以下几项（默认值如下）：

```yaml
server-token: ""
api-base: ""
server-name: ""
timeout-ms: 8000
heartbeat-seconds: 120
```

| 配置键 | 说明 |
|--------|------|
| `server-token` | 与自建网站后端约定的共享令牌，由部署者填写（读取时会 `trim`） |
| `api-base` | 自建网站后端的 API 根地址，由部署者填写，不带末尾斜杠（示例可填 `https://api.example.com`；读取时会自动去掉末尾 `/`） |
| `server-name` | **1.1.0 新增。** 这台服务器在网站上的名称，会作为 API 的 `server` 字段随上线/离线上报与心跳提交。读取时会 `strip`；必须是 1–64 个字符且不含 U+0000–U+001F / U+007F 控制字符（可以中文、可以含空格）。**必须与自建网站后端登记的名称完全一致**，否则网站的状态卡片可能对应不到这台服务器。默认值 `""`，部署者必须填写 |
| `timeout-ms` | HTTP 请求超时（毫秒）。小于 1000 会被视为无效并回退为默认值 **8000** |
| `heartbeat-seconds` | 在线心跳兜底间隔（秒）。小于 5 会被视为无效并回退为默认值 **120** |

5. 在游戏内（OP）或控制台执行 `/ltimc reload`，或直接重启服务器，使配置生效。
   热重载会重建 HTTP 客户端、重新读取配置，并按新的 `heartbeat-seconds` 重启定时心跳。

> **从 1.0.0 升级：** 已有的 `plugins/LTISMPP/config.yml` 不会自动重写；请在文件里手动加一行
> `server-name: "<服务器名>"`，然后 reload。若缺少这个键，插件会回退到清理后的默认值 `""`，
> 并视为无效；按上文填好名称后 reload 即可恢复上报。自建网站后端也必须登记同一个名称。
>
> `server-token` / `api-base` / `timeout-ms` / `heartbeat-seconds` 的语义与 Fabric / Forge 版
> `config/ltismpp.json` 的 `serverToken` / `apiBase` / `timeoutMs` / `heartbeatSeconds` 一一对应；
> `server-name` 是 1.1.0 新增项。Bukkit 版按平台习惯使用 `plugins/LTISMPP/config.yml` 与短横线键名，
> HTTP 端点、请求头、请求体与返回处理沿用网站 Worker 的同一套协议。

## 五、绑定流程（玩家视角）

1. 玩家登录网站 → Account → Minecraft Account → Generate Binding Code，
   拿到形如 `LTI-XXXXXX` 的绑定码（10 分钟有效，一次性）。
2. 玩家进入 MC 服务器，执行 `/bind LTI-XXXXXX`（绑定码会 `trim` 并转大写）。
3. 插件在后台线程把「游戏名 + 玩家 UUID + 绑定码」POST 给 Worker 的 `/api/mc/bind`。
4. Worker 校验绑定码 → 用玩家名重算离线 UUID 核对 → 写入绑定关系。
5. 玩家收到 `[LTI] Successfully bound to site account: <网站用户名>`；
   失败时收到 `Binding failed: <Worker 返回的错误>`。

进服时的绑定状态处理（`GET /api/mc/status?name=<name>&uuid=<uuid>`）：

| 状态 | 玩家收到的提示 | 控制台日志 |
|------|----------------|-----------|
| API 不可达 | 不发提示 | `Could not reach site API for player <name>: <error>`（WARN） |
| `bound == false` | 灰色 `Your Minecraft account is not linked to a site account yet.` | `<name> (unbound) joined.` |
| `status == "frozen"`（大小写不敏感） | 以红色原因 **踢出**：`Your account has been frozen. Contact support.` | `Kicked frozen player: <name>` |
| 已绑定且正常 | 绿色 `Welcome back! Linked as <role>.` | `<name> joined as <role> (site user: <username>)` |

`role` 缺失/为 `null` 时默认 `Member`；`status` 缺失/为 `null` 时默认 `active`；
`uuidMatch` 缺失/为 `null` 时默认 `true`（该字段在 `BindingService.StatusResult` 中保留，供后续联动使用）。

## 六、服务器上下线、在线同步与线程模型

### 服务器上线 / 离线上报（1.1.0 新增）

插件把配置的 `server-name` 作为 `server` 字段，在服务器生命周期里各上报一次：

- **启动（`onEnable`）**：在后台工作线程最先提交
  `POST /api/mc/serveronline {"server":"<server-name>","status":"online"}`，之后才排入 startup 心跳；
  单线程 FIFO 保证 `online` 先到 Worker。Worker 收到 `online` 会更新这台服务器的状态并清掉它的旧在线名单，
  所以先 `online` 再心跳，不会把刚上报的在线玩家清掉。
- **关闭（`onDisable`）**：取消定时心跳，丢弃队列里尚未开始的普通任务（心跳 / 绑定 / 状态查询等），
  把 `POST /api/mc/serveronline {"server":"<server-name>","status":"offline"}` 排在正在执行的那一个任务之后
  并 `shutdown()` 工作线程。主线程会等待工作线程结束（最长
  `max(5000, timeout-ms * 2 + 1000)` 毫秒，通常只需毫秒级）后才打印 `LTISMPP disabled.`。
  这样既保证离线上报真的发出去，也保证 `offline` 之后不会再有本服心跳到达 Worker（否则网站可能把玩家
  名单重新写回去）。Worker 收到 `offline` 会把服务器置为离线并清掉该服的在线名单。
- 控制台日志：成功为 `Server status [<name>] reported: online|offline (startup|shutdown|reload).`；
  失败（网络、403 token 错误、400 等）为 `Server status [<name>] report failed: ...: <原因>`（WARN）。
- **仅正常关服 / 插件 disable 能上报 offline**。服务器崩溃、进程被强杀、断网时来不及上报，网站会停留在
  最后一次 `online` / 心跳状态；这是 HTTP 上报的固有限制。
- **`server-name` 无效时**（读取后为空、超过 64 字符或含控制字符）：`onEnable` 记录 WARN
  `server-name is missing or invalid: ...`，不发送 `serveronline`，也不发送心跳（避免向 Worker 发送
  非法 `server` 或退回不带 `server` 的旧全局格式）；此时 `/bind`、进服绑定状态校验照常工作。
  修正 `config.yml` 后执行 `/ltimc reload` 即会自动补报 `online` 并恢复心跳/心跳定时器。
- **热重载与服务器身份**（`/ltimc reload`）：
  - `server-name`、`api-base`、`server-token` 都没变：**不会**重复发送 `serveronline online`，
    不打断当前服务器的在线状态，只换用新配置的服务对象并按新的 `heartbeat-seconds` 重启心跳。
  - `server-name` 改了（或 `api-base` / `server-token` 改了）：先用旧配置给旧身份上报 `offline`，
    再用新配置给新身份上报 `online`，随后心跳使用新名称。
  - 改成无效 `server-name`：先给旧身份上报 `offline`，记录警告并暂停上报；改回有效名称再 reload
    就会重新上报 `online` 并恢复心跳。
  - 只改 `timeout-ms` 或 `heartbeat-seconds` 不算身份变化，不会触发额外 `serveronline`。

### 在线名单同步（心跳带 `server`）

在线名单由事件即时驱动，并辅以定时心跳兜底：

- **服务器启动**：`onEnable` 提交 `online` 后的下一 tick 全量上报一次（触发标记 `startup`）。
- **玩家加入**（`PlayerJoinEvent`，`MONITOR`）：立即上报在线名单（`join:<name>`），随后异步查询绑定状态。
- **玩家下线**（`PlayerQuitEvent`，`MONITOR`）：延迟到下一 tick 再上报（`quit:<name>`），
  确保 Bukkit 的在线玩家集合已经移除该玩家。
- **定时心跳**：`onEnable` / 热重载时按 `heartbeat-seconds * 20` tick 的周期调度（`heartbeat`），
  首次在完整间隔之后触发；`onDisable` 时取消。

每次心跳 / 名单同步都带本服 `server-name`，只包含本服的在线玩家快照。网站 Worker 按 `server` 分别保存名单，
`/api/mc/online` 会给每个玩家返回 `server` 字段，Dashboard 用 `MC_SERVER_PREVIEWS[].name` 匹配。

线程模型：

- **服务器主线程**只做：收集在线玩家快照、执行回到主线程的回调（发消息/踢人）以及 `onDisable` 时等待
  工作线程把最后的 `offline` 发完。`syncOnlineStatus` 会检查调用线程必须是服务器主线程。
- 所有 HTTP 请求都在名为 **`LTISMPP-Worker`** 的单独单线程守护执行器（单线程 `ThreadPoolExecutor`，
  FIFO 队列）上**串行**执行，不会阻塞正常服务器 tick。
- 异步结果通过 Bukkit 调度器回到主线程再操作玩家；回调时会检查 `isEnabled()` 与 `player.isOnline()`，
  玩家在查询期间下线就不会再被发消息/踢出；插件禁用或服务器关闭时任务被安静丢弃。
- `onDisable` 的等待有上限：超时会 `shutdownNow()` 并记录 WARN；`/ltimc reload` 重建服务对象但保留同一个
  工作线程，已在队列里的请求使用它们入队时捕获的旧服务快照，新请求使用新配置。
- `serveronline` 与心跳共用这一个串行队列，因此到达 Worker 的顺序是确定的：启动时最先是
  `serveronline(online)`（随后是 startup `heartbeat`），运行期间是各次 `heartbeat`，
  关闭时 `serveronline(offline)` 是最后一条。

与网站 Worker 的 HTTP 协议（所有请求都带 `X-Server-Token: <server-token>` 与 `Accept: application/json`）：

| 用途 | 请求 | 请求体 / 查询参数 |
|------|------|-------------------|
| 服务器上线 / 离线（1.1.0） | `POST /api/mc/serveronline` | `{"server":"主服务器","status":"online"}` 或 `{"server":"主服务器","status":"offline"}`（`Content-Type: application/json`）；成功返回 `{ok:true, server, status, updatedAt}` |
| 在线心跳 / 进服 / 下线 / 启动同步 | `POST /api/mc/heartbeat` | `{"server":"主服务器","players":[{"name":"Steve","uuid":"<uuid>"}],"count":1,"serverTime":<epoch millis>}`（`Content-Type: application/json`）；`count` / `serverTime` 为原有附加字段，Worker 读取 `server` 与 `players` |
| 进服绑定状态校验 | `GET /api/mc/status?name=<urlencoded name>&uuid=<urlencoded uuid>` | 读取 `bound`、`role`、`status`、`uuidMatch`、`username` |
| 绑定 | `POST /api/mc/bind` | `{"name":"Steve","uuid":"<uuid>","code":"LTI-XXXXXX"}`（`Content-Type: application/json`）；成功时读取 `siteUsername` |

网站 `account/worker.js` 的 `isValidMcServerName` 规则：`server` 为字符串，`trim()` 后长度 1–64，
且不匹配 `/[\u0000-\u001F\u007F]/`。`serveronline` 的 `status` 只能是**小写** `online` 或 `offline`；
缺少或错误的 `X-Server-Token` 返回 403，缺字段 / 非法名称 / 非法 status 返回 400，插件会把 Worker 返回的
`error` 写进 WARN 日志。`ServerStatusService` 与 `HeartbeatService` 在发请求前也会校验 `server-name`，
无效时直接返回失败、不发 HTTP 请求。

网络错误、超时、非 JSON 响应不会抛出到主线程：`ApiClient` 返回 `status = -1` 的 `ApiResponse`
（超时/中断有可读错误信息），`BindingService` 把错误交给玩家提示或日志，`HeartbeatService` 返回 `false`，
`ServerStatusService.Result.success` 为 `false` 并带 `error`。
`api-base` 为空时不会发请求，直接返回 `api-base is not configured in plugins/LTISMPP/config.yml`。

## 七、命令与权限

| 命令 | 说明 | 权限节点 | 默认 |
|------|------|----------|------|
| `/bind <code>` | 绑定网站账号（仅玩家；无参数时显示用法） | `ltismpp.bind` | 所有玩家（`true`） |
| `/ltimc reload` | 热重载 `plugins/LTISMPP/config.yml` 并按新间隔重启心跳 | `ltismpp.admin` | OP（`op`；控制台拥有全部权限） |

- `/ltimc`（不带参数）或 `/ltimc <其它>` 显示 `Usage: /ltimc reload`；`/ltimc` 支持 Tab 补全 `reload`。
- 玩家没有 `ltismpp.admin` 时执行 `/ltimc reload` 会收到 `You don't have permission to do this.`。
- 控制台执行 `/bind` 会收到 `This command can only be run by a player.`。
- 旧插件的 `gmssmpp.bind` / `gmssmpp.admin` 已按 LTI 品牌改为 `ltismpp.bind` / `ltismpp.admin`；
  如果服务器有权限插件按旧节点授权，请把权限组里的节点一并改过来。

## 八、离线服 + AuthMe 的重要说明

本插件绑定的是「离线玩家名 + 由名字派生的离线 UUID」。

**离线服无法 100% 阻止冒名** —— 任何人都能把客户端名字改成某个已绑定玩家的名字进入服务器，
离线 UUID 也会随之匹配。因此强烈建议配合 AuthMe 类登录插件：

1. 用 AuthMe 让玩家进服必须登录（登录密码可与网站账号密码打通，或独立设置）。
2. 在玩家**完成登录之后**再做绑定校验，而不是在 `PlayerJoinEvent` 立即校验；
   可参考 `JoinListener` / `LTISMPPPlugin#checkPlayerAsync`，改为监听登录成功事件后再调用。

这样「绑定 + AuthMe 登录」形成双保险。本插件没有内置 AuthMe 集成，也没有在登录前阻塞进服。

## 九、预留的联动 hook

- **封禁联动**：`status == "frozen"` 时踢出玩家（已实现）。
- **权限同步**：`BindingService.StatusResult.role` 已经解析出来，可按角色通过 LuckPerms 的 Bukkit API
  分配权限组；扩展点在 `LTISMPPPlugin#handlePlayerStatus`（TODO，未实现）。
- **白名单联动**：如需「未绑定玩家无法进服」，可改为登录阶段阻塞式校验 + 缓存再放行（TODO，未实现）。
- `uuidMatch` 已保留在 `StatusResult` 中，便于扩展更严格的 UUID 一致性校验。

## 十、legacy-bukkit → 本项目的补齐与迁移对照

`legacy-bukkit/` 是原始旧插件源码归档，**未改动、不参与构建**；阅读或扩展本项目请看根 `src/`。

| 项目 | `legacy-bukkit/`（归档原样） | 本项目（`LTISMPP-Bukkit`） |
|------|------------------------------|-----------------------------|
| 工程结构 | 只有散放的 `java/` 与 `resources/`，没有构建脚本、wrapper、测试、README | 标准 Gradle Java 项目：`src/main/java`、`src/main/resources`、`src/test/java`、wrapper 8.8、JUnit 5 测试 |
| 包名 / 入口 | `com.gmgamestudios.mcbind.GMSSMPPPlugin` | `com.ltigamestudios.mcbind.LTISMPPPlugin` |
| 插件名 | `GMSSMPP` | `LTISMPP` |
| 管理命令 | `/gmmc reload` | `/ltimc reload`（另有 Tab 补全） |
| 权限节点 | `gmssmpp.bind` / `gmssmpp.admin` | `ltismpp.bind` / `ltismpp.admin` |
| 默认 `config.yml` | `heartbeat-seconds:` **空值**，其他缺省也没有兜底 | `heartbeat-seconds: 120`、`timeout-ms: 8000` 全部是可直接使用的完整值 |
| 配置校验 | 直接用原值，无下限回退 | `timeout-ms < 1000 → 8000`、`heartbeat-seconds < 5 → 120`；token/base `trim`、base 去末尾 `/`；非法类型/缺失值回退默认 |
| 服务器上下线 / 多服务器 | 旧版没有服务器身份概念，心跳是不带 `server` 的旧全局格式 | **1.1.0：** 新增 `server-name` 配置；启动 `serveronline(online)`、关闭前 `serveronline(offline)`、心跳带 `server` 字段；reload 改名先给旧名 `offline` 再给新名 `online` |
| 热重载 | 只替换 config/ApiClient，旧心跳任务的固定周期不会更新 | 重建服务对象 → 取消旧心跳并按新 `heartbeat-seconds` 重新调度，日志带 API base |
| 线程安全 | 异步任务里直接 `getServer().getOnlinePlayers()` / 遍历 `Player`，跨线程访问 Bukkit 状态 | 主线程收集不可变快照 → 单线程 `LTISMPP-Worker` 串行发 HTTP → 回调回主线程；主线程断言 |
| 关闭 / 下线竞态 | 无工作线程关闭逻辑；异步查询返回时玩家可能已下线仍 `sendMessage` / `kickPlayer` | `onDisable` 取消心跳、丢弃排队任务、把 `offline` 排在在途任务后并等待发完（超时才 `shutdownNow()`）；回调前检查 `isEnabled()`、`player.isOnline()`；调度器拒绝时忽略 |
| 文本 / 踢出 API | `ChatColor` 拼接、`kickPlayer(String)`（已废弃） | Adventure `Component` + `NamedTextColor`、`player.kick(Component)` |
| API 健壮性 | `api-base` 为空时会用相对路径构造 URI 并报错；网络异常只能得到 `HTTP -1`；JSON `null` 可能抛异常 | 空 base 明确提示且不发请求；网络异常转 `status=-1` 可读错误；线程被中断时恢复中断标记；显式 JSON `null` / 非对象响应都有默认处理 |
| 绑定状态解析 | `uuidMatch` 等字段遇 JSON `null` 可能抛异常 | 逐字段安全解析并带默认值（`Member` / `active` / `uuidMatch=true`） |
| 文档 | 无 | 本 README；测试与真机 smoke 结果见下节 |

> 旧归档里的 `GMSSMPP` 命名、旧命令与旧权限节点只存在于 `legacy-bukkit/` 中作为历史对照；
> 当前可部署的是根 `src/` 编译出来的 `LTISMPP-Bukkit-1.1.0.jar`。

## 十一、验证（2026-12-19，清理后的副本）

- 用 Gradle 8.8、JDK 21 执行 `gradle clean test build --rerun-tasks --no-build-cache` 成功；**33 个 JUnit 5 测试全部通过**，0 失败、0 错误、0 跳过。
- 产物 `build/libs/LTISMPP-Bukkit-1.1.0.jar` 为 Java 21 字节码（class major version 65），`plugin.yml` 版本展开为 `1.1.0`，`config.yml` 中 `server-token`、`api-base`、`server-name` 均为空字符串；仅包含项目自身类与资源，没有打包第三方 jar。
- 配置测试覆盖空默认值：`server-name` 为空时模板按无效处理，缺失键回退到空字符串；数值超时与心跳默认值、服务令牌和地址的规范化、名称边界规则仍保留测试覆盖。
- 此次未重新启动真实 Paper 服务端；验证产生的 `build/`、`.gradle/` 和日志已删除。

## 许可证

本项目采用 GNU General Public License v3.0 only（SPDX：`GPL-3.0-only`）授权，完整条款见仓库根目录的 [LICENSE](../LICENSE)。
