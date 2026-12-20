# LTI SMPP — LTI Game Studios SMP 模组（Forge 1.20.1）

把 LTI Game Studios 网站账号与 Minecraft 服务器（离线服）玩家绑定，
支持绑定展示、在线状态同步、服务器上线/离线上报，以及封禁联动（`frozen` 踢出；白名单/权限联动预留 hook）。

控制台输出名称为 **LTISMPP**。

当前版本 **1.1.0**（MC 1.20.1 / Forge 47.4.28）：新增服务器上线/离线上报、
`serverName` 配置项，以及心跳的 `server` 字段。

> 本项目最早是 Bukkit/Paper 插件，之后重写为 Fabric 服务端模组；
> 现已在 **Minecraft 1.20.1 + Forge 47.4.28** 上重写为 **Forge 服务端模组**。
> 原 Fabric 版已迁出为独立的 [`LTISMPP-Fabric`](../LTISMPP-Fabric/) 项目，
> 原 Bukkit 版也已迁出为独立的 [`LTISMPP-Bukkit`](../LTISMPP-Bukkit/) 项目；
> 两者均不参与本目录的 Forge 构建。

## 一、运行环境

| 组件 | 版本 |
|------|------|
| Minecraft | 1.20.1 |
| Forge | 47.4.28（`mods.toml` 要求 `[47.4.28,)`） |
| Java | 17（编译 toolchain 与运行 Gradle 的 JVM 均为 JDK 17） |
| 安装位置 | **仅服务端**；客户端无需安装（`displayTest="IGNORE_SERVER_VERSION"`） |
| 不再需要 | Fabric Loader、Fabric API |

## 二、目录结构

```
LTISMPP/
├── build.gradle                        # ForgeGradle 6 + MC 1.20.1 + Forge 47.4.28
├── settings.gradle                     # 插件仓库（MinecraftForge Maven / Gradle Plugin Portal）
├── gradle.properties                   # 版本与模组元数据
└── src/main/
│   ├── java/com/ltigamestudios/mcbind/
│   │   ├── LTISMPPMod.java             # @Mod 主入口（启动横幅 + 上下线/心跳 + 命令/事件注册）
│   │   ├── command/BindCommand.java    # /bind <code>
│   │   ├── command/ReloadCommand.java  # /ltimc reload
│   │   ├── config/ModConfig.java       # config/ltismpp.json 读取
│   │   ├── listener/JoinListener.java  # 进服/下线事件（PlayerLoggedIn/OutEvent）
│   │   ├── service/BindingService.java # 绑定业务封装
│   │   ├── service/HeartbeatService.java # 在线心跳上报（带 server 字段）
│   │   ├── service/ServerStatusService.java # 开服 online / 关服 offline 上报
│   │   └── web/ApiClient.java          # HTTP 客户端（JDK HttpClient + Gson）
│   └── resources/
│       ├── META-INF/mods.toml          # Forge 模组元数据
│       └── pack.mcmeta
```

## 三、编译打包

要求 JDK 17 和已安装的 Gradle 8.8。首次构建需要联网下载 ForgeGradle 6、Forge 47.4.28
和 Minecraft 1.20.1（ForgeGradle 会自动做反混淆/反编译准备）。

项目不附带 Gradle Wrapper，也不在 `gradle.properties` 中写死本机 JDK 路径。
请把 `JAVA_HOME` 指向 JDK 17，或由 CI 提供 JDK 17 工具链。

```bash
gradle clean build
```

产物：`build/libs/LTISMPP-1.1.0.jar`（`jar` 后自动执行 `reobfJar` 重新混淆，
得到的是可直接放进生产服务端 `mods/` 的 Forge 模组，不是开发环境 jar）。

说明：

