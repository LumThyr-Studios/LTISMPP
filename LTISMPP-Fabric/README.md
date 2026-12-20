# LTISMPP-Fabric — LTI SMPP 的 Fabric 服务端模组

把 LTI Game Studios 网站账号与 Minecraft 服务器（离线服）玩家绑定起来，提供绑定码提交、
在线状态同步、服务器上线/离线状态与所在服务器展示，以及已绑定的封禁账号踢出。
当前版本：**1.1.0**。本目录是**独立的 Fabric Gradle 项目**，
可以直接用命令行或 IntelliJ IDEA 构建、测试和打包。

- Minecraft：**1.20.1**
- 加载器：**Fabric Loader 0.16.10**（模组声明 `>=0.16.10`）
- 依赖：**Fabric API 0.91.1+1.20.1**
- Java：**17**（Gradle 运行可使用 JDK 17 或 21）
- 运行环境：**仅服务端**（`environment: server`）
- 模组 ID：`ltismpp`；控制台名称：`LTISMPP`

> `legacy-fabric/` 是从原 Forge 仓库迁出时保存的归档快照，仅作对照参考，
> 不参与本目录的 Gradle 构建。当前维护的源码、测试、构建脚本和文档都在项目根目录。

## 功能

- `/bind <code>`：玩家提交网站生成的一次性绑定码；请求在后台线程执行，结果回到服务器主线程反馈。
- `/ltimc reload`：OP（permission level 2）热重载 `config/ltismpp.json`，重建 HTTP 客户端和业务对象；
  `serverName` 的改动需要重启服务器才生效，运行中继续使用启动时登记的名称。
- **服务器上线/离线**（1.1.0）：`SERVER_STARTED` 时上报一次 `online`，`SERVER_STOPPING` 时同步上报一次
  `offline`。启动顺序是「先 online，再首次心跳」，避免旧在线名单残留；关闭前会取消排队中的心跳、
  等待在途请求结束，再在服务器线程完成 offline 上报，确保关闭后网站不会仍显示在线。
- **服务器归属**（1.1.0）：心跳附带配置的 `server` 字段，网站按服务器分别保存在线名单；
  未配置 `serverName` 时保持旧版无 `server` 心跳格式，但不会发送 online/offline。
- **进服**：立即上报在线名单，并异步查询绑定状态——未绑定给提示，`frozen` 踢出，正常显示角色欢迎语。
- **下线**：排入服务器任务队列，在在线列表更新后同步在线名单。
- **心跳兜底**：按配置的秒数全量上报在线快照；启动完成后也立即上报一次。
- **配置自举**：首次启动生成 `config/ltismpp.json`；缺失或非法数值会回退默认值并写回规范化结果。
- 常规 HTTP 请求由独立守护线程 `LTISMPP-Worker` 串行执行，不占用服务器 tick 线程；
  只有关闭时的 offline 上报在主线程同步等待，这是为了在进程退出前确保请求已经发出。

## 目录结构

```text
LTISMPP-Fabric/
├── build.gradle.kts                         # Fabric Loom 1.10.5、依赖、测试与打包配置
├── settings.gradle.kts                      # 项目名与 Fabric 插件仓库
├── gradle.properties                        # Gradle JVM / 缓存设置
├── .gitignore / .gitattributes              # 构建、IDE、运行目录与换行规则
├── src/main/
│   ├── java/com/ltigamestudios/mcbind/
│   │   ├── LTISMPPMod.java                  # 服务端入口、生命周期、命令/事件注册、异步调度
│   │   ├── command/BindCommand.java         # /bind <code>
│   │   ├── command/ReloadCommand.java       # /ltimc reload
│   │   ├── config/ModConfig.java            # config/ltismpp.json 读取、校验与保存
│   │   ├── listener/JoinListener.java       # 进服/下线回调
│   │   ├── service/BindingService.java      # 绑定与状态查询业务
│   │   ├── service/HeartbeatService.java    # 在线心跳上报（带 server 字段）
│   │   ├── service/ServerStatusService.java # 服务器 online/offline 上报
│   │   └── web/ApiClient.java               # JDK HttpClient + Gson 的 Worker 客户端
│   └── resources/
│       └── fabric.mod.json                  # Fabric 模组元数据（版本由 Gradle 展开）
├── src/test/java/com/ltigamestudios/mcbind/
│   ├── config/ModConfigTest.java            # 默认生成、规范化、边界值与坏配置
│   ├── service/BindingServiceTest.java      # 绑定/状态协议、错误分支、URL 编码
│   ├── service/HeartbeatServiceTest.java    # 带 server 的心跳、旧格式兼容、空名单与失败路径
│   ├── service/ServerStatusServiceTest.java # online/offline 请求体、中文名与错误路径
│   ├── web/ApiClientTest.java               # 请求头、JSON、非 JSON、网络错误
│   ├── ModMetadataTest.java                 # 处理后的 fabric.mod.json 完整性
│   └── support/TestApiServer.java           # 测试用本机 Worker（JDK HttpServer）
└── legacy-fabric/                           # 迁移时保留的归档快照，不参与构建
```

