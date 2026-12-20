# LTI SMPP — LTI Game Studios SMP 模组（Fabric，已归档）

> **归档说明**：本目录保存的是重写为 Forge 之前使用的 Fabric 版本源码
> （Minecraft 1.20.1 / Fabric Loader 0.16.10 / Fabric API 0.91.1+1.20.1）。
> 它是只读参考，**不参与根目录 Forge 项目的 Gradle 构建**。
> 本目录保留归档时的构建脚本；Gradle Wrapper 已清理，如需重新构建旧 Fabric 版，
> 请在本目录执行 `gradle build`（需要系统已安装 Gradle，并联网下载 Fabric Loom / Yarn 依赖）。
> 下文的目录路径均以本目录（`legacy-fabric/`）为根；
> 文中提到的 `legacy-bukkit/` 实际位于上一级目录（`../legacy-bukkit/`）。

把 LTI Game Studios 网站账号与 Minecraft 服务器（离线服）玩家绑定，
支持绑定展示、在线状态同步，以及白名单/封禁/权限联动（联动部分预留 hook）。

控制台输出名称为 **LTISMPP**。

> 本项目原为 Bukkit/Paper 插件，现已重写为 **Fabric 服务端模组**。
> 所有 `GM` 前缀已替换为 `LTI`：`GMSSMPP → LTISMPP`、`com.gmgamestudios → com.ltigamestudios`、
> `/gmmc → /ltimc`、绑定码 `GM-XXXXXX → LTI-XXXXXX` 等。
> 旧插件源码保留在 [`legacy-bukkit/`](legacy-bukkit/) 目录，仅作对照参考，不参与构建。

## 一、运行环境

| 组件 | 版本 |
|------|------|
| Minecraft | 1.20.1 |
| Fabric Loader | 0.16.10（`>=0.16.10`） |
| Fabric API | 0.91.1+1.20.1 |
| Java | 17+（JDK 17 或 21 均可） |
| 安装位置 | **仅服务端**（`environment: server`） |

## 二、目录结构

```
LTISMPP/
├── build.gradle.kts                    # Loom 1.10.5 + MC 1.20.1
├── settings.gradle.kts
├── gradle.properties
├── legacy-bukkit/                      # 旧 Bukkit 插件源码（只读参考）
└── src/main/
    ├── java/com/ltigamestudios/mcbind/
    │   ├── LTISMPPMod.java             # 主入口（启动横幅 + 心跳 + 命令/事件注册）
    │   ├── command/BindCommand.java    # /bind <code>
    │   ├── command/ReloadCommand.java  # /ltimc reload
    │   ├── config/ModConfig.java       # config/ltismpp.json 读取
    │   ├── listener/JoinListener.java  # 进服/下线事件（在线同步 + 绑定校验）
    │   ├── service/BindingService.java # 绑定业务封装
    │   ├── service/HeartbeatService.java # 在线心跳上报
    │   └── web/ApiClient.java          # HTTP 客户端
    └── resources/
        └── fabric.mod.json
```

## 三、编译打包

要求 **Gradle 8.12+**（Fabric Loom 1.10.5 的最低要求），JDK 17 或 21。

```bash
gradle build
```

产物：`build/libs/LTISMPP-1.0.0.jar`

说明：

- 构建时 Loom 需要联网下载 Minecraft 1.20.1、Yarn 映射和 Fabric 依赖（仅 server jar，
  已通过 `loom { serverOnlyMinecraftJar() }` 跳过 client+server 合并）。
- 也可以直接用 IntelliJ IDEA 打开本目录，等 Gradle 同步完成后点 Build。

## 四、部署到服务器

1. 服务器安装 **Fabric Loader 0.16.10**，并把 **Fabric API 0.91.1+1.20.1** 放进 `mods/`
2. 把 `LTISMPP-1.0.0.jar` 放进 `mods/`
3. 启动服务器，模组会打印 LTISMPP 横幅并生成 `config/ltismpp.json`
4. **编辑 `config/ltismpp.json`**，确认两项：

```json
{
  "serverToken": "",
  "apiBase": "",
  "timeoutMs": 8000,
  "heartbeatSeconds": 120
}
```

