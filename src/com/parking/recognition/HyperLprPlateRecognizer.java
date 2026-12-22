package com.parking.recognition;

import ai.onnxruntime.*;
import com.parking.model.PlateType;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.FloatBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/**
 * 纯 Java 进程内 HyperLPR3 (ONNX Runtime) 车牌识别引擎：
 * 零 Python、零外部进程、完全离线；包含 YOLOv5 多任务检测+NMS、四点透视矫正、颜色分类与 CTC 解码。
 */
public class HyperLprPlateRecognizer implements LicensePlateRecognizer {

    private static final int DET_SIZE = 640, CLS_SIZE = 96, REC_H = 48, REC_W = 160;
    private static final float DET_CONF = 0.25f, DET_NMS = 0.50f;
    private static final String[] TOKENS = {
            "blank", "'", "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
            "A", "B", "C", "D", "E", "F", "G", "H", "J", "K", "L", "M", "N",
            "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z",
            "云", "京", "冀", "吉", "学", "宁", "川", "挂", "新", "晋", "桂", "民",
            "沪", "津", "浙", "渝", "港", "湘", "琼", "甘", "皖", "粤", "航", "苏",
            "蒙", "藏", "警", "豫", "贵", "赣", "辽", "鄂", "闽", "陕", "青", "鲁",
            "黑", "领", "使", "澳"
    };

    private final Path modelsDir;
    private OrtEnvironment env;
    private OrtSession detSession, recSession, clsSession;
    private String detIn, detOut, recIn, recOut, clsIn, clsOut;
    private volatile boolean closed;

    public HyperLprPlateRecognizer(Path projectDir) {
        this.modelsDir = projectDir.resolve("resources").resolve("models");
    }

    @Override public String getEngineName() { return "HyperLPR3 (Java ONNX)"; }

    @Override
    public boolean isAvailable() {
        return Files.isRegularFile(modelsDir.resolve("y5fu_640x_sim.onnx"))
                && Files.isRegularFile(modelsDir.resolve("rpv3_mdict_160_r3.onnx"))
                && Files.isRegularFile(modelsDir.resolve("litemodel_cls_96x_r1.onnx"));
    }

