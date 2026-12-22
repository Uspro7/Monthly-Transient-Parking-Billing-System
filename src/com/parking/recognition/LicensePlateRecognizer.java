package com.parking.recognition;

import java.awt.image.BufferedImage;

/**
 * 车牌识别引擎统一接口（策略模式），支持无缝替换或串联内置 Java 引擎与外部 OCR/AI 模型。
 */
public interface LicensePlateRecognizer {

    /** 引擎展示名称 */
    String getEngineName();

    /** 判断当前运行环境下该识别引擎是否可用 */
    boolean isAvailable();

    /** 对输入图像执行车牌定位与字符识别 */
    RecognitionResult recognize(BufferedImage image, String sourceLabel);

    /** 释放后端资源（如本地常驻推理服务） */
    default void shutdown() {}
}
