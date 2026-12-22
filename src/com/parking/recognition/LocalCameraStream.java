package com.parking.recognition;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 本地 V4L2 摄像头常驻 MJPEG 视频流（替代每次抓拍冷启动 ffmpeg 进程）。
 *
 * 特性：
 * - 单设备仅开启 1 个常驻 ffmpeg 子进程，输出限幅 960px / 12FPS MJPEG 管道；
 * - 后台线程持续解析 JPEG 帧并覆盖 latestFrame（零队列积压，始终取最新画面）；
 * - 内置 32x18 网格极速灰度帧差检测（<0.1ms），用于静止画面跳过 LPR 推理；
 * - 引用计数安全关闭，切换模式或退出程序时立即释放 /dev/video*。
 */
public class LocalCameraStream {

    public record FramePacket(BufferedImage image, long seq, long timestampMs) {}

    private final String devicePath;
    private final AtomicReference<FramePacket> latestFrame = new AtomicReference<>();
    private final AtomicLong frameSeq = new AtomicLong(0);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicReference<String> lastError = new AtomicReference<>("");

    private volatile Process process;
    private Thread readerThread;
    private int refCount = 0;

    public LocalCameraStream(String devicePath) {
        this.devicePath = devicePath;
    }

    public String getDevicePath() {
        return devicePath;
    }

    public FramePacket getLatestFrame() {
        return latestFrame.get();
    }

    public String getLastError() {
        return lastError.get();
    }

    public boolean isRunning() {
        return running.get() && process != null && process.isAlive();
    }

    public synchronized void startIfNeeded() throws IOException {
        refCount++;
        if (isRunning()) {
            return;
        }
        if (devicePath == null || devicePath.isBlank()) {
            refCount--;
            throw new IOException("未指定摄像头设备路径。");
        }
        if (!Files.exists(Path.of(devicePath))) {
            refCount--;
            throw new IOException("未找到摄像头设备：" + devicePath);
        }

        lastError.set("");
        // 不强制指定 -video_size，避免虚拟摄像头(v4l2loopback)或特殊USB镜头分辨率协商失败
        ProcessBuilder pb = new ProcessBuilder(
                "ffmpeg", "-hide_banner", "-loglevel", "error",
                "-fflags", "nobuffer",
                "-flags", "low_delay",
                "-f", "v4l2",
                "-i", devicePath,
                "-vf", "scale=w='min(960,iw)':h=-2",
                "-r", "12",
                "-f", "mjpeg",
                "-q:v", "5",
                "pipe:1"
        );
        Process p = pb.start();
        this.process = p;
        running.set(true);

        // 错误输出后台吸收线程，防止 stderr 缓冲阻塞 ffmpeg
        Thread errThread = new Thread(() -> {
            ByteArrayOutputStream errBuf = new ByteArrayOutputStream();
            try (InputStream es = p.getErrorStream()) {
                byte[] buf = new byte[512];
                int n;
                while ((n = es.read(buf)) != -1) {
                    if (errBuf.size() < 4096) {
                        errBuf.write(buf, 0, n);
                        lastError.set(errBuf.toString(StandardCharsets.UTF_8).trim());
                    }
                }
            } catch (IOException ignored) {
            }
        }, "cam-err-" + devicePath);
        errThread.setDaemon(true);
        errThread.start();

        // MJPEG 帧解析守护线程（寻找 SOI 0xFFD8 -> EOI 0xFFD9）
        readerThread = new Thread(() -> readMjpegLoop(p), "cam-stream-" + devicePath);
        readerThread.setDaemon(true);
        readerThread.start();
    }

    private void readMjpegLoop(Process p) {
        ByteArrayOutputStream frameBuf = new ByteArrayOutputStream(64 * 1024);
        boolean inFrame = false;
        int prev = -1;

        try (BufferedInputStream is = new BufferedInputStream(p.getInputStream(), 32 * 1024)) {
            int cur;
            while (running.get() && (cur = is.read()) != -1) {
                if (!inFrame) {
                    if (prev == 0xFF && cur == 0xD8) {
                        frameBuf.reset();
                        frameBuf.write(0xFF);
                        frameBuf.write(0xD8);
                        inFrame = true;
                    }
                } else {
                    frameBuf.write(cur);
                    if (prev == 0xFF && cur == 0xD9) {
                        byte[] jpeg = frameBuf.toByteArray();
                        inFrame = false;
                        // 仅当长度合理时解码，避免损坏帧
                        if (jpeg.length > 1024) {
                            BufferedImage img = ImageIO.read(new ByteArrayInputStream(jpeg));
                            if (img != null) {
                                long seq = frameSeq.incrementAndGet();
                                latestFrame.set(new FramePacket(img, seq, System.currentTimeMillis()));
                            }
                        }
                        frameBuf.reset();
                    } else if (frameBuf.size() > 3 * 1024 * 1024) {
                        // 异常超大未闭合帧保护
                        inFrame = false;
                        frameBuf.reset();
                    }
                }
                prev = cur;
            }
        } catch (IOException ignored) {
        } finally {
            running.set(false);
            if (p.isAlive()) {
                p.destroy();
            }
        }
    }

    public synchronized boolean release() {
        refCount = Math.max(0, refCount - 1);
        if (refCount == 0) {
            forceClose();
            return true;
        }
        return false;
    }

    public synchronized void forceClose() {
        running.set(false);
        refCount = 0;
        Process p = this.process;
        this.process = null;
        if (p != null && p.isAlive()) {
            p.destroy();
            try {
                if (!p.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    p.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                p.destroyForcibly();
            }
        }
        latestFrame.set(null);
    }

    /**
     * 极速计算两帧之间的平均亮度变化幅度（0~255），采样 32x18 网格，耗时 <0.1ms。
     * 用于判定画面是否静止，静止时直接跳过耗时的 HyperLPR3 ONNX 推理。
     */
    public static double computeMotionScore(BufferedImage a, BufferedImage b) {
        if (a == null || b == null) return 255.0;
        int gw = 32, gh = 18;
        int aw = a.getWidth(), ah = a.getHeight();
        int bw = b.getWidth(), bh = b.getHeight();
        long sum = 0;
        int samples = 0;
        for (int gy = 0; gy < gh; gy++) {
            int ay = Math.min(ah - 1, (gy * ah + ah / 2) / gh);
            int by = Math.min(bh - 1, (gy * bh + bh / 2) / gh);
            for (int gx = 0; gx < gw; gx++) {
                int ax = Math.min(aw - 1, (gx * aw + aw / 2) / gw);
                int bx = Math.min(bw - 1, (gx * bw + bw / 2) / gw);
                int lumA = lum(a.getRGB(ax, ay));
                int lumB = lum(b.getRGB(bx, by));
                sum += Math.abs(lumA - lumB);
                samples++;
            }
        }
        return samples == 0 ? 255.0 : (double) sum / samples;
    }

    private static int lum(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }
}
