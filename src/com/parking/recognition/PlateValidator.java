package com.parking.recognition;

import com.parking.model.PlateType;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 中国机动车车牌号格式校验与规范化工具。
 */
public final class PlateValidator {

    public static final String PROVINCES = "京津沪渝冀豫云辽黑湘皖鲁新苏浙赣鄂桂甘晋蒙陕吉闽贵粤青藏川宁琼";
    public static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ"; // 排除 I、O
    public static final String ALPHANUM = "0123456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static final Set<Character> PROVINCE_SET = PROVINCES.chars()
            .mapToObj(c -> (char) c)
            .collect(java.util.stream.Collectors.toSet());

    /** 普通蓝牌/黄牌（7位） */
    private static final Pattern STANDARD_PLATE = Pattern.compile(
            "^[" + PROVINCES + "][A-HJ-NP-Z][A-HJ-NP-Z0-9]{4}[A-HJ-NP-Z0-9挂学警港澳]$"
    );

    /** 新能源绿牌（8位，小型 D/F 开头 或 大型 D/F 结尾） */
    private static final Pattern NEV_PLATE = Pattern.compile(
            "^[" + PROVINCES + "][A-HJ-NP-Z](([DF][A-HJ-NP-Z0-9][0-9]{4})|([0-9]{5}[DF]))$"
    );

    private PlateValidator() {}

    /**
     * 规范化用户输入或识别结果：去空格、去中点、大写转换。
     */
    public static String normalize(String raw) {
        if (raw == null) return "";
        return raw.replaceAll("[\\s·•・.\\-—_]", "").toUpperCase();
    }

    /**
     * 判断是否为合法中国车牌（支持蓝牌/黄牌7位与新能源绿牌8位）。
     */
    public static boolean isValid(String raw) {
        String plate = normalize(raw);
        return STANDARD_PLATE.matcher(plate).matches() || NEV_PLATE.matcher(plate).matches();
    }

    /**
     * 格式化为美观展示字符串（如 "粤B·A1234" 或 "沪A·D12345"）。
     */
    public static String formatForDisplay(String raw) {
        String plate = normalize(raw);
        if (plate.length() >= 3 && PROVINCE_SET.contains(plate.charAt(0))) {
            return plate.substring(0, 2) + "·" + plate.substring(2);
        }
        return plate;
    }

    /**
     * 根据车牌格式与视觉颜色推断最终车牌类型。
     */
    public static PlateType resolvePlateType(String raw, PlateType visualType) {
        String plate = normalize(raw);
        if (NEV_PLATE.matcher(plate).matches() || plate.length() == 8) {
            return PlateType.GREEN;
        }
        if (visualType == PlateType.YELLOW || visualType == PlateType.GREEN || visualType == PlateType.BLUE) {
            return visualType;
        }
        return PlateType.inferFromPlate(plate);
    }

    public static boolean isProvinceChar(char c) {
        return PROVINCE_SET.contains(c);
    }
}
