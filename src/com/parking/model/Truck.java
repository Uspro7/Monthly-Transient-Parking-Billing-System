package com.parking.model;

import java.math.BigDecimal;

/**
 * 大型客/货车（继承自 Vehicle），默认黄牌，必须使用大型车位，默认费率更高。
 */
public class Truck extends Vehicle {

    public Truck(String plateNumber) {
        this(plateNumber, "", "", "");
    }

    public Truck(String plateNumber, String ownerName, String phone, String brandModel) {
        super(plateNumber, PlateType.YELLOW, ownerName, phone, brandModel);
    }

    @Override
    public String getVehicleTypeCode() {
        return "TRUCK";
    }

    @Override
    public String getVehicleTypeName() {
        return "大型货车";
    }

    @Override
    public BigDecimal getRateMultiplier() {
        return new BigDecimal("1.80");
    }

    @Override
    public SpaceType getPreferredSpaceType() {
        return SpaceType.LARGE;
    }

    @Override
    public boolean canParkIn(SpaceType spaceType) {
        return spaceType == SpaceType.LARGE;
    }
}
