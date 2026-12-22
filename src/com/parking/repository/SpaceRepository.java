package com.parking.repository;

import com.parking.model.ParkingSpace;
import com.parking.model.SpaceStatus;
import com.parking.model.SpaceType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * 车位数据访问仓库（DAO）。
 */
public class SpaceRepository {
    private final DatabaseManager db;
    public SpaceRepository(DatabaseManager db) { this.db = db; }

    public List<ParkingSpace> findAll() {
        return db.query("SELECT * FROM parking_spaces ORDER BY zone, code", SpaceRepository::mapRow);
    }

    public Optional<ParkingSpace> findByCode(String code) {
        return db.queryOne("SELECT * FROM parking_spaces WHERE code = ?", SpaceRepository::mapRow, code);
    }

    public void insert(ParkingSpace s) {
        int id = db.insertKey("""
                INSERT INTO parking_spaces (code, zone, floor, type, status, current_plate, bound_card_plate, remark)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                s.getCode(), s.getZone(), s.getFloor(), s.getType().name(), s.getStatus().name(),
                blankToNull(s.getCurrentPlate()), blankToNull(s.getBoundCardPlate()), nvl(s.getRemark()));
        if (id > 0) s.setId(id);
    }

    public void update(ParkingSpace s) {
        db.update("""
                UPDATE parking_spaces
                SET zone = ?, floor = ?, type = ?, status = ?, current_plate = ?, bound_card_plate = ?, remark = ?
                WHERE code = ?""",
                s.getZone(), s.getFloor(), s.getType().name(), s.getStatus().name(),
                blankToNull(s.getCurrentPlate()), blankToNull(s.getBoundCardPlate()), nvl(s.getRemark()), s.getCode());
    }

    public void deleteByCode(String code) {
        db.update("DELETE FROM parking_spaces WHERE code = ?", code);
    }

    private static String blankToNull(String v) { return (v == null || v.isBlank()) ? null : v; }
    private static String nvl(String v) { return v == null ? "" : v; }

    private static ParkingSpace mapRow(ResultSet rs) throws SQLException {
        ParkingSpace s = new ParkingSpace();
        s.setId(rs.getInt("id"));
        s.setCode(rs.getString("code"));
        s.setZone(rs.getString("zone"));
        s.setFloor(rs.getString("floor"));
        s.setType(SpaceType.fromName(rs.getString("type")));
        s.setStatus(SpaceStatus.fromName(rs.getString("status")));
        s.setCurrentPlate(rs.getString("current_plate"));
        s.setBoundCardPlate(rs.getString("bound_card_plate"));
        s.setRemark(rs.getString("remark"));
        return s;
    }
}