- 构建使用 Forge 官方映射 `official / 1.20.1`（Mojang 命名），不再使用 Yarn。
- 也可以用 IntelliJ IDEA 直接打开根目录，等待 Gradle 同步完成后点 Build。
- 想快速试跑开发服务器，可执行 `gradle runServer`
  （首次需要先在生成的 `run/eula.txt` 里接受 EULA）。
- Fabric 版是同级目录的独立 Gradle 项目：`../LTISMPP-Fabric/`（`settings.gradle`
  没有包含它）；其 `legacy-fabric/` 只保存迁出时的原始归档快照。
  Bukkit 版同样位于同级目录的 `../LTISMPP-Bukkit/`。

## 四、部署到服务器

1. 服务器安装 **Forge 1.20.1-47.4.28**（`mods/` 目录由 Forge 提供）
2. 把 `build/libs/LTISMPP-1.1.0.jar` 放进服务器的 `mods/` 目录
3. 启动服务器，模组会打印 `LTISMPP` 横幅并生成 `config/ltismpp.json`
4. **编辑 `config/ltismpp.json`**，确认以下配置：

```json
{
  "serverToken": "",
  "apiBase": "",
  "serverName": "",
  "timeoutMs": 8000,
  "heartbeatSeconds": 120
}
```

- `serverToken`：与自建网站后端约定的共享令牌，默认空字符串，由部署者填写
- `apiBase`：自建网站后端的 API 根地址，默认空字符串，**不带末尾斜杠**；示例可填 `https://api.example.com`
- `serverName`：服务器名称（1-64 个字符、不能含控制字符，中文可以），
  **必须与自建网站后端登记的名称完全一致**；
  开服/离线上报与心跳里的 `server` 字段都使用它。默认值为 `""`，部署前需填写。
- `timeoutMs`：HTTP 超时（毫秒，小于 1000 会回退为 8000）
- `heartbeatSeconds`：心跳兜底间隔（秒，最小 5；小于 5 会回退为 120）

5. 执行 `/ltimc reload` 或重启服务器使配置生效

配置路径与原有 JSON 字段不变。如果旧文件里没有 `serverName`，模组会按清理后的默认值 `""`
读入并写回 `config/ltismpp.json`，部署前请填好该字段并确认与自建网站后端登记的名称一致。
如果把 `serverName` 显式留空：模组会跳过 `serveronline` 上报（控制台给出警告），
心跳仍然照常发送，但 `server` 字段为空字符串，后端会走旧版兼容逻辑
（这些玩家不会显示「所在服务器」）。
注意 `mods/` 中不要同时放旧 Fabric 版的 LTISMPP jar。

## 五、绑定流程（玩家视角）

1. 玩家登录网站 → Account → Minecraft Account → Generate Binding Code
   （拿到形如 `LTI-XXXXXX` 的绑定码，10 分钟有效，一次性）
2. 玩家进入 MC 服务器，执行 `/bind LTI-XXXXXX`
3. 模组在后台线程把「游戏名 + UUID + 绑定码」提交给 Worker
4. Worker 校验绑定码 → 用玩家名重算离线 UUID 核对 → 写入绑定关系
5. 绑定成功，玩家收到成功提示；网站上也会显示绑定的 MC 账号

## 六、在线状态同步（事件驱动）

在线状态由 Forge 事件即时驱动，并辅以定时心跳兜底。

### 服务器上线 / 离线上报（1.1.0 新增）

对应 Worker 的 `POST /api/mc/serveronline`，请求体 `{"server": "<serverName>", "status": "online" | "offline"}`：

- **开服**（`ServerStartedEvent`）：服务器启动完成后上报一次 `online`。
  Worker 收到 `serveronline` 会同时清空该服务器的旧在线玩家名单，所以模组**先**把
  `online` 排入后台单线程队列，**再**排入 `startup` 心跳，保证顺序为
  `online` → 在线名单心跳，不会刚清空又被旧心跳写回。
