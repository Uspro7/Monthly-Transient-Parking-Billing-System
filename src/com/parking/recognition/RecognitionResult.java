package com.parking.recognition;

import com.parking.model.PlateType;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.List;

/**
 * 车牌识别结果对象，携带主车牌、多目标候选列表及可视化产物（标注原图、裁剪车牌、分割字符）。
 */
public class RecognitionResult {

    /** 单帧图像中检测到的单个车牌目标 */
    public record DetectedPlate(
            String plateNumber,
            PlateType plateType,
            double confidence,
            boolean validFormat,
            Rectangle boundingBox,
            BufferedImage croppedPlateImage
    ) {}

    private final boolean success;
    private final String plateNumber;
    private final PlateType plateType;
    private final double confidence;
    private final boolean validFormat;
    private final String sourceLabel;
    private final String engineName;
    private final long latencyMs;
    private final String message;
    private final Rectangle plateBoundingBox;
    private final BufferedImage originalImage;
    private final BufferedImage annotatedImage;
    private final BufferedImage croppedPlateImage;
    private final List<BufferedImage> segmentedCharImages;
    private final List<DetectedPlate> allDetections;

    public RecognitionResult(boolean success, String plateNumber, PlateType plateType,
                             double confidence, boolean validFormat, String sourceLabel,
                             String engineName, long latencyMs, String message,
                             Rectangle plateBoundingBox, BufferedImage originalImage,
                             BufferedImage annotatedImage, BufferedImage croppedPlateImage,
                             List<BufferedImage> segmentedCharImages) {
        this(success, plateNumber, plateType, confidence, validFormat, sourceLabel, engineName,
                latencyMs, message, plateBoundingBox, originalImage, annotatedImage, croppedPlateImage,
                segmentedCharImages,
                success && plateNumber != null && !plateNumber.isBlank()
                        ? List.of(new DetectedPlate(plateNumber, plateType, confidence, validFormat,
                        plateBoundingBox, croppedPlateImage))
                        : Collections.emptyList());
    }

    public RecognitionResult(boolean success, String plateNumber, PlateType plateType,
                             double confidence, boolean validFormat, String sourceLabel,
                             String engineName, long latencyMs, String message,
                             Rectangle plateBoundingBox, BufferedImage originalImage,
                             BufferedImage annotatedImage, BufferedImage croppedPlateImage,
                             List<BufferedImage> segmentedCharImages,
                             List<DetectedPlate> allDetections) {
        this.success = success;
        this.plateNumber = plateNumber == null ? "" : plateNumber;
        this.plateType = plateType == null ? PlateType.UNKNOWN : plateType;
        this.confidence = Math.max(0.0, Math.min(1.0, confidence));
        this.validFormat = validFormat;
        this.sourceLabel = sourceLabel == null ? "图片文件" : sourceLabel;
        this.engineName = engineName == null ? "" : engineName;
        this.latencyMs = latencyMs;
        this.message = message == null ? "" : message;
        this.plateBoundingBox = plateBoundingBox;
        this.originalImage = originalImage;
        this.annotatedImage = annotatedImage;
        this.croppedPlateImage = croppedPlateImage;
        this.segmentedCharImages = segmentedCharImages == null ? Collections.emptyList() : segmentedCharImages;
        this.allDetections = allDetections == null ? Collections.emptyList() : allDetections;
    }

    public static RecognitionResult failure(String sourceLabel, String engineName, long latencyMs,
                                            BufferedImage original, String reason) {
        return new RecognitionResult(false, "", PlateType.UNKNOWN, 0.0, false,
                sourceLabel, engineName, latencyMs, reason,
                null, original, original, null, Collections.emptyList(), Collections.emptyList());
    }

    public boolean isSuccess() { return success; }
    public String getPlateNumber() { return plateNumber; }
    public PlateType getPlateType() { return plateType; }
    public double getConfidence() { return confidence; }
    public boolean isValidFormat() { return validFormat; }
    public String getSourceLabel() { return sourceLabel; }
    public String getEngineName() { return engineName; }
    public long getLatencyMs() { return latencyMs; }
    public String getMessage() { return message; }
    public Rectangle getPlateBoundingBox() { return plateBoundingBox; }
    public BufferedImage getOriginalImage() { return originalImage; }
    public BufferedImage getAnnotatedImage() { return annotatedImage; }
    public BufferedImage getCroppedPlateImage() { return croppedPlateImage; }
    public List<BufferedImage> getSegmentedCharImages() { return segmentedCharImages; }
    public List<DetectedPlate> getAllDetections() { return allDetections; }
}
