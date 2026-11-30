<p align="center">
  <img src="docs/images/banner.svg" alt="Minecraft 直播导播系统" width="820">
</p>

<p align="center"><a href="README.md">English</a> · <a href="CHANGELOG.md">更新日志</a></p>

**Minecraft 直播导播系统**把直播间的导播室搬进 Minecraft：**无线摄像机**和切换它们的**导播台**。
每台摄像机的发射器上都有一盏 **Tally 灯**，和真实现场一样：

| Tally | 含义 |
| --- | --- |
| 🟠 **橙色** | 这台机位的画面正在**播出**（PGM） |
| 🟢 **绿色** | 这台机位的画面在**预览**（PVW），下一个就是它 |
| ⚫ 熄灭 | 当前没用到 |

摄像机和导播台之间**没有线**，用遥控器无线配对。

![三台已配对的摄像机：熄灭、预览（绿）、播出（橙）](docs/images/tally.png)

## 功能

- **无线摄像机：**三脚架上的摄像机，发射器顶部和背面（操作员看得到的位置）有 Tally 灯，会微微发光。
- **导播台：**8 路输入，播出和预览两条母线，**CUT**、**AUTO**（1 秒叠化）、**FTB**（淡出黑场）。按下的按钮会在场景里的导播台上亮起，台上的多画面监视器显示 Tally 边框。
- **导播台界面：**右键导播台打开完整面板：多画面、每条母线每路一个按钮，以及快捷键（1-8 预览，Shift+1-8 播出，空格 CUT，回车 AUTO）。
- **配对遥控器：**先对导播台右键调谐，再对摄像机右键即加入下一个空闲输入（再右键已配对的机位则解除）。超出范围（64 格）或所在区块没加载的机位显示无信号，Tally 熄灭。
- **多人游戏：**导播台由服务器控制，所有玩家看到同样的 Tally 灯。支持中英文。

## 安装

1. Minecraft **1.20.1**，[Fabric](https://fabricmc.net/use/) 和 [Fabric API](https://modrinth.com/mod/fabric-api)。
2. 把[最新发布](https://github.com/TonyD365/director-system/releases/latest)里的 `directorsystem-<版本>+mc1.20.1.jar` 放进 `mods`；服务器也要放。

## 怎么用

1. 在创造模式标签页「Minecraft 直播导播系统」里拿一台**导播台**、几台**无线摄像机**和一个**配对遥控器**。
2. 放好导播台，手持遥控器右键它（提示“已调谐”），再依次右键每台摄像机：它们占用输入 1、2、3……
3. 空手右键导播台，在 **PVW** 一排点一个数字，再点 **CUT** 或 **AUTO**，看摄像机的灯变化。

## 暂未实现

- 多画面里的图像目前是占位图。**真实的摄像机画面**（把摄像机渲染成纹理，显示在监视器和导播台界面上）是下一步。
- 目前只有 Minecraft 1.20.1；构建已按 [Stonecutter](https://stonecutter.kikugie.dev/) 为多版本准备好。

## 构建

`./gradlew build`（Gradle 需要 JDK 25）。`./gradlew :1.20.1:runClient -Pselftest=true` 会搭一台导播台和三台摄像机，操作导播台，检查每个 Tally 颜色（PGM 橙、PVW 绿、熄灭）并截图。

## 许可

[MIT](LICENSE)。独立模组，与任何广播设备厂商无关。
