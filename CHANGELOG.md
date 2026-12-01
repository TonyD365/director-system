# Changelog

## 0.1.0 (unreleased)

First version, for Minecraft 1.20.1 (Fabric, client and server).

- Wireless cameras (16 per desk): studio tripod, slider and jib, with tally lamps (orange on program, green on preview, off otherwise); the lens never changes colour.
- Director Desk (7 x 2) with a cue list for the graphics (8 cues, GO, STORE, CLEAR) and an on-air clock: program and preview buses, CUT, AUTO with a mix length, FTB, T-bar, ON AIR lamp, on-air graphics (lower third, logo, title card, ticker), audience screen routing, a monitor with live preview and program.
- Sound over HTTP for OBS: /program.wav and /camera/N.wav (endless WAV streams), also in the browser-source pages.
- Sound: built-in microphones (not on the slider), external Shotgun / Boom / Lavalier microphones bound to a camera, program sound at the audience screens and in Director Headphones, audio section on the control unit.
- Handheld Camera: the player is the camera, carried on the shoulder, with a viewfinder tally frame.
- Camera Control Unit: joystick (springs back), zoom and track faders, 8 presets per camera, speeds, HOME.
- Audience Screen and Multiview Screen (all cameras live); touching screens join into one picture.
- Pairing Remote for cameras, screens and control units (range 64 blocks).
- OBS output over HTTP (off by default, localhost only unless enabled): JPEG, MJPEG and HTML pages for the program and each camera. Pictures are drawn by the client.
- Consoles are drawn in code and kept in video memory, like StageDesk.
- Pictures cost less frame rate: a screen or monitor is only drawn while it is in view, faces the player and is near (`feedDistance`); the program camera is drawn 15 times a second, the preview camera 10, every other camera once; one world render per frame at most; all rates drop when the game runs below `targetFps` and rise again with room to spare; `feedQuality` off / low / medium / high.
- The HTTP output is sharper: 1280 x 720 by default (`httpWidth` 960, 1280 or 1920, `httpQuality` for the JPEG), read back from the GPU without waiting and compressed on another thread. The pictures on screens in the world stay small.
- Self-test (`-Pselftest=true`) with 54 checks, including tally colours and right-clicks on the panel.
