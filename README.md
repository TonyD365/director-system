<p align="center">
  <img src="docs/images/banner.svg" alt="Minecraft Live Director System: wireless cameras with tally lights, and a director desk" width="820">
</p>

<p align="center">
  <a href="https://github.com/TonyD365/director-system/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/TonyD365/director-system?color=e8892b"></a>
  <a href="https://github.com/TonyD365/director-system/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/TonyD365/director-system/actions/workflows/ci.yml/badge.svg"></a>
  <img alt="Minecraft 1.20.1" src="https://img.shields.io/badge/Minecraft-1.20.1-62B47A">
  <img alt="Fabric" src="https://img.shields.io/badge/loader-Fabric-DBD0B4">
  <img alt="Client and server" src="https://img.shields.io/badge/side-client%20%2B%20server-22d3ee">
  <a href="LICENSE"><img alt="MIT license" src="https://img.shields.io/github/license/TonyD365/director-system?color=22d3ee"></a>
</p>

<p align="center">
  <a href="https://github.com/TonyD365/director-system/releases/latest"><b>⬇️ Download</b></a> ·
  <a href="#install">Install</a> ·
  <a href="#how-to-use-it">How to use it</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="CHANGELOG.md">What's new</a> ·
  <a href="README.zh-CN.md">中文</a>
</p>

**Minecraft Live Director System** puts a live-broadcast control room in Minecraft: **wireless cameras** and a
**director desk** that switches them. Every camera's transmitter has a **tally light**, as on a real set:

| Tally | Means |
| --- | --- |
| 🟠 **orange** | this camera's picture is on **program** (PGM): it is on air |
| 🟢 **green** | this camera's picture is on **preview** (PVW): it is next |
| ⚫ off | not used right now |

There is no cable between a camera and the desk: they are paired over the air with a remote.

![Three paired cameras: off, preview (green), program (orange)](docs/images/tally.png)

## Features

- **Wireless Camera:** a camera on a tripod with a transmitter. The tally light sits on top and on the back, where the operator sees it, and gives off a little light.
- **Director Desk:** eight inputs, a program and a preview bus, **CUT**, **AUTO** (a one-second mix) and **FTB** (fade to black). The pressed buttons light up on the desk in the world, and the multiview monitor on it shows the tally frames.
- **Desk screen:** right-click the desk for the full panel, with the multiview, a button per input on each bus, and keys (1-8 preview, Shift+1-8 program, Space cut, Enter auto).
- **Pairing Remote:** tune it on a desk, then use it on cameras to add them to the next free input (use it on a paired camera again to release it). A camera that is out of range (64 blocks) or in an unloaded chunk shows no signal and its tally is dark.
- **Multiplayer:** the desk is controlled on the server, so every player sees the same tally lights. English and Chinese.

![The director desk in the world](docs/images/desk.png)

![The desk screen](docs/images/desk-screen.png)

## Install

1. Minecraft **1.20.1** with [Fabric](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put `directorsystem-<version>+mc1.20.1.jar` from the [latest release](https://github.com/TonyD365/director-system/releases/latest) into `mods`. On a server, put it on the server too.

## How to use it

1. Craft or take from the creative tab (*Minecraft Live Director System*) a **Director Desk**, a few **Wireless Cameras** and a **Pairing Remote**.
2. Place the desk. Right-click it with the remote ("Remote tuned"). Right-click each camera with the remote: they take inputs 1, 2, 3…
3. Right-click the desk with an empty hand. Press a number on the **PVW** row, then **CUT** or **AUTO**, and watch the cameras' lights change.

## How it works

The desk keeps the eight inputs, the program and the preview. After every change (and every second, to notice a
camera that was moved or removed) it sets each paired camera's `tally` block state, so the lights are plain block
states that every client already knows. The one rule is in [`Tally.java`](src/main/java/dev/tonyd365/directorsystem/Tally.java):
a camera without signal is dark; on program, or being mixed in during an AUTO mix, it is orange; on preview, green.

## Not yet

- The pictures on the multiview are stand-ins. **Live camera pictures** (cameras rendered to textures and shown on the monitor and the desk screen) are the next step.
- Only Minecraft 1.20.1 for now; the build is set up for more versions with [Stonecutter](https://stonecutter.kikugie.dev/).

## Build

`./gradlew build` (JDK 25 for Gradle). `./gradlew :1.20.1:runClient -Pselftest=true` builds a desk and three cameras, drives the desk, checks every tally colour (PGM orange, PVW green, off) and takes pictures. `python3 scripts/gen_assets.py` redraws the textures and models.

## License

[MIT](LICENSE). This is an independent mod, not made by or affiliated with any broadcast equipment maker.
