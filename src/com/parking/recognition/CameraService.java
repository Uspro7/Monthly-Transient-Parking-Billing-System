package com.parking.recognition;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** 本地 V4L2 摄像头设备发现与常驻 MJPEG 视频流管理（引用计数共享）。 */
public class CameraService {

    private final Map<String, LocalCameraStream> activeStreams = new ConcurrentHashMap<>();

    public LocalCameraStream acquireStream(String devicePath) throws IOException {
        if (!isFfmpegAvailable()) {
            throw new IOException("未安装 ffmpeg，无法开启本地摄像头流。");
        }
        synchronized (activeStreams) {
            LocalCameraStream stream = activeStreams.computeIfAbsent(devicePath, LocalCameraStream::new);
            stream.startIfNeeded();
            return stream;
        }
    }

    public void releaseStream(String devicePath) {
        if (devicePath == null || devicePath.isBlank()) return;
        synchronized (activeStreams) {
            LocalCameraStream stream = activeStreams.get(devicePath);
            if (stream != null && stream.release()) {
                activeStreams.remove(devicePath);
            }
        }
    }

    public void closeAllStreams() {
        synchronized (activeStreams) {
            activeStreams.values().forEach(LocalCameraStream::forceClose);
            activeStreams.clear();
        }
    }

    public List<CameraDevice> listDevices() {
        List<CameraDevice> devices = new ArrayList<>();
        Path devDir = Path.of("/dev");
        if (!Files.isDirectory(devDir)) return devices;
        try (Stream<Path> s = Files.list(devDir)) {
            List<Path> nodes = s.filter(p -> p.getFileName().toString().startsWith("video")).sorted().toList();
            String v4l2Info = queryV4l2Names();
            for (Path p : nodes) {
                String node = p.toString();
                String label = v4l2Info.contains(node)
                        ? extractDeviceName(v4l2Info, node) + " [" + node + "]"
                        : "本地摄像头 (" + node + ")";
                devices.add(new CameraDevice(node, label, node, true));
            }
        } catch (IOException ignored) {
        }
        return devices;
    }

    public boolean isFfmpegAvailable() {
        try {
            Process p = new ProcessBuilder("which", "ffmpeg").start();
            return p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    private String queryV4l2Names() {
        try {
            Process p = new ProcessBuilder("v4l2-ctl", "--list-devices").redirectErrorStream(true).start();
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append("\n");
            }
            p.waitFor(2, TimeUnit.SECONDS);
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private String extractDeviceName(String v4l2Output, String nodePath) {
        String title = "本地摄像头";
        for (String line : v4l2Output.split("\n")) {
            if (!line.startsWith("\t") && !line.startsWith("  ") && !line.isBlank()) {
                title = line.replaceAll(":$", "").trim();
            } else if (line.trim().equals(nodePath)) {
                return title;
            }
        }
        return "本地摄像头";
    }
}
