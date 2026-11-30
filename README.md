<p align="center">
  <img src="docs/images/banner.svg" alt="Minecraft Live Director System: wireless cameras with tally lights, a director desk, audience screens and an OBS output" width="820">
</p>

<p align="center">
  <a href="https://github.com/TonyD365/minecraft-live-director-system/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/TonyD365/minecraft-live-director-system?color=e8892b"></a>
  <a href="https://github.com/TonyD365/minecraft-live-director-system/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/TonyD365/minecraft-live-director-system/actions/workflows/ci.yml/badge.svg"></a>
  <img alt="Minecraft 1.20.1" src="https://img.shields.io/badge/Minecraft-1.20.1-62B47A">
  <img alt="Fabric" src="https://img.shields.io/badge/loader-Fabric-DBD0B4">
  <img alt="Client and server" src="https://img.shields.io/badge/side-client%20%2B%20server-22d3ee">
  <a href="LICENSE"><img alt="MIT license" src="https://img.shields.io/github/license/TonyD365/minecraft-live-director-system?color=22d3ee"></a>
</p>

<p align="center">
  <a href="https://github.com/TonyD365/minecraft-live-director-system/releases/latest"><b>⬇️ Download</b></a> ·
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

- **Wireless Camera** (up to **16** per desk): a camera on a tripod with a transmitter. The tally light sits on top and on the back, where the operator sees it, and gives off a little light.
- **Director Desk:** a big console, **3 blocks wide and 2 deep**, with a multiview monitor. You **right-click the controls on the block itself**, no screen needed: 16 camera buttons on the **PGM** and **PVW** rows (plus black), **CUT**, **AUTO** (one-second mix), **FTB** (fade to black), and a **T-bar** you move with the mouse wheel or a click. Point at a control to see what it is and its value; the pressed buttons light up on the panel. The console is 3D: raised key caps, a joystick with a moving shaft and knob, sliding fader knobs. The panel and keys are baked into the block models; only lit keys, fader knobs and the joystick are drawn live. Hold the right mouse button on the joystick to pan and tilt (it follows at once), or on a fader to drag it.
- **Camera control** on the desk: pick a camera with `<` `>`, then click the **joystick** towards a side to pan and tilt, use the **zoom** fader (click or mouse wheel), **HOME** to reset. The pictures follow.
- **On-air graphics**, cut on and off like sources: **lower third** (name and second line), **logo**, **title card** and a scrolling **ticker**. Each has an on/off button, a colour button and a text box (click the text field to type).
- **Audience Screen:** shows the **program** picture in the world. Screens that touch and face the same way join into one big picture. Link them with the remote.
- **OBS output over HTTP** (off by default): the program picture and every camera as a JPEG snapshot or an MJPEG stream.
- **Pairing Remote:** tune it on the desk, then use it on cameras (adds the next free input; again to release) or on an Audience Screen (links the whole wall). A camera out of range (64 blocks) or in an unloaded chunk shows no signal and its tally is dark.
- **Multiplayer:** the desk is controlled on the server, so every player sees the same tally lights.

![Studio cameras: tally lamps show preview (green) and program (orange), the lens stays dark](docs/images/tally.png)

![The audience screen shows the program, with a lower third, logo and ticker](docs/images/audience-screen.png)

![The director desk](docs/images/desk.png)

## Install

1. Minecraft **1.20.1** with [Fabric](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Put `directorsystem-<version>+mc1.20.1.jar` from the [latest release](https://github.com/TonyD365/minecraft-live-director-system/releases/latest) into `mods`. On a server, put it on the server too (the pictures and the HTTP output are drawn by clients, see below).

## How to use it

1. Take from the creative tab (*Minecraft Live Director System*) a **Director Desk**, **Wireless Cameras**, a **Pairing Remote** and **Audience Screens**.
2. Place the desk (it needs a free 3 x 2 area). Right-click it with the remote ("Remote tuned"), then right-click each camera with the remote: they take inputs 1, 2, 3...
3. Right-click a PVW button on the desk panel, then **CUT** or **AUTO** (or push the T-bar with the mouse wheel) and watch the cameras' lights change. Right-click a screen with the remote to show the program on it.

## Which side draws the pictures

**The client.** Only a game with a graphics card can draw the world, so camera pictures are drawn by each player's game, from the camera's position, pan, tilt and zoom, into a texture: the audience screens and the desk monitor you can see draw their own picture on your computer, and only while they are in view and near you. A camera whose chunk is not loaded on your side shows no signal. A dedicated server draws nothing; it only keeps the desk state (which camera is on program, graphics, camera control) and sets the tally lights.

The **HTTP output runs in the game that has it switched on**, so it is a client too: run a (spectator) game on the computer with OBS, stand near the desk, and it draws the pictures for the desk nearest to you.

## OBS over HTTP

Off by default. In `config/directorsystem.json` set `"httpEnabled": true` (port `httpPort`, default 8765) and restart. It listens on `127.0.0.1` only (this computer) unless you set `"httpAllowNetwork": true`.

| URL | What |
| --- | --- |
| `/program.html`, `/camera/N.html` | a page for an OBS **Browser source** |
| `/program.mjpg`, `/camera/N.mjpg` | an MJPEG stream (OBS **Media source**, "input format" `mjpeg`) |
| `/program.jpg`, `/camera/N.jpg` | one JPEG snapshot |

`N` is 1 to 16. The program picture has the graphics on it; camera pictures are clean. A picture is only drawn while someone asks for it (about 20 per second at 640 x 360), so it costs nothing when unused.

![The program picture as OBS gets it](docs/images/obs-program.jpg)

## How it works

The desk keeps the inputs, buses, the T-bar, the graphics and each camera's pan, tilt and zoom. After every change (and every second, to notice a camera that was moved or removed) it sets each paired camera's `tally` block state. The one rule is in [`Tally.java`](src/main/java/dev/tonyd365/directorsystem/Tally.java): a camera without signal is dark; on program, or being mixed in during a mix, it is orange; on preview, green. The panel layout is one file, [`panel.json`](src/main/resources/assets/directorsystem/panel.json), written by `scripts/gen_assets.py` together with the texture, so the picture and the clickable areas cannot drift apart.

## Not yet

- The thumbnails under the monitor are tally tiles, not live pictures (only preview and program are live).
- Only Minecraft 1.20.1 for now; the build is set up for more versions with [Stonecutter](https://stonecutter.kikugie.dev/).

## Build

`./gradlew build` (JDK 25 for Gradle). `./gradlew :1.20.1:runClient -Pselftest=true` builds a desk, sixteen cameras and a screen wall, right-clicks the panel controls by position, checks every tally colour (PGM orange, PVW green, off), the T-bar, camera control and graphics, fetches pictures over HTTP, and takes screenshots (23 checks). `python3 scripts/gen_assets.py` redraws the textures and models.

## License

[MIT](LICENSE). This is an independent mod, not made by or affiliated with any broadcast equipment maker.