- **关服前**（`ServerStoppingEvent`）：提交一次 `offline` 并等待请求完成
  （有超时上限，默认 `timeoutMs` 的 4 倍 + 2 秒，至少 10 秒），避免进程立刻退出导致
  离线状态没发出去。`offline` 与心跳共用同一个单线程 `LTISMPP-Worker` 队列，
  因此它一定排在所有已提交心跳之后；进入关闭流程后也不会再发起新的心跳。
- 每次开服、每次关服各只上报一次（热重载不会重复上报）；`offline` 成功写入后，
  网站上该服务器以及它的在线玩家立即下线。

### 在线名单心跳

- **玩家加入**（`PlayerEvent.PlayerLoggedInEvent`）：立即上报在线名单，并异步查询绑定状态
  （`frozen` 时踢出；未绑定/欢迎消息与原逻辑一致）
- **玩家下线**（`PlayerEvent.PlayerLoggedOutEvent`）：Forge 在玩家真正移出在线列表
  **之前**触发该事件，因此模组把这次上报排到**下一 tick 开始**
  （`TickEvent.ServerTickEvent` 的 `START` 阶段）再收集快照，确保在线列表已不含该玩家
- **定时心跳**（`TickEvent.ServerTickEvent` 的 `END` 阶段）：每隔 `heartbeatSeconds` 秒
  全量上报一次，纠正任何不一致；请求体新增 `server` 字段（值为 `serverName`），
  每台服务器只上报自己的在线玩家
- **服务器启动**（`ServerStartedEvent`）：启动完成后立即全量上报一次（`startup`）

心跳请求体示例：

```json
{
  "server": "主服务器",
  "players": [{"name": "Steve", "uuid": "xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"}],
  "count": 1,
  "serverTime": 1797689590991
}
```

所有 HTTP 请求都在名为 `LTISMPP-Worker` 的单独守护后台线程串行执行，不会阻塞服务器主线程；
主线程只负责收集在线名单快照和把回调派发回服务器线程。
关服时的 `offline` 是唯一会等待结果的请求（在 `ServerStoppingEvent` 中同步等待，上限见上）。
心跳、同步、绑定状态获取、上线/离线上报等动作会在控制台打印提示日志（前缀 `LTISMPP`）。

## 七、命令与权限

| 命令 | 说明 | 权限 |
|------|------|------|
| `/bind <code>` | 绑定网站账号 | 所有玩家 |
| `/ltimc reload` | 热重载 `config/ltismpp.json` | OP（permission level 2） |

Forge（原版）没有 Bukkit 那种权限节点系统，规则与原 Fabric 版保持一致：

- 原来的 `gmssmpp.bind`（默认所有人）→ 直接对所有人开放
- 原来的 `gmssmpp.admin`（默认 OP）→ `source.hasPermission(2)`（OP / 控制台）

如需更细的权限，可接入 LuckPerms 的 Forge API 再做一层判断。

## 八、离线服 + AuthMe 的重要说明

本模组绑定的是「离线玩家名 + 由名字派生的离线 UUID」。

**离线服无法 100% 阻止冒名** —— 任何人都能把客户端名字改成某个已绑定玩家的
名字进入服务器，且离线 UUID 也会随之匹配。因此强烈建议配合 AuthMe 类登录模组：

1. 用 AuthMe 让玩家进服必须登录（登录密码可与网站账号密码打通，或独立设置）
2. 在玩家完成登录后再做绑定校验（可参考 `JoinListener`，改为监听登录成功事件）

这样「绑定 + AuthMe 登录」形成双保险。

## 九、预留的联动 hook

`LTISMPPMod.checkPlayerAsync` / `JoinListener` 里已经预留：

- **封禁联动**：`status == "frozen"` 时踢出玩家（已实现）
- **权限同步**：拿到 `role` 后，可通过 LuckPerms 的 Forge API 分配权限组（TODO）
- **白名单联动**：如需要「未绑定玩家无法进服」，可在登录阶段改为阻塞式校验 + 缓存；

