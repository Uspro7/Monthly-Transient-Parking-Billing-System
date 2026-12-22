package com.parking.recognition;

/**
 * 摄像头设备描述符（支持本地 V4L2 摄像头、网络 IP 摄像头快照与模拟演示源）。
 */
public class CameraDevice {

    private final String id;
    private final String displayName;
    private final String path;
    private final boolean realDevice;

    public CameraDevice(String id, String displayName, String path, boolean realDevice) {
        this.id = id;
        this.displayName = displayName;
        this.path = path;
        this.realDevice = realDevice;
    }

    public String getId() { return id; }
    public String getDisplayName() { return displayName; }
    public String getPath() { return path; }
    public boolean isRealDevice() { return realDevice; }

    @Override
    public String toString() {
        return displayName;
    }
}
