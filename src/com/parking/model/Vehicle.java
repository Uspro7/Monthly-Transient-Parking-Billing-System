package com.parking.model;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * 车辆抽象基类（体现面向对象封装、抽象与继承特性）。
 * 不同车型子类（Car、NewEnergyVehicle、Truck）重写车型名称、计费倍率与优选车位类型，
 * 实现运行期多态。
 */
public abstract class Vehicle {

    private String plateNumber;
    private PlateType plateType;
    private String ownerName;
    private String phone;
    private String brandModel;

    protected Vehicle(String plateNumber, PlateType plateType, String ownerName, String phone, String brandModel) {
        this.plateNumber = plateNumber == null ? "" : plateNumber.trim().toUpperCase();
        this.plateType = plateType == null ? PlateType.UNKNOWN : plateType;
        this.ownerName = ownerName == null ? "" : ownerName.trim();
        this.phone = phone == null ? "" : phone.trim();
        this.brandModel = brandModel == null ? "" : brandModel.trim();
    }

    /** 车型编码（存入数据库） */
    public abstract String getVehicleTypeCode();

    /** 车型中文展示名称 */
    public abstract String getVehicleTypeName();

    /** 默认费率倍率（相对普通小型车） */
    public abstract BigDecimal getRateMultiplier();

    /** 该车型优先分配的车位类型 */
    public abstract SpaceType getPreferredSpaceType();

    /** 是否可停放至指定车位类型 */
    public abstract boolean canParkIn(SpaceType spaceType);

    /**
     * 工厂方法：根据车型编码与车牌类型创建对应子类实例。
     */
    public static Vehicle create(String typeCode, String plateNumber, PlateType plateType,
                                 String ownerName, String phone, String brandModel) {
        String code = typeCode == null ? "" : typeCode.trim().toUpperCase();
        if ("TRUCK".equals(code) || plateType == PlateType.YELLOW) {
            return new Truck(plateNumber, ownerName, phone, brandModel);
        }
        if ("NEV".equals(code) || "NEW_ENERGY".equals(code) || plateType == PlateType.GREEN) {
            return new NewEnergyVehicle(plateNumber, ownerName, phone, brandModel);
        }
        return new Car(plateNumber, ownerName, phone, brandModel);
    }

    public String getPlateNumber() {
        return plateNumber;
    }

    public void setPlateNumber(String plateNumber) {
        this.plateNumber = plateNumber == null ? "" : plateNumber.trim().toUpperCase();
    }

    public PlateType getPlateType() {
        return plateType;
    }

    public void setPlateType(PlateType plateType) {
        this.plateType = plateType;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getBrandModel() {
        return brandModel;
    }

    public void setBrandModel(String brandModel) {
        this.brandModel = brandModel;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Vehicle vehicle)) return false;
        return Objects.equals(plateNumber, vehicle.plateNumber);
    }

    @Override
    public int hashCode() {
        return Objects.hash(plateNumber);
    }

    @Override
    public String toString() {
        return getVehicleTypeName() + "[" + plateNumber + "]";
    }
}
