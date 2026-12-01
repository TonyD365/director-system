package dev.tonyd365.directorsystem.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.tonyd365.directorsystem.AudioNet;
import dev.tonyd365.directorsystem.DirectorConfig;
import dev.tonyd365.directorsystem.DirectorSystem;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * The OBS output (client side, off by default): /program.jpg and /program.mjpg for the program picture, /camera/N.jpg
 * and /camera/N.mjpg (N = 1..32) for a clean camera picture, /program.html and /camera/N.html as pages for an OBS Browser source.
 * The picture is drawn by this game (see {@link Feeds}) for the desk nearest to the player.
 */
final class HttpOut {
    private HttpOut() {
    }

    static void start(DirectorConfig cfg) {
        try {
            InetAddress bind = cfg.httpAllowNetwork ? InetAddress.getByName("0.0.0.0") : InetAddress.getLoopbackAddress();
            System.setProperty("sun.net.httpserver.nodelay", "true"); // small packets wait for nothing
            HttpServer server = HttpServer.create(new InetSocketAddress(bind, cfg.httpPort), 0);
            server.createContext("/", HttpOut::handle);
            server.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "directorsystem-http");
                t.setDaemon(true);
                return t;
            }));
            AudioMixer.start();
            server.start();
            DirectorSystem.LOGGER.info("OBS output on http://{}:{}/ ({})", cfg.httpAllowNetwork ? "this-computer" : "127.0.0.1", cfg.httpPort,
                    cfg.httpAllowNetwork ? "reachable from the network" : "this computer only");
        } catch (Exception e) {
            DirectorSystem.LOGGER.error("Could not start the OBS output: {}", e.toString());
        }
    }

    private static void send(HttpExchange ex, int code, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(code, body.length);
        try (OutputStream o = ex.getResponseBody()) {
            o.write(body);
        }
    }

    private static void handle(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        try {
            if (path.equals("/")) {
                StringBuilder sb = new StringBuilder("<html><body style='font-family:sans-serif'><h3>Minecraft Live Director System</h3><ul><li><a href='/program.html'>program</a> (<a href='/program.jpg'>jpg</a>, <a href='/program.mjpg'>mjpg</a>, <a href='/program.wav'>wav sound</a>)</li>");
                for (int i = 1; i <= dev.tonyd365.directorsystem.DeskBlockEntity.SLOTS; i++) {
                    sb.append("<li><a href='/camera/").append(i).append(".html'>camera ").append(i).append("</a> (<a href='/camera/").append(i).append(".jpg'>jpg</a>)</li>");
                }
                send(ex, 200, "text/html", sb.append("</ul></body></html>").toString().getBytes(StandardCharsets.UTF_8));
                return;
            }
            boolean program = path.startsWith("/program.");
            int slot = -1;
            if (!program) {
                if (!path.startsWith("/camera/")) {
                    send(ex, 404, "text/plain", "not found".getBytes());
                    return;
                }
                slot = Integer.parseInt(path.substring(8, path.indexOf('.', 8))) - 1;
                if (slot < 0 || slot >= dev.tonyd365.directorsystem.DeskBlockEntity.SLOTS) {
                    send(ex, 404, "text/plain", "no such camera".getBytes());
                    return;
                }
            }
            if (path.endsWith(".wav")) {
                // endless WAV: 48 kHz, mono, 16 bit; sound of the program, or of one camera's microphones
                int bus = program ? AudioNet.PROGRAM : slot;
                ex.getResponseHeaders().set("Content-Type", "audio/wav");
                ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                ex.getResponseHeaders().set("Cache-Control", "no-store");
                ex.sendResponseHeaders(200, 0);
                try (OutputStream o = ex.getResponseBody()) {
                    o.write(AudioMixer.header());
                    int seen = AudioMixer.seq(bus) - 1;
                    while (true) {
                        int now = AudioMixer.seq(bus);
                        if (now == seen) {
                            Thread.sleep(4);
                            continue;
                        }
                        seen = now;
                        o.write(AudioMixer.chunk(bus));
                        o.flush();
                    }
                } catch (IOException | InterruptedException closed) {
                    // the listener went away
                }
            } else if (path.endsWith(".html")) {
                String img = program ? "/program.mjpg" : "/camera/" + (slot + 1) + ".mjpg";
                String wav = program ? "/program.wav" : "/camera/" + (slot + 1) + ".wav";
                send(ex, 200, "text/html", ("<html><body style='margin:0;background:#000'><img src='" + img + "' style='width:100%;height:100%;object-fit:contain'><audio src='" + wav + "' autoplay></audio></body></html>").getBytes());
            } else if (path.endsWith(".jpg")) {
                Feeds.Req r = Feeds.request(program, slot);
                byte[] jpeg = waitFor(r, -1);
                if (jpeg == null) {
                    send(ex, 503, "text/plain", "no picture (no desk nearby, or the camera has no signal)".getBytes());
                } else {
                    send(ex, 200, "image/jpeg", jpeg);
                }
            } else if (path.endsWith(".mjpg")) {
                ex.getResponseHeaders().set("Content-Type", "multipart/x-mixed-replace; boundary=frame");
                ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                ex.sendResponseHeaders(200, 0);
                Feeds.Req r = Feeds.request(program, slot);
                int seen = -1;
                try (OutputStream o = ex.getResponseBody()) {
                    while (true) {
                        byte[] jpeg = waitFor(r, seen);
                        if (jpeg == null) {
                            continue;
                        }
                        seen = r.seq;
                        var part = new java.io.ByteArrayOutputStream(jpeg.length + 128);
                        part.write(("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + jpeg.length + "\r\n\r\n").getBytes());
                        part.write(jpeg);
                        part.write("\r\n".getBytes());
                        part.writeTo(o);
                        o.flush();
                    }
                } catch (IOException closed) {
                    // the viewer went away
                }
            } else {
                send(ex, 404, "text/plain", "not found".getBytes());
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            send(ex, 400, "text/plain", ("bad request: " + e).getBytes());
        }
    }

    /** Waits (up to 3 s) for a JPEG newer than {@code seen}. */
    private static byte[] waitFor(Feeds.Req r, int seen) {
        long end = System.currentTimeMillis() + 3000;
        while (System.currentTimeMillis() < end) {
            r.touch();
            byte[] j = r.jpeg;
            if (j != null && r.seq != seen) {
                return j;
            }
            try {
                synchronized (r) {
                    if (r.jpeg == null || r.seq == seen) {
                        r.wait(100);
                    }
                }
            } catch (InterruptedException e) {
                return null;
            }
        }
        return null;
    }
}
