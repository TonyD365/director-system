# Changelog

## Unreleased

- A held handheld camera is no longer drawn in the hand as well as on the shoulder when seen from outside (other players, third person, camera pictures); your own first-person view is unchanged. A camera that is not paired is carried on the shoulder too, with its lamps dark.
- **Control mode** on the camera control unit: the new **CONTROL** key takes the selected camera. The mouse pans and tilts it (your game's mouse sensitivity and invert-Y, finer when zoomed in), the wheel zooms, W/S move a slider or jib; you stay where you are and your view does not move. Right-click, Esc, sneaking, walking more than 8 blocks away, death, another dimension or leaving ends it, as do the camera, desk or unit going away. One player per camera.
- The control unit's joystick is smaller, with four arrow keys around it for 1 degree steps (hold to repeat).
- Other players' camera moves are drawn between the ticks.
- Fixed: you did not appear in camera pictures on your own game (vanilla only draws your player when the camera is on you). You are now in every camera's picture (full body, name tag, the shoulder camera), as other players see you; spectators stay hidden, and a handheld camera's operator is still left out of their own picture.

## 0.1.0-beta.3 (2026-12-04)

- **Smaller director desk**: 5 x 2 blocks instead of 7 x 2, with every key at least as large as before. The module next to the T-bar has two pages, on-air graphics and the cue list (the PAGE key under the transition keys); the cue list is also on the monitor under the camera tiles. A desk placed by an older version keeps its main block and everything it knows; its two outer columns are taken away when it loads (nothing drops).
- **Smooth T-bar**: hold the right button on the handle and drag it with the crosshair (clicking elsewhere on the slot no longer jumps); your own drag is drawn at your frame rate, others' drags and AUTO are drawn between the ticks, including the mix on the screens. The wheel moves 2 % a notch, faster when spun. At the top the pictures swap when you let go there or hold it for a moment.
- Fixed: during AUTO the pictures on the game screens and over HTTP did not mix, they changed at the end.

## 0.1.0-beta.2 (unreleased)

- **The mod id and the jar were renamed**: `directorsystem` is now `minecraft_live_director_system` (the jar is `minecraft-live-director-system-<version>+mc1.20.1.jar`; the display name is the same). Worlds saved with 0.1.0-beta.1 are converted when they are opened: its blocks, items and block entities are read under the new id (desks with their pairings, cue texts and presets, cameras, screens, microphones, control units, the items in chests and inventories with their tags). Config: `config/directorsystem.json` is copied to `config/minecraft_live_director_system.json` the first time (the old file is left).
- **Update the server and the clients together, and delete the old jar** from `mods` (the new one refuses to start next to it and names the conflict).
- Fixed: leaving a world while pictures were being drawn could crash the game.

## 0.1.0-beta.1 (2026-12-01)

First version, for Minecraft 1.20.1 (Fabric, client and server).

- Wireless cameras (32 per desk, 16 keys and a SHIFT page key on the desk and the control unit): studio tripod, slider and jib, with tally lamps (orange on program, green on preview, off otherwise); the lens never changes colour.
- Director Desk (7 x 2) with a cue list for the graphics (8 cues, GO, STORE, CLEAR) and an on-air clock: program and preview buses, CUT, AUTO with a mix length, FTB, T-bar, ON AIR lamp, on-air graphics (lower third, logo, title card, ticker), audience screen routing, a monitor with live preview and program.
- Sound over HTTP for OBS: /program.wav and /camera/N.wav (endless WAV streams), also in the browser-source pages.
- Sound: built-in microphones (not on the slider), external Shotgun / Boom / Lavalier microphones bound to a camera, program sound at the audience screens and in Director Headphones, audio section on the control unit.
- Handheld Camera: the player is the camera, carried on the shoulder, with a viewfinder tally frame.
- Camera Control Unit: joystick (springs back), zoom and track faders, 8 presets per camera, speeds, HOME.
- Audience Screen and Multiview Screen (all cameras live); touching screens join into one picture.
- Pairing Remote for cameras, screens and control units (range 512 blocks by default, `cameraRange` in the server config; the server keeps paired cameras' chunks loaded with a ticket each, `keepCamerasLoaded`, `maxLoadedCameras`; a client without the chunks shows OUT OF VIEW DISTANCE; a moving rig is sent as a small packet for the slots that moved).
- OBS output over HTTP (off by default, localhost only unless enabled): JPEG, MJPEG and HTML pages for the program and each camera. Pictures are drawn by the client.
- Consoles are drawn in code and kept in video memory, like StageDesk.
- Pictures cost less frame rate: a screen or monitor is only drawn while it is in view, faces the player and is near (`feedDistance`); the program camera is drawn 15 times a second, the preview camera 10, every other camera once; one world render per frame at most; all rates drop when the game runs below `targetFps` and rise again with room to spare; `feedQuality` off / low / medium / high.
- VenueSound speakers in the camera microphones (optional, needs a VenueSound with its speaker audio API): what a PA speaker plays is picked up by the microphones in its reach, at (1 - distance / speaker range) times the microphone level, summed and softly limited, one frame every 20 ms per output, in the HTTP sound of each camera and of the program. Screens and headphones do not replay it (the PA already plays it in the room).
- Crane Camera: a long truss crane whose arm is swung by a person at its rear end (right-click the grip; walk round it and look up or down; scroll zooms, Ctrl or Alt + scroll tilts). Inertia and speed limit on the server, smooth on the client, stops in front of solid blocks, the operator is never moved; the head stays level; the monitor at the rear shows the camera's picture and tally; the desk shows `ARM: MANUAL`.
- Self-test (`-Pselftest=true`) with 105 checks, including tally colours and right-clicks on the panel.
- The program over HTTP is 60 pictures a second at 1820 x 1024 by default (`httpHeight` 576, 720, 1024 or 1080 with the width 16:9; `httpFps`; an old `httpWidth` is converted), single cameras 15 a second at 1280 x 720 (`httpCameraFps`). Read-back through a ring of three buffers with fences, compressed on several threads with stb_image_write (`-Pjpeg=imageio` to compare), a frame older than the last one sent is dropped, never sent late; the program rate halves while the game itself runs under 30 fps. `-Pprofile=true` prints where the time goes.
- Cameras beyond the view distance (far cameras): a client with Sodium asks the server for the chunks around the camera of a picture it wants (radius `remoteRadius` 5 = 121 chunks, at most `remoteCamerasPerPlayer` 4 per player and `remoteAreasPerServer` 16 on the server, `remoteChunksPerTick` 4 chunk packets a tick, let go `remoteReleaseSeconds` 10 s after the last request, the desk within `remoteDeskRange` 128 blocks; all in the server config). The server tells the client the slots of its chunk store first, then sends the chunks, block, block entity, light and entity updates follow; the client keeps far chunks when the vanilla view change would forget them. Without Sodium the picture says FAR CAMERAS NEED SODIUM (one chat hint a session); while the chunks come it says LOADING THE VIEW.
- Sodium is an optional dependency (client only); the mod works without it.
- Theatrical Boost is an optional dependency (client only). Players who have Theatrical without it get one chat message with a link, and a line on the desk monitor (`boostNotice` in the config turns both off).
