# Changelog

## 0.1.0 (unreleased)

First version, for Minecraft 1.20.1 (Fabric, client and server).

- Wireless Camera (16 per desk) with a tally light: orange on program, green on preview, off otherwise.
- Director Desk: a 3 x 2 block console operated by right-clicking the controls on the block (mouse wheel on faders), with 16 inputs, PGM and PVW rows, CUT, AUTO, FTB, T-bar, camera control (pan, tilt, zoom) and on-air graphics (lower third, logo, title card, ticker). Live preview and program pictures on its monitor.
- Audience Screen showing the program picture; touching screens join into one picture.
- Pairing Remote for cameras and screens (range 64 blocks).
- OBS output over HTTP (off by default, localhost only unless enabled): JPEG, MJPEG and HTML pages for the program and each camera. Pictures are drawn by the client.
- Self-test (`-Pselftest=true`) with 23 checks, including tally colours and right-clicks on the panel.
