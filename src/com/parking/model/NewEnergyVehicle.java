package com.parking.model;

import java.math.BigDecimal;

/**
 * 新能源汽车（继承自 Vehicle），默认绿牌，优先分配充电车位并享受绿牌折扣政策。
 */
public class NewEnergyVehicle extends Vehicle {

    public NewEnergyVehicle(String plateNumber) {
        this(plateNumber, "", "", "");
    }

    public NewEnergyVehicle(String plateNumber, String ownerName, String phone, String brandModel) {
        super(plateNumber, PlateType.GREEN, ownerName, phone, brandModel);
    }

    @Override
    public String getVehicleTypeCode() {
        return "NEV";
    }

    @Override
    public String getVehicleTypeName() {
        return "新能源车";
    }

    @Override
    public BigDecimal getRateMultiplier() {
        return new BigDecimal("0.80");
    }

    @Override
    public SpaceType getPreferredSpaceType() {
        return SpaceType.EV_CHARGING;
    }

    @Override
    public boolean canParkIn(SpaceType spaceType) {
        return spaceType == SpaceType.EV_CHARGING
                || spaceType == SpaceType.STANDARD
                || spaceType == SpaceType.MONTHLY_RESERVED;
    }
}