- `serverToken`：必须与 Worker 的环境变量 `MC_SERVER_TOKEN` 完全一致
- `apiBase`：网站 Worker 地址，**不带末尾斜杠**
- `timeoutMs`：HTTP 超时（毫秒）
- `heartbeatSeconds`：心跳兜底间隔（秒，最小 5）

5. 执行 `/ltimc reload` 或重启服务器使配置生效

## 五、绑定流程（玩家视角）

1. 玩家登录网站 → Account → Minecraft Account → Generate Binding Code
   （拿到形如 `LTI-XXXXXX` 的绑定码，10 分钟有效，一次性）
2. 玩家进入 MC 服务器，执行 `/bind LTI-XXXXXX`
3. 模组在后台线程把「游戏名 + UUID + 绑定码」提交给 Worker
4. Worker 校验绑定码 → 用玩家名重算离线 UUID 核对 → 写入绑定关系
5. 绑定成功，玩家收到成功提示；网站上也会显示绑定的 MC 账号

## 六、在线状态同步（事件驱动）

在线状态由 Fabric 事件即时驱动，并辅以定时心跳兜底：

- **玩家加入**（`ServerPlayConnectionEvents.JOIN`）：立即上报在线名单，并异步查询绑定状态
- **玩家下线**（`ServerPlayConnectionEvents.DISCONNECT`）：延迟到下一 tick 上报
  （确保在线列表已移除该玩家）
- **定时心跳**（`ServerTickEvents.END_SERVER_TICK`）：每隔 `heartbeatSeconds` 秒全量上报一次，
  纠正任何不一致

所有 HTTP 请求都在单独的后台线程执行，不会阻塞服务器主线程；
心跳、同步、绑定状态获取等动作会在控制台打印提示日志（前缀 `LTISMPP`）。

## 七、命令与权限

| 命令 | 说明 | 权限 |
|------|------|------|
| `/bind <code>` | 绑定网站账号 | 所有玩家 |
| `/ltimc reload` | 热重载 `config/ltismpp.json` | OP（permission level 2） |

Fabric（原版）没有 Bukkit 那种权限节点系统，因此：

- 原来的 `gmssmpp.bind`（默认所有人）→ 现在直接对所有人开放
- 原来的 `gmssmpp.admin`（默认 OP）→ 现在要求 permission level 2（OP / 控制台）

如需更细的权限，可接入 LuckPerms 的 Fabric API 再做一层判断。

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
- **权限同步**：拿到 `role` 后，可通过 LuckPerms 的 Fabric API 分配权限组（TODO）
- **白名单联动**：如需要「未绑定玩家无法进服」，可在 JOIN 阶段改为阻塞式校验 + 缓存；

需要扩展这些联动时，告诉我即可。

## 十、旧 Bukkit 版对照

| 旧（Bukkit/Paper） | 新（Fabric） |
|--------------------|--------------|
| `GMSSMPPPlugin` 主类 | `LTISMPPMod`（`DedicatedServerModInitializer`） |
| `plugin.yml` | `fabric.mod.json` |
| `config.yml` | `config/ltismpp.json` |
| `/gmmc reload` | `/ltimc reload` |
| `PlayerJoinEvent` / `PlayerQuitEvent` | `ServerPlayConnectionEvents.JOIN` / `DISCONNECT` |
| `BukkitRunnable` 定时心跳 | `ServerTickEvents.END_SERVER_TICK` 计数 |
| `gmssmpp.bind` / `gmssmpp.admin` | 无权限节点 / OP（permission level 2） |
| 绑定码 `GM-XXXXXX` | 绑定码 `LTI-XXXXXX` |
| `build/libs/GMSSMPP.jar` | `build/libs/LTISMPP-1.0.0.jar` |

## 十一、已验证

- `gradle build` 构建通过，产物 `LTISMPP-1.0.0.jar`
- 用 Fabric Loader 0.16.10 + Fabric API 0.91.1+1.20.1 启动 Minecraft 1.20.1 开发服务器，
  模组成功加载（`ltismpp 1.0.0`），横幅、默认配置生成、命令注册与心跳调度均正常

## 许可证

本归档采用 GNU General Public License v3.0 only（SPDX：`GPL-3.0-only`）授权，完整条款见仓库根目录的 [LICENSE](../../LICENSE)。