    private synchronized void ensureInit() throws OrtException {
        if (closed) throw new IllegalStateException("识别引擎已关闭");
        if (detSession != null) return;
        env = OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR, "HyperLPR3");
        try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions()) {
            opts.setIntraOpNumThreads(Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
            opts.setSessionLogLevel(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR);
            detSession = env.createSession(modelsDir.resolve("y5fu_640x_sim.onnx").toString(), opts);
            recSession = env.createSession(modelsDir.resolve("rpv3_mdict_160_r3.onnx").toString(), opts);
            clsSession = env.createSession(modelsDir.resolve("litemodel_cls_96x_r1.onnx").toString(), opts);
            detIn = detSession.getInputNames().iterator().next();
            detOut = detSession.getOutputNames().iterator().next();
            recIn = recSession.getInputNames().iterator().next();
            recOut = recSession.getOutputNames().iterator().next();
            clsIn = clsSession.getInputNames().iterator().next();
            clsOut = clsSession.getOutputNames().iterator().next();
        }
    }

    @Override
    public synchronized void shutdown() {
        closed = true;
        closeQuietly(detSession); closeQuietly(recSession); closeQuietly(clsSession);
        detSession = recSession = clsSession = null;
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c != null) try { c.close(); } catch (Exception ignored) {}
    }

    @Override
    public RecognitionResult recognize(BufferedImage image, String sourceLabel) {
        long t0 = System.nanoTime();
        if (image == null) return RecognitionResult.failure(sourceLabel, getEngineName(), 0, null, "空图像");
        if (!isAvailable()) return RecognitionResult.failure(sourceLabel, getEngineName(), 0, image, "缺少 ONNX 模型文件");
        try {
            ensureInit();
            int imgW = image.getWidth(), imgH = image.getHeight();
            List<RawDet> rawDets = detect(image);
            List<RecognitionResult.DetectedPlate> results = new ArrayList<>();

            for (RawDet d : rawDets) {
                int x1 = clamp(Math.round(d.x1), 0, imgW - 1), y1 = clamp(Math.round(d.y1), 0, imgH - 1);
                int x2 = clamp(Math.round(d.x2), 0, imgW), y2 = clamp(Math.round(d.y2), 0, imgH);
                int bw = x2 - x1, bh = y2 - y1;
                if (bw < 28 || bh < 12) continue;

                BufferedImage pad = warpPlate(image, d.pts);
                RecOut rec = d.layer == 1 ? recognizeDouble(pad) : recognizeSingle(pad);
                String text = rec.text.trim().toUpperCase();
                if (rec.conf < 0.55f || text.length() < 7) continue;
                if (text.length() == 9 && text.charAt(0) > 127 && text.charAt(1) > 127) text = text.substring(1);

                String norm = PlateValidator.normalize(text);
                if (norm.isEmpty()) continue;
                PlateType pt = PlateValidator.resolvePlateType(norm, classifyPlate(pad, norm));
                Rectangle box = new Rectangle(x1, y1, Math.max(1, bw), Math.max(1, bh));
                BufferedImage crop = cropPadded(image, box);
                results.add(new RecognitionResult.DetectedPlate(norm, pt, Math.min(0.9999, Math.max(0.0, rec.conf)),
                        PlateValidator.isValid(norm), box, crop));
            }

            double imgArea = Math.max(1.0, (double) imgW * imgH);
            results.sort((a, b) -> Double.compare(rank(b, imgArea), rank(a, imgArea)));
            long ms = Math.round((System.nanoTime() - t0) / 1_000_000.0);
            if (results.isEmpty()) return RecognitionResult.failure(sourceLabel, getEngineName(), ms, image, "未检出车牌");
            var top = results.get(0);
            return new RecognitionResult(true, top.plateNumber(), top.plateType(), top.confidence(), top.validFormat(),
                    sourceLabel, getEngineName(), ms, String.format("%s · %.1f%% · %dms", top.plateNumber(), top.confidence() * 100, ms),
                    top.boundingBox(), image, annotateAllDetections(image, results, 0), top.croppedPlateImage(), List.of(), results);
        } catch (Exception e) {
            long ms = Math.round((System.nanoTime() - t0) / 1_000_000.0);
            return RecognitionResult.failure(sourceLabel, getEngineName(), ms, image, "ONNX 推理失败: " + e.getMessage());
        }
    }

    private static double rank(RecognitionResult.DetectedPlate p, double imgArea) {
        Rectangle b = p.boundingBox();
        double area = b == null ? 1.0 : Math.max(1.0, (double) b.width * b.height);
        return p.confidence() * 0.65 + Math.min(1.0, (area / imgArea) * 30.0) * 0.35;
    }

    // ==================== 1. YOLOv5 多任务车牌与四点检测 ====================
    private List<RawDet> detect(BufferedImage src) throws OrtException {
        int w = src.getWidth(), h = src.getHeight();
        double r = Math.min(DET_SIZE / (double) h, DET_SIZE / (double) w);
        int nw = Math.max(1, (int) (w * r)), nh = Math.max(1, (int) (h * r));
        int left = (DET_SIZE - nw) / 2, top = (DET_SIZE - nh) / 2;

        BufferedImage canvas = new BufferedImage(DET_SIZE, DET_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        g.setColor(Color.BLACK); g.fillRect(0, 0, DET_SIZE, DET_SIZE);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, left, top, nw, nh, null); g.dispose();

        float[] tensor = packCHW(canvas, DET_SIZE, DET_SIZE, true, false);
        try (OnnxTensor in = OnnxTensor.createTensor(env, FloatBuffer.wrap(tensor), new long[]{1, 3, DET_SIZE, DET_SIZE});
             OrtSession.Result out = detSession.run(Map.of(detIn, in), Set.of(detOut))) {
            float[][][] dets = (float[][][]) out.get(0).getValue();
            List<RawDet> cands = new ArrayList<>();
            for (float[] row : dets[0]) {
                float obj = row[4];
                if (obj <= DET_CONF) continue;
                float p0 = row[13] * obj, p1 = row[14] * obj;
                float score = Math.max(p0, p1);
                int layer = p1 > p0 ? 1 : 0;
                float hw = row[2] * 0.5f, hh = row[3] * 0.5f;
                float[] pts = new float[8];
                System.arraycopy(row, 5, pts, 0, 8);
                cands.add(new RawDet(row[0] - hw, row[1] - hh, row[0] + hw, row[1] + hh, score, pts, layer));
            }
            cands.sort((a, b) -> Float.compare(b.score, a.score));
            List<RawDet> kept = new ArrayList<>();
            boolean[] sup = new boolean[cands.size()];
            for (int i = 0; i < cands.size(); i++) {
                if (sup[i]) continue;
                RawDet a = cands.get(i);
                kept.add(restore(a, r, left, top));
                for (int j = i + 1; j < cands.size(); j++) {
                    if (!sup[j] && iou(a, cands.get(j)) > DET_NMS) sup[j] = true;
                }
            }
            return kept;
        }
    }

    private static RawDet restore(RawDet d, double r, int left, int top) {
        float[] pts = new float[8];
        for (int i = 0; i < 4; i++) {
            pts[i * 2] = (float) ((d.pts[i * 2] - left) / r);
            pts[i * 2 + 1] = (float) ((d.pts[i * 2 + 1] - top) / r);
        }
        return new RawDet((float) ((d.x1 - left) / r), (float) ((d.y1 - top) / r),
                (float) ((d.x2 - left) / r), (float) ((d.y2 - top) / r), d.score, pts, d.layer);
    }

    private static float iou(RawDet a, RawDet b) {
        float ix1 = Math.max(a.x1, b.x1), iy1 = Math.max(a.y1, b.y1);
        float ix2 = Math.min(a.x2, b.x2), iy2 = Math.min(a.y2, b.y2);
        float inter = Math.max(0f, ix2 - ix1) * Math.max(0f, iy2 - iy1);
        float ua = Math.max(0f, a.x2 - a.x1) * Math.max(0f, a.y2 - a.y1)
                + Math.max(0f, b.x2 - b.x1) * Math.max(0f, b.y2 - b.y1) - inter;
        return ua <= 0f ? 0f : inter / ua;
    }

    // ==================== 2. 四角点透视矫正 ====================
    private static BufferedImage warpPlate(BufferedImage src, float[] pts) {
        double w1 = Math.hypot(pts[0] - pts[2], pts[1] - pts[3]);
        double w2 = Math.hypot(pts[4] - pts[6], pts[5] - pts[7]);
        double h1 = Math.hypot(pts[0] - pts[6], pts[1] - pts[7]);
        double h2 = Math.hypot(pts[2] - pts[4], pts[3] - pts[5]);
        int cw = Math.max(8, (int) Math.max(w1, w2)), ch = Math.max(8, (int) Math.max(h1, h2));
        // 求解 dst(0,0),(cw,0),(cw,ch),(0,ch) -> src 四角点的单应矩阵 H
        double[] H = solveHomography(
                new double[]{0, cw, cw, 0}, new double[]{0, 0, ch, ch},
                new double[]{pts[0], pts[2], pts[4], pts[6]}, new double[]{pts[1], pts[3], pts[5], pts[7]});
        int sw = src.getWidth(), sh = src.getHeight();
        BufferedImage dst = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_RGB);
        if (H == null) {
            Graphics2D g = dst.createGraphics();
            int bx = clamp((int) Math.min(Math.min(pts[0], pts[2]), Math.min(pts[4], pts[6])), 0, sw - 1);
            int by = clamp((int) Math.min(Math.min(pts[1], pts[3]), Math.min(pts[5], pts[7])), 0, sh - 1);
            int bw = clamp((int) Math.max(Math.max(pts[0], pts[2]), Math.max(pts[4], pts[6])) - bx, 1, sw - bx);
            int bh = clamp((int) Math.max(Math.max(pts[1], pts[3]), Math.max(pts[5], pts[7])) - by, 1, sh - by);
            g.drawImage(src.getSubimage(bx, by, bw, bh), 0, 0, cw, ch, null); g.dispose();
            return dst;
        }
        for (int y = 0; y < ch; y++) {
            for (int x = 0; x < cw; x++) {
                double denom = H[6] * x + H[7] * y + 1.0;
                double sx = (H[0] * x + H[1] * y + H[2]) / denom;
                double sy = (H[3] * x + H[4] * y + H[5]) / denom;
                dst.setRGB(x, y, sampleBilinear(src, sw, sh, sx, sy));
            }
        }
        if (ch / (double) cw >= 1.5) {
            BufferedImage rot = new BufferedImage(ch, cw, BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < ch; y++) for (int x = 0; x < cw; x++) rot.setRGB(y, cw - 1 - x, dst.getRGB(x, y));
            return rot;
        }
        return dst;
    }

    private static int sampleBilinear(BufferedImage src, int w, int h, double x, double y) {
        int x0 = clamp((int) Math.floor(x), 0, w - 1), y0 = clamp((int) Math.floor(y), 0, h - 1);
        int x1 = clamp(x0 + 1, 0, w - 1), y1 = clamp(y0 + 1, 0, h - 1);
        double fx = Math.max(0, Math.min(1, x - Math.floor(x))), fy = Math.max(0, Math.min(1, y - Math.floor(y)));
        int c00 = src.getRGB(x0, y0), c10 = src.getRGB(x1, y0), c01 = src.getRGB(x0, y1), c11 = src.getRGB(x1, y1);
        int r = bilerp((c00 >> 16) & 255, (c10 >> 16) & 255, (c01 >> 16) & 255, (c11 >> 16) & 255, fx, fy);
        int g = bilerp((c00 >> 8) & 255, (c10 >> 8) & 255, (c01 >> 8) & 255, (c11 >> 8) & 255, fx, fy);
        int b = bilerp(c00 & 255, c10 & 255, c01 & 255, c11 & 255, fx, fy);
        return (r << 16) | (g << 8) | b;
    }

    private static int bilerp(int c00, int c10, int c01, int c11, double fx, double fy) {
        double v = (c00 * (1 - fx) + c10 * fx) * (1 - fy) + (c01 * (1 - fx) + c11 * fx) * fy;
        return clamp((int) Math.round(v), 0, 255);
    }

    private static double[] solveHomography(double[] sx, double[] sy, double[] dx, double[] dy) {
        double[][] a = new double[8][9];
        for (int i = 0; i < 4; i++) {
            double x = sx[i], y = sy[i], u = dx[i], v = dy[i];
            a[i * 2] = new double[]{x, y, 1, 0, 0, 0, -u * x, -u * y, u};
            a[i * 2 + 1] = new double[]{0, 0, 0, x, y, 1, -v * x, -v * y, v};
        }
        for (int col = 0; col < 8; col++) {
            int piv = col;
            for (int r = col + 1; r < 8; r++) if (Math.abs(a[r][col]) > Math.abs(a[piv][col])) piv = r;
            if (Math.abs(a[piv][col]) < 1e-10) return null;
            double[] tmp = a[col]; a[col] = a[piv]; a[piv] = tmp;
            double d = a[col][col];
            for (int j = col; j <= 8; j++) a[col][j] /= d;
            for (int r = 0; r < 8; r++) {
                if (r == col) continue;
                double f = a[r][col];
                for (int j = col; j <= 8; j++) a[r][j] -= f * a[col][j];
            }
        }
        double[] h = new double[8];
        for (int i = 0; i < 8; i++) h[i] = a[i][8];
        return h;
    }

    // ==================== 3. OCR 识别与 CTC 解码 ====================
    private RecOut recognizeDouble(BufferedImage pad) throws OrtException {
        int line = Math.max(1, (int) (pad.getHeight() * 0.4));
        RecOut top = recognizeSingle(pad.getSubimage(0, 0, pad.getWidth(), line));
        RecOut bot = recognizeSingle(pad.getSubimage(0, line, pad.getWidth(), Math.max(1, pad.getHeight() - line)));
        return new RecOut(top.text + bot.text, (top.conf + bot.conf) * 0.5f);
    }

    private RecOut recognizeSingle(BufferedImage pad) throws OrtException {
        int rw = Math.min(REC_W, Math.max(48, (int) Math.ceil(REC_H * (pad.getWidth() / (double) Math.max(1, pad.getHeight())))));
        BufferedImage res = resize(pad, rw, REC_H);
        // HyperLPR3 OCR 模型使用 BGR 顺序，(val - 127.5) / 127.5，右侧补 0
        float[] tensor = new float[3 * REC_H * REC_W];
        int hw = REC_H * REC_W;
        for (int y = 0; y < REC_H; y++) {
            for (int x = 0; x < rw; x++) {
                int rgb = res.getRGB(x, y);
                int idx = y * REC_W + x;
                tensor[idx] = ((rgb & 255) - 127.5f) / 127.5f;
                tensor[hw + idx] = (((rgb >> 8) & 255) - 127.5f) / 127.5f;
                tensor[2 * hw + idx] = (((rgb >> 16) & 255) - 127.5f) / 127.5f;
            }
        }
        try (OnnxTensor in = OnnxTensor.createTensor(env, FloatBuffer.wrap(tensor), new long[]{1, 3, REC_H, REC_W});
             OrtSession.Result out = recSession.run(Map.of(recIn, in), Set.of(recOut))) {
            float[][][] logits = (float[][][]) out.get(0).getValue();
            StringBuilder sb = new StringBuilder();
            float confSum = 0; int cnt = 0, prev = -1;
            for (float[] step : logits[0]) {
                int best = 0; float bestProb = step[0];
                for (int c = 1; c < step.length; c++) if (step[c] > bestProb) { bestProb = step[c]; best = c; }
                if (best != 0 && best != prev && best < TOKENS.length) {
                    sb.append(TOKENS[best]); confSum += bestProb; cnt++;
                }
                prev = best;
            }
            return new RecOut(sb.toString(), cnt == 0 ? 0f : confSum / cnt);
        }
    }

    // ==================== 4. 颜色分类 ====================
    private PlateType classifyPlate(BufferedImage pad, String text) throws OrtException {
        if (text.length() == 8) return PlateType.GREEN;
        if (text.contains("学")) return PlateType.BLUE;
        if (text.startsWith("WJ") || text.contains("警") || text.contains("港") || text.contains("澳") || text.contains("粤Z"))
            return PlateType.BLUE;
        BufferedImage res = resize(pad, CLS_SIZE, CLS_SIZE);
        // HyperLPR3 颜色分类模型使用 BGR 顺序，/ 255.0
        float[] tensor = packCHW(res, CLS_SIZE, CLS_SIZE, false, false);
        try (OnnxTensor in = OnnxTensor.createTensor(env, FloatBuffer.wrap(tensor), new long[]{1, 3, CLS_SIZE, CLS_SIZE});
             OrtSession.Result out = clsSession.run(Map.of(clsIn, in), Set.of(clsOut))) {
            float[][] scores = (float[][]) out.get(0).getValue();
            int best = 0;
            for (int i = 1; i < scores[0].length; i++) if (scores[0][i] > scores[0][best]) best = i;
            return best == 1 ? PlateType.GREEN : (best == 2 ? PlateType.YELLOW : PlateType.BLUE);
        }
    }

    // ==================== 5. 图像工具与标注渲染 ====================
    private static float[] packCHW(BufferedImage img, int w, int h, boolean rgbOrder, boolean centerNorm) {
        float[] out = new float[3 * h * w];
        int hw = w * h;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = img.getRGB(x, y), idx = y * w + x;
                float r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                if (centerNorm) { r = (r - 127.5f) / 127.5f; g = (g - 127.5f) / 127.5f; b = (b - 127.5f) / 127.5f; }
                else { r /= 255f; g /= 255f; b /= 255f; }
                out[idx] = rgbOrder ? r : b;
                out[hw + idx] = g;
                out[2 * hw + idx] = rgbOrder ? b : r;
            }
        }
        return out;
    }

    private static BufferedImage resize(BufferedImage src, int w, int h) {
        BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null); g.dispose();
        return dst;
    }

    private static BufferedImage cropPadded(BufferedImage src, Rectangle b) {
        int px = Math.max(4, (int) (b.width * 0.04)), py = Math.max(3, (int) (b.height * 0.08));
        int x1 = clamp(b.x - px, 0, src.getWidth() - 1), y1 = clamp(b.y - py, 0, src.getHeight() - 1);
        int x2 = clamp(b.x + b.width + px, x1 + 1, src.getWidth()), y2 = clamp(b.y + b.height + py, y1 + 1, src.getHeight());
        BufferedImage copy = new BufferedImage(x2 - x1, y2 - y1, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics(); g.drawImage(src.getSubimage(x1, y1, x2 - x1, y2 - y1), 0, 0, null); g.dispose();
        return copy;
    }

    public static BufferedImage annotateAllDetections(BufferedImage src, List<RecognitionResult.DetectedPlate> dets, int activeIdx) {
        BufferedImage copy = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int sw = Math.max(2, Math.min(5, src.getWidth() / 320));
        g.setFont(new Font("Source Han Sans CN", Font.BOLD, Math.max(13, Math.min(22, src.getWidth() / 54))));
        FontMetrics fm = g.getFontMetrics();
        for (int i = 0; i < dets.size(); i++) {
            var d = dets.get(i); Rectangle b = d.boundingBox(); if (b == null) continue;
            boolean act = i == activeIdx;
            g.setStroke(new BasicStroke(act ? sw + 1 : sw));
            g.setColor(act ? new Color(0x00D084) : new Color(0x94A3B8));
            g.drawRect(b.x, b.y, b.width, b.height);
            String tag = PlateValidator.formatForDisplay(d.plateNumber()) + String.format(" %.1f%%", d.confidence() * 100);
            int tw = fm.stringWidth(tag) + 12, th = fm.getHeight() + 4;
            int tx = Math.max(4, Math.min(copy.getWidth() - tw - 4, b.x));
            int ty = b.y - th - 4 < 4 ? Math.min(copy.getHeight() - th - 4, b.y + b.height + 4) : b.y - th - 4;
            g.setColor(act ? new Color(16, 24, 32, 232) : new Color(30, 41, 59, 195));
            g.fillRect(tx, ty, tw, th);
            g.setColor(act ? new Color(0x00F0A0) : Color.WHITE); g.fillRect(tx, ty, 3, th);
            g.setColor(Color.WHITE); g.drawString(tag, tx + 7, ty + fm.getAscent() + 2);
        }
        g.dispose(); return copy;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
    private record RawDet(float x1, float y1, float x2, float y2, float score, float[] pts, int layer) {}
    private record RecOut(String text, float conf) {}
}
