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

- **Three kinds of wireless camera** (32 per desk), each with a tally lamp on top and on the back of the head (orange / green, the lens never changes colour): a **studio camera on a tripod**, a **slider camera** that rides on a rail, and a **jib camera** on a crane arm. The heads turn with pan and tilt.
- **Handheld Camera**: you are the camera. Right-click a desk with it to take the next free input (again to release). Held in a hand it rests on that side's shoulder (main hand: the main arm's side), the desk gets the picture from your eyes, the tally shows on the shoulder lamps and as a coloured frame in your own view. Put it away and the input has no signal.
- **Director Desk**: a 5 x 2 block console with a big monitor (live preview and program, a tally tile for every camera, the cue list). The module next to the T-bar shows the on-air graphics or the cue list (the **PAGE** key swaps them). The **T-bar** is dragged: hold the right button on its handle and move the crosshair (the scroll wheel moves it 2 % a notch, faster when you spin it); the mix and the handle move at your frame rate, and the pictures swap when you let go at the top or hold it there.  You **right-click the controls on the block itself**: 16 camera keys on the **PGM** and **PVW** rows (plus black), **CUT**, **AUTO** (mix length 0.5, 1, 2 or 3 s), **FTB**, a **T-bar**, an **ON AIR** lamp and display, on-air graphics keys, and what the audience screens show. The desk does not steer cameras.
- **Camera Control Unit**: a separate 3 x 2 console, linked to a desk, that steers the cameras: select one of 16, a **joystick** for pan and tilt (it springs back to the centre the moment you let go; no easing), **zoom** and **track / boom** faders, **8 presets** per camera with STORE, three preset speeds, HOME. Cameras move to a preset smoothly. **CONTROL** takes the selected camera: move the mouse to pan and tilt (your sensitivity and invert-Y), wheel to zoom, W/S for a slider or jib; right-click, Esc or sneak to leave. Four arrow keys around the joystick step 1 degree.
- **Cue list** for the graphics, like a theatre cue list (as in StageDesk): 8 cues, each with a lower-third name and line, a title and a ticker text; select a cue, **GO** takes it on air and steps to the next, **STORE** saves the current texts in the selected cue, **CLEAR** takes everything off. The list is shown on the desk's monitor; an **on-air clock** counts the time the program has been live.
- **On-air graphics**, cut on and off like sources: **lower third** (name and second line), **logo**, **title card** and a scrolling **ticker**. Each has an on/off key, a colour key and a text box (click the text field to type).
- **Audience Screen** shows what the desk sends to the audience (program, the preview camera, or all cameras); screens that touch and face the same way join into one picture. **Multiview Screen** shows sixteen cameras live in a grid with tally frames (two pages, 1-16 and 17-32: right-click a multiview screen to turn the page).
- **OBS output over HTTP** (off by default): the program picture and every camera as a JPEG snapshot or an MJPEG stream.
- **Pairing Remote**: tune it on the desk, then use it on cameras (adds the next free input; again to release), on an Audience or Multiview Screen (links the whole wall) or on a Camera Control Unit. A camera out of range (512 blocks by default, `cameraRange` in the server's `config/minecraft_live_director_system.json`) or in an unloaded chunk shows no signal and its tally is dark. The server keeps the chunk of every paired camera loaded (`keepCamerasLoaded`, at most `maxLoadedCameras`, default 16, for the whole server; none while nobody is online). A client that does not have the camera's chunks (beyond its view distance) shows **OUT OF VIEW DISTANCE** in that camera's picture.
- **32 inputs:** the desk has 16 keys per row and a **SHIFT** key that swaps them between inputs 1-16 and 17-32 (it lights when program or preview is on the other page); the camera control unit has its own SHIFT. A desk saved with 16 inputs loads unchanged.
- **Drawn like StageDesk**: no printed picture anywhere. Plates, key caps, letters, fader slots and the monitor are boxes and text, kept in video memory (`Baked`) and redrawn only when something changes. Point at a control to see its name and value; hold the right mouse button on the joystick or a fader to drag it; the wheel moves faders.
- **Multiplayer:** the desk and the control unit are controlled on the server, so every player sees the same tally lights.

![The tally lamps: green on preview, orange on program](docs/images/tally.png)

![The director desk](docs/images/desk.png)

![The camera control unit](docs/images/control-unit.png)

![Slider camera, jib camera, studio cameras, audience screen and multiview screen](docs/images/rigs.png)

### Cameras beyond the view distance

A camera can be up to 512 blocks from its desk. With **Sodium** on the client (optional, client only) the picture of a far camera is drawn from its own chunks: the client asks the server for the 11 x 11 chunks around the camera (block changes, light and actors there arrive live) while the picture is wanted and gives them up about 10 seconds later. Without Sodium such a picture says FAR CAMERAS NEED SODIUM (the vanilla renderer keeps one set of sections around the player). Server config: `remoteChunks`, `remoteRadius` (1 to 7), `remoteCamerasPerPlayer`, `remoteAreasPerServer`, `remoteChunksPerTick`, `remoteReleaseSeconds`, `remoteDeskRange`. Each far area costs about 4 MB of chunk data on the client and the chunks around it on the server.

### Crane Camera (swung by a person)

A long camera crane: a tall tripod on three castors, a truss arm about 6 blocks long (80 % in front of the fulcrum, 20 % behind), the remote head hanging under the tip, and at the rear counterweights, a control box, a small monitor and a grip bar. Unlike the jib (driven from the desk) the arm is swung by **a person at its rear end**.

- **Take hold:** right-click the grip at the rear end. Right-click again, sneak, walk further than 4.5 blocks from the fulcrum, die, change dimension or log out to let go; the arm stays where it was left. One operator at a time, one crane per person.
- **Swing it:** walk round the crane (the arm points from you through the fulcrum) and look up or down (looking down lifts the tip; pitch -25 to +50 degrees). The arm follows with inertia (critically damped, at most 60 degrees a second) and stops at the last free angle in front of a solid block. You are never moved, pushed or turned.
- **Head:** scroll to zoom, **Ctrl or Alt + scroll** to tilt; the desk's camera control works too (last input wins). The head keeps its level whatever the arm's pitch and turns with the arm's yaw. The desk shows `ARM: MANUAL`; the control unit has no track fader for it.
- **Monitor:** the small monitor at the rear shows this camera's picture with its tally colour, drawn like any screen (only when seen, near and facing you).
- No microphone of its own; external microphones can be bound to it.

![The crane from the side](docs/images/crane-side.png)
![The operator's place: the monitor shows the camera's picture and its tally](docs/images/crane-operator.png)
![The crane's picture](docs/images/crane-picture.jpg)

## Sound

- **Microphones.** The studio camera on a tripod, the jib and the handheld camera have a **shotgun microphone** built in (you can see it on top of the camera); the **slider camera has none**. External microphones (**Shotgun**, **Boom**, **Lavalier**: they hear 24, 16 and 6 blocks; a built-in mic hears 12) are placed in the world and **bound to a camera**: sneak + right-click the camera with a Pairing Remote, then right-click the microphone with it (again to release).
- **Camera control unit, AUDIO section:** built-in mic on/off, external mics on/off and a level fader, per camera.
- **Program sound.** Every sound Minecraft plays near the microphones of the camera on program is played again at the **audience screens** linked to the desk (ordinary Minecraft sound, positional, about 16 blocks at full level; **VOL -/+** on the desk sets the level, right-click a screen with an empty hand to mute it) and in the **Director Headphones**. During a mix the preview camera's microphones join once the mix is past halfway.
- **Director Headphones:** right-click a desk to bind them, wear them on the head: you hear the program sound of that desk **anywhere in the dimension**. Right-click in the air to switch to the preview (PVW) monitor and back.
- **Sound for OBS over HTTP.** `/program.wav` and `/camera/N.wav` (N = 1 to 32) are endless WAV streams (48 kHz, mono, 16 bit): the sound the microphones of the program camera, or of that camera, hear. In OBS add a **Media Source** with that URL (untick "Local file"; if your OBS asks for the input format, use `wav`), or use the **Browser source** pages (`/program.html`, `/camera/N.html`), which play the picture and the sound together. The game decodes the sounds from its own sound files and mixes them itself (no positioning, one level per sound), because Minecraft does not hand its final mix to mods. Quiet when nothing is heard.
- **VenueSound speakers (optional).** With a VenueSound that has its speaker audio API installed, what a PA speaker plays is picked up by the camera microphones within the speaker's range, at (1 - distance / range) times the microphone level, and appears in the HTTP sound of that camera and of the program (a speaker heard by two inputs of the program is heard once; several speakers are added and softly limited). It is not played at the audience screens or in the headphones: the PA already plays it in the room. Speakers used as in-ear transmitters or intercom stations are never picked up.
- **Limits:** apart from those speakers only Minecraft's own sounds are picked up, not Simple Voice Chat voices.

## Install

1. Minecraft **1.20.1** with [Fabric](https://fabricmc.net/use/) and [Fabric API](https://modrinth.com/mod/fabric-api).
   Optional, on the client only: [Sodium](https://modrinth.com/mod/sodium) (tested with 0.5.13).
   If you use Theatrical, also install [Theatrical Boost](https://github.com/TonyD365/theatrical-boost/releases) (1.20.1, client only): without it light beams are missing from camera pictures.
2. Put `minecraft-live-director-system-<version>+mc1.20.1.jar` from the [latest release](https://github.com/TonyD365/minecraft-live-director-system/releases/latest) into `mods`. On a server, put it on the server too (the pictures and the HTTP output are drawn by clients, see below).

## How to use it

1. Take from the creative tab (*Minecraft Live Director System*) a **Director Desk**, cameras, a **Camera Control Unit**, a **Pairing Remote** and screens.
2. Place the desk (it needs a free 5 x 2 area; the control unit 3 x 2). Right-click it with the remote ("Remote tuned"), then right-click each camera with the remote: they take inputs 1, 2, 3...
3. Tune the remote on the control unit too. Right-click a PVW key on the desk panel, then **CUT** or **AUTO** (or drag the T-bar: hold the right button on its handle). Steer a camera on the control unit: pick it, then hold the right mouse button on the joystick and watch the cameras' lights change. Right-click a screen with the remote to show the program on it.

## Which side draws the pictures

**The client.** Only a game with a graphics card can draw the world, so camera pictures are drawn by each player's game, from the camera's position, pan, tilt and zoom, into a texture: the audience screens and the desk monitor you can see draw their own picture on your computer, and only while they are in view and near you. A camera whose chunk is not loaded on your side shows no signal. A dedicated server draws nothing; it only keeps the desk state (which camera is on program, graphics, camera control) and sets the tally lights.

The **HTTP output runs in the game that has it switched on**, so it is a client too: run a (spectator) game on the computer with OBS, stand near the desk, and it draws the pictures for the desk nearest to you.

## OBS over HTTP

Off by default. In `config/minecraft_live_director_system.json` set `"httpEnabled": true` (port `httpPort`, default 8765) and restart. It listens on `127.0.0.1` only (this computer) unless you set `"httpAllowNetwork": true`.

| URL | What |
| --- | --- |
| `/program.html`, `/camera/N.html` | a page for an OBS **Browser source** |
| `/program.mjpg`, `/camera/N.mjpg` | an MJPEG stream (OBS **Media source**, "input format" `mjpeg`) |
| `/program.jpg`, `/camera/N.jpg` | one JPEG snapshot |

`N` is 1 to 32. The program picture has the graphics on it; camera pictures are clean. A picture is only drawn while someone asks for it, the program at 60 per second and 1820 x 1024 by default (`httpHeight`: 576, 720, 1024 or 1080; `httpFps`; `httpQuality`: JPEG quality), a single camera at 15 per second and 1280 x 720 (`httpCameraFps`), so it costs nothing when unused. Pictures on screens and monitors in the world are drawn only while in view, near (`feedDistance`, 64 blocks) and facing you, at lower rates the further the game falls under `targetFps` (60); `feedQuality` is `off`, `low`, `medium` or `high`.

![The program picture as OBS gets it](docs/images/obs-program.jpg)

## How it works

The desk keeps the inputs, buses, the T-bar, the graphics and each camera's pan, tilt and zoom. After every change (and every second, to notice a camera that was moved or removed) it sets each paired camera's `tally` block state. The one rule is in [`Tally.java`](src/main/java/dev/tonyd365/directorsystem/Tally.java): a camera without signal is dark; on program, or being mixed in during a mix, it is orange; on preview, green. The panel layout is one file, [`panel_desk.json`, `panel_ccu.json`](src/main/resources/assets/minecraft_live_director_system/), written by `scripts/gen_assets.py` together with the texture, so the picture and the clickable areas cannot drift apart.

## Not yet

- The camera grid on the desk's own monitor shows tally tiles; the live grid is the Multiview Screen.
- Camera control has no focus, iris or white balance.
- Only Minecraft 1.20.1 for now; the build is set up for more versions with [Stonecutter](https://stonecutter.kikugie.dev/).

The layouts follow real gear: a switcher with program and preview buses, a T-bar and on-air keys, and a PTZ controller with a joystick, zoom, camera select and preset memories ([Panasonic AW-RP150](https://na.panasonic.com/us/audio-video-solutions/broadcast-cinema-pro-video/camera-controllers/aw-rp150-touchscreen-remote)).

## Build

`./gradlew build` (JDK 25 for Gradle). `./gradlew :1.20.1:runClient -Pselftest=true` builds a desk, a control unit, sixteen cameras (tripods, a slider, a jib) and screens, right-clicks the panel controls by position, checks every tally colour (PGM orange, PVW green, off), the T-bar, the joystick (held, springing back), faders, presets and graphics, fetches pictures over HTTP, and takes screenshots (131 checks). `-Psodium=true` runs it with Sodium and Iris. `python3 scripts/gen_assets.py` redraws the textures and models.

## License

[MIT](LICENSE). This is an independent mod, not made by or affiliated with any broadcast equipment maker.
