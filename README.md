# Pushdozer

让地形编辑像推土机一样简单高效的 Fabric 模组。它提供直观的多模式地形操作、丰富的笔刷几何体、灵活的标高系统，以及服务端权威的多人同步与撤销/重做。

[![Build](https://github.com/Theopote/Pushdozer_Mod/actions/workflows/build.yml/badge.svg)](https://github.com/Theopote/Pushdozer_Mod/actions/workflows/build.yml)

## 链接

| | |
|---|---|
| 源码 | [github.com/Theopote/Pushdozer_Mod](https://github.com/Theopote/Pushdozer_Mod) |
| 文档 | [Pushdozer-Introduction](https://theopote.github.io/Pushdozer-Introduction/) |
| 下载 | [Modrinth](https://modrinth.com/mod/pushdozer) |
| 社区 | [Discord](https://discord.gg/jjr8WmPZ) |

## 功能概览

- **10 种工作模式**（服务端执行）：挖掘、铺设、平滑（4 变体）、表面粗糙、表层转换（含坡度过滤）、骨粉、批量种植、水岸材质过渡、**注水/抽水**、**两点坡道**
- **8 种笔刷几何体 + 3 种锚点**：球体、长方体、正八面体、圆柱、圆锥、椭球体、正四面体、三棱柱；支持中心/贴地/顶齐对齐
- **4 套标高系统 + 3D 网格**：不限制、跟随玩家、锁定当前高度、自定义标高，支持 3D 水平参考网格
- **左侧停靠侧边栏 + 状态栏 HUD**：不模糊 3D 视野实时预览；支持 `Ctrl/Alt + 滚轮` 快捷调参
- **4 种预览模式**：线框、点云、表面（半透明面）、不显示
- **撤销/重做与连刷合并**：每名玩家每维度 30 步，按住右键拖动连续操作自动合并为单步撤销
- **多人联机与服主控制**：服务端权威执行、批处理网络广播，内置 `config/pushdozer_server.json` 与 `/pushdozer reload` 热重载

完整功能说明见 [在线文档](https://theopote.github.io/Pushdozer-Introduction/)。

## 适配与依赖

| 组件 | 版本 |
|------|------|
| Minecraft | 1.21.10 |
| Fabric Loader | ≥ 0.19.5 |
| Fabric API | 0.138.4+1.21.10 |
| Java（运行游戏） | 21 |
| ModMenu（可选） | ≥ 16.0.1 |

当前模组版本：**1.2.0**。完整依赖版本见 [`gradle.properties`](gradle.properties)。

## 安装

1. 安装 Minecraft **1.21.10**、[Fabric Loader](https://fabricmc.net/use/) **≥ 0.19.5** 与 [Fabric API](https://modrinth.com/mod/fabric-api) **0.138.4+1.21.10**
2. 从 [Modrinth](https://modrinth.com/mod/pushdozer) 或 [GitHub Releases](https://github.com/Theopote/Pushdozer_Mod/releases) 下载对应 1.21.10 版本的 JAR
3. 放入 `.minecraft/mods`，启动游戏
4. （可选）安装 [ModMenu](https://modrinth.com/mod/modmenu) **16.0.1**，在模组列表中快速打开 Pushdozer 配置

## 快速上手

1. 创造模式 → `Tools` 分组 → 找到 **Pushdozer**
2. 按 `K` 打开配置界面，选择工作模式与笔刷
3. **右键**目标位置执行操作
4. 按 `V` 切换预览模式（线框 → 点云 → 表面 → 不显示）

常用快捷键：`G` 切换工作模式 · `U` 切换几何体 · `Ctrl+Z/Y` 撤销/重做 · `↑/↓` 操作距离

## 构建与开发

```bash
# 构建（含单元测试与 GameTest）
./gradlew build          # Windows: gradlew.bat build

# 开发运行
./gradlew runClient
./gradlew runServer
./gradlew runGametest
```

环境要求：

- **JDK 25**：运行 Gradle 与 Fabric Loom 1.18（构建工具链要求）
- **JDK 21**：模组与 Minecraft 运行时目标版本（Loom 会自动配置）

若系统默认 Java 低于 25，可指定 Gradle 使用的 JDK，例如：

```bash
./gradlew build -Dorg.gradle.java.home="/path/to/jdk-25"
```

贡献指南见 [CONTRIBUTING.md](CONTRIBUTING.md)。

### 代码结构

| 包 | 说明 |
|----|------|
| `PushdozerMod` / `PushdozerClient` | 服务端/客户端入口 |
| `items.handlers.*` | 各工作模式处理器 |
| `operations.*` | 撤销/重做、批量方块操作 |
| `render.*` | 笔刷预览渲染 |
| `config.*` / `ui.*` | 配置与界面 |
| `network.*` | 多人同步 |

## 许可证

[MIT License](LICENSE) · 详见 [NOTICE](NOTICE) 中的第三方归属说明