## 十、Fabric → Forge 迁移对照

| 项目 | Fabric 版（[`LTISMPP-Fabric`](../LTISMPP-Fabric/)） | Forge 版（本目录） |
|------|----------------------------------|------------------------|
| 构建插件 | Fabric Loom 1.10.5（Kotlin DSL） | ForgeGradle 6（Groovy DSL） |
| Gradle 版本 | 8.14.3 | 8.8（Forge MDK 47.4.28 配套） |
| 模组元数据 | `fabric.mod.json` | `META-INF/mods.toml` + `pack.mcmeta` |
| 入口 | `DedicatedServerModInitializer#onInitializeServer` | `@Mod("ltismpp")` 构造方法 |
| 映射 | Yarn `1.20.1+build.10` | `official / 1.20.1`（Mojang） |
| 命令注册 | `CommandRegistrationCallback` | `RegisterCommandsEvent` |
| 玩家加入 | `ServerPlayConnectionEvents.JOIN` | `PlayerEvent.PlayerLoggedInEvent` |
| 玩家下线 | `ServerPlayConnectionEvents.DISCONNECT` | `PlayerEvent.PlayerLoggedOutEvent` + 下一 tick 队列 |
| 定时心跳 | `ServerTickEvents.END_SERVER_TICK` | `TickEvent.ServerTickEvent`（`END`） |
| 启动同步 | `ServerLifecycleEvents.SERVER_STARTED` | `ServerStartedEvent` |
| 玩家/服务端类型 | `ServerPlayerEntity` / `MinecraftServer` | `ServerPlayer` / `MinecraftServer` |
| 文本/颜色 | `Text` / `Formatting` | `Component` / `ChatFormatting` |
| 命令类型 | `CommandManager` / `ServerCommandSource` | `Commands` / `CommandSourceStack` |
| 配置目录 | `FabricLoader#getConfigDir` | `FMLPaths.CONFIGDIR` |
| 配置文件 | `config/ltismpp.json` | 路径不变；1.1.0 新增 `serverName` 字段 |
| 依赖 | Fabric Loader 0.16.10 + Fabric API 0.91.1 | Forge 47.4.28（无其他模组依赖） |
| 产物 | `LTISMPP-Fabric-1.0.0.jar` | `LTISMPP-1.1.0.jar`，构建时 `reobfJar` 重新混淆 |
| 项目位置 | 同级目录 `../LTISMPP-Fabric/` | 本目录 `src/` |

业务层（`ModConfig`、`ApiClient`、`BindingService`、`HeartbeatService`）与独立的 Fabric 版
保持相同的配置格式、HTTP 端点（`/api/mc/heartbeat`、`/api/mc/status`、`/api/mc/bind`）、
请求头和返回处理，仅把平台相关的事件、命令、文本与日志 API 换成 Forge/官方映射版本。

**1.1.0 新增**（本目录的 Forge 版）：`serverName` 配置项、`/api/mc/serveronline` 的
开服 `online` / 关服前 `offline` 上报，以及 `/api/mc/heartbeat` 的 `server` 字段。

## 十一、验证

清理后的副本于 2026-12-19 用 Gradle 8.8（JDK 17）执行 `gradle clean build` 成功，生成重混淆后的 `build/libs/LTISMPP-1.1.0.jar`。产物元数据为 `modId="ltismpp"`、`version="1.1.0"`，Minecraft 调用已重新混淆，jar 仅包含项目自身类与资源。

清理默认值后，开服 `online` / 关服 `offline` 会因 `serverName` 为空而跳过，心跳仍会发送空的 `server` 字段。本项目没有自动化测试；此次未重新启动真实 Forge 服务端。验证产生的 `build/` 和 `.gradle/` 已删除。

## 许可证

本项目采用 GNU General Public License v3.0 only（SPDX：`GPL-3.0-only`）授权，完整条款见仓库根目录的 [LICENSE](../LICENSE)。
