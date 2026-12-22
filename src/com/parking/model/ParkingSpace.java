package com.parking.model;

/**
 * 停车位实体类。
 */
public class ParkingSpace {
    private int id;
    private String code, zone, floor, currentPlate, boundCardPlate, remark = "";
    private SpaceType type = SpaceType.STANDARD;
    private SpaceStatus status = SpaceStatus.FREE;

    public ParkingSpace() {}

    public ParkingSpace(String code, String zone, String floor, SpaceType type, SpaceStatus status) {
        this.code = code; this.zone = zone; this.floor = floor;
        this.type = type == null ? SpaceType.STANDARD : type;
        this.status = status == null ? SpaceStatus.FREE : status;
    }

    public boolean isAvailableFor(Vehicle vehicle) {
        return status == SpaceStatus.FREE && (vehicle == null || vehicle.canParkIn(type));
    }

    public boolean isAvailableForReservedCard(String plateNumber) {
        return (status == SpaceStatus.FREE || status == SpaceStatus.RESERVED)
                && boundCardPlate != null && boundCardPlate.equalsIgnoreCase(plateNumber);
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getZone() { return zone; }
    public void setZone(String zone) { this.zone = zone; }
    public String getFloor() { return floor; }
    public void setFloor(String floor) { this.floor = floor; }
    public SpaceType getType() { return type; }
    public void setType(SpaceType type) { this.type = type; }
    public SpaceStatus getStatus() { return status; }
    public void setStatus(SpaceStatus status) { this.status = status; }
    public String getCurrentPlate() { return currentPlate; }
    public void setCurrentPlate(String currentPlate) { this.currentPlate = currentPlate; }
    public String getBoundCardPlate() { return boundCardPlate; }
    public void setBoundCardPlate(String boundCardPlate) { this.boundCardPlate = boundCardPlate; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    @Override public String toString() { return code + " (" + zone + "·" + type.getLabel() + ")"; }
}