## 构建、测试与导入 IDE

在项目根目录（`LTISMPP-Fabric/`）执行：

```bash
gradle clean test build
```

项目不附带 Gradle Wrapper，也不在 `gradle.properties` 中写死本机 JDK 路径。
需要系统已安装 Gradle 8.14.3，首次构建由 Loom 下载 Minecraft 1.20.1、
  Yarn `1.20.1+build.10`、Fabric Loader、Fabric API 及其传递依赖，需要联网。
- 请把 `JAVA_HOME` 指向 JDK 17 或 21（源码级别固定为 Java 17）。
- 只跑测试：`gradle test`；HTML 报告位于 `build/reports/tests/test/index.html`。
- IntelliJ IDEA：直接打开 `LTISMPP-Fabric` 目录，或导入根目录的 `build.gradle.kts`，
  等待 Gradle 同步后即可运行测试与构建任务。

可发布产物为 **`build/libs/LTISMPP-Fabric-1.1.0.jar`**。它是 Loom `remapJar` 处理后的
生产映射 Fabric 模组，不是开发环境原始 jar；不要把 `build/classes` 或其他中间产物放进服务器。

## 部署到服务器

1. 准备 Minecraft 1.20.1 专用服务器，安装 Fabric Loader 0.16.10 或更新版本并启动一次以生成 `mods/`。
2. 把 **Fabric API 0.91.1+1.20.1** 和构建出的 **`LTISMPP-Fabric-1.1.0.jar`** 放进服务器 `mods/`。
3. 启动服务器。控制台会打印 LTISMPP 启动横幅并生成 `config/ltismpp.json`。
4. 编辑 `config/ltismpp.json`，至少填写 `serverToken`、`apiBase` 和 `serverName`。
5. 执行 `/ltimc reload` 或重启服务器使配置生效。

同一个服务器不要同时放 Fabric 和 Forge 两套 LTISMPP，也不要放旧归档重新打包出的同名模组。

## 配置：`config/ltismpp.json`

```json
{
  "serverToken": "",
  "serverName": "",
  "apiBase": "",
  "timeoutMs": 8000,
  "heartbeatSeconds": 120
}
```

| 字段 | 默认值 | 说明 |
|------|--------|------|
| `serverToken` | `""` | 与自建网站后端约定的共享令牌，由部署者填写；读取时去掉首尾空白。 |
| `serverName` | `""` | **本服务器的名称**，必须与自建网站后端登记的名称完全一致（中文可以）。读取时去首尾空白，须为 1–64 个字符且不能含控制字符；非法值会被清空并告警。 |
| `apiBase` | `""` | 自建网站后端的 API 根地址，由部署者填写（示例可填 `https://api.example.com`）；读取时去首尾空白和末尾全部 `/`。为空时 HTTP 调用返回“未配置”错误并写日志。 |
| `timeoutMs` | `8000` | 连接与单次请求超时（毫秒）；小于 `1000` 回退为 `8000`。 |
| `heartbeatSeconds` | `120` | 兜底心跳周期（秒）；小于 `5` 回退为 `120`。 |

文件缺失时会自动创建上述默认模板（令牌、服务器名称和地址为空，需要手动填写）。字段类型损坏或 JSON
无法解析时回退到默认值并重新写入；合法字段会被保留并按上述规则规范化。
旧版 `config/ltismpp.json` 可以直接沿用：缺少 `serverName` 时自动补为空字符串。
**`serverName` 留空**时不会调用 `serveronline`，心跳仍按旧格式不带 `server` 字段发送，
因此网站不会把在线玩家归到某台服务器名下。填好名称并重启后即可启用 1.1.0 的全部功能。

> 名称必须与自建网站后端登记的值一致。
> 不要把插件配置里的 `serverName` 与接口请求体的 `server` 混淆：插件会自动把 `serverName`
> 作为 JSON 的 `server` 字段上报。网站在线预览卡片接口会按该名称匹配状态。

## 玩家命令

| 命令 | 说明 | 权限 |
|------|------|------|
| `/bind <code>` | 提交绑定码（大小写不敏感，发送前会 trim 并转大写） | 所有玩家 |
| `/ltimc reload` | 热重载 `config/ltismpp.json` | OP / permission level 2 |

