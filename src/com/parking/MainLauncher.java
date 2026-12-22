package com.parking;

import com.parking.ui.Main;

/**
 * 便捷启动器（避免直接运行继承 Application 的类在某些启动方式下报错）。
 */
public class MainLauncher {
    public static void main(String[] args) {
        Main.main(args);
    }
}
