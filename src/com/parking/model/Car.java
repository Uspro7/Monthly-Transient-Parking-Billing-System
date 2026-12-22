package com.parking.model;

import java.math.BigDecimal;

/**
 * 小型燃油汽车（继承自 Vehicle），默认蓝牌。
 */
public class Car extends Vehicle {

    public Car(String plateNumber) {
        this(plateNumber, "", "", "");
    }

    public Car(String plateNumber, String ownerName, String phone, String brandModel) {
        super(plateNumber, PlateType.BLUE, ownerName, phone, brandModel);
    }

    @Override
    public String getVehicleTypeCode() {
        return "CAR";
    }

    @Override
    public String getVehicleTypeName() {
        return "小型汽车";
    }

    @Override
    public BigDecimal getRateMultiplier() {
        return BigDecimal.ONE;
    }

    @Override
    public SpaceType getPreferredSpaceType() {
        return SpaceType.STANDARD;
    }

    @Override
    public boolean canParkIn(SpaceType spaceType) {
        return spaceType == SpaceType.STANDARD
                || spaceType == SpaceType.MONTHLY_RESERVED
                || spaceType == SpaceType.LARGE;
    }
}