Fabric 原版没有 Bukkit 权限节点，因此绑定命令对所有玩家开放，管理命令要求 OP（控制台满足权限要求）。

## Worker HTTP 协议

所有请求都带 `X-Server-Token: <serverToken>` 与 `Accept: application/json`；POST 另带
`Content-Type: application/json`。任何 `2xx` 视为成功，Worker 返回的 `{"error":"..."}`
会展示给玩家或写入日志。网络异常、超时、未配置地址不会抛到主线程，而是转换成失败结果。

| 方法 | 路径 | 请求内容 | 用途 |
|------|------|----------|------|
| POST | `/api/mc/serveronline` | `{"server":"主服务器","status":"online"}` 或 `"offline"` | 启动/关闭时各一次；Worker 更新卡片状态并清空该服旧在线名单。需服务令牌。 |
| POST | `/api/mc/heartbeat` | `{"server":"主服务器","players":[{"name","uuid"}],"count":N,"serverTime":毫秒时间戳}` | 按服务器全量上报在线快照；`count` 与数组长度一致。 |
| GET | `/api/mc/status?name=<urlencoded>&uuid=<urlencoded>` | 无请求体 | 查询绑定；读取 `bound`、`role`、`status`、`uuidMatch`、`username`。 |
| POST | `/api/mc/bind` | `{"name":"...","uuid":"...","code":"LTI-XXXXXX"}` | 提交绑定码；成功读取 `siteUsername`（可缺省）。 |

状态查询的缺省规则：`bound=false`、`role="Member"`、`status="active"`、`uuidMatch=true`、
`username=null`。进服时 `frozen` 会踢出，未绑定会收到提示，其余已绑定玩家收到角色欢迎语。
权限组自动同步和白名单门禁仍属于预留扩展点，本版没有接入 LuckPerms。

`serveronline` 只接受小写 `online` / `offline` 与合法 `server`；缺少或错误的 `X-Server-Token`
返回 `403`，缺字段或状态非法返回 `400`，错误响应的 `error` 会写入控制台日志。
心跳若未配置 `serverName` 会省略 `server` 字段（仍保留旧版兼容的 `count` 与 `serverTime`）。
插件自身不调用公开的 `/api/mc/online`；该接口供网站读取带 `server` 的在线玩家列表。

## 测试覆盖

测试不启动 Minecraft 服务端，也不访问公网：

- `ModConfigTest`：默认文件创建（含 `serverName`）、中文字段写回、trim/去尾斜杠、阈值回退、
  JSON null、坏 JSON 修复、64 字符边界、控制字符拒绝与旧配置自动补默认值。
- `ApiClientTest`：GET/POST 方法、路径、请求头与请求体、JSON 对象解析、非 JSON/数组响应、
  `error` 字段兜底、缺少 `apiBase`、连接被拒绝、未配置提示与传输错误消息。
- `BindingServiceTest`：绑定请求体与成功提示、缺省/显式 null 的站点用户名、Worker 错误透传、
  状态查询字段和默认值、查询参数 URL 编码、HTTP 错误与非 JSON 成功响应。
- `HeartbeatServiceTest`：`server` 字段、在线数组顺序与字段、`count`、`serverTime`、空名单、
  `serverName` 留空时的旧格式兼容、HTTP 失败、未配置时不发请求。
- `ServerStatusServiceTest`：`online` / `offline` 小写状态值、中文服务器名称、鉴权与 JSON 请求头、
  请求体字段、Worker 403/400 错误透传、未配置时不发请求。
- `ModMetadataTest`：`fabric.mod.json` 展开后的 ID、版本、环境、服务端入口与依赖。

## 验证记录（2026-12-19，1.1.0）

- 清理后在项目根目录执行 `gradle clean test build --rerun-tasks --no-build-cache`（Gradle 8.14.3、JDK 17）：**37 个测试全部通过**，0 失败、0 错误、0 跳过。
- 检查 `build/libs/LTISMPP-Fabric-1.1.0.jar`：仅包含模组元数据、清单与生产类（无测试类）；`fabric.mod.json` 展开为 `version="1.1.0"`，Minecraft 调用已重映射到 intermediary。
- 此次未重新启动真实 Minecraft 服务端；验证产生的 `build/`、`.gradle/` 和日志已删除。

## 许可证

本项目采用 GNU General Public License v3.0 only（SPDX：`GPL-3.0-only`）授权，完整条款见仓库根目录的 [LICENSE](../LICENSE)。
