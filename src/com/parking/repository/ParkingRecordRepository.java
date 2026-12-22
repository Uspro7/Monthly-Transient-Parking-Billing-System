package com.parking.repository;

import com.parking.model.*;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 停车记录数据访问仓库（DAO）。
 */
public class ParkingRecordRepository {
    private final DatabaseManager db;
    public ParkingRecordRepository(DatabaseManager db) { this.db = db; }

    public List<ParkingRecord> findAll() {
        return db.query("SELECT * FROM parking_records ORDER BY entry_time DESC, id DESC", ParkingRecordRepository::mapRow);
    }

    public List<ParkingRecord> findActive() {
        return db.query("SELECT * FROM parking_records WHERE status = 'IN_PARK' ORDER BY entry_time DESC", ParkingRecordRepository::mapRow);
    }

    public Optional<ParkingRecord> findActiveByPlate(String plateNumber) {
        return db.queryOne("SELECT * FROM parking_records WHERE plate_number = ? AND status = 'IN_PARK' LIMIT 1",
                ParkingRecordRepository::mapRow, plateNumber.trim().toUpperCase());
    }

    public void insert(ParkingRecord r) {
        int id = db.insertKey("""
                INSERT INTO parking_records
                (record_no, plate_number, plate_type, vehicle_type, space_code, entry_time, exit_time,
                 duration_minutes, monthly_card_used, card_no, base_fee, discount_fee, final_fee,
                 payment_method, status, entry_gate, exit_gate, recognition_source, confidence, remark)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                recordArgs(r));
        if (id > 0) r.setId(id);
    }

    public void update(ParkingRecord r) {
        Object[] base = recordArgs(r);
        Object[] withId = Arrays.copyOf(base, base.length + 1);
        withId[base.length] = r.getId();
        db.update("""
                UPDATE parking_records
                SET record_no = ?, plate_number = ?, plate_type = ?, vehicle_type = ?, space_code = ?,
                    entry_time = ?, exit_time = ?, duration_minutes = ?, monthly_card_used = ?, card_no = ?,
                    base_fee = ?, discount_fee = ?, final_fee = ?, payment_method = ?, status = ?,
                    entry_gate = ?, exit_gate = ?, recognition_source = ?, confidence = ?, remark = ?
                WHERE id = ?""",
                withId);
    }

    private static Object[] recordArgs(ParkingRecord r) {
        return new Object[]{
                r.getRecordNo(), r.getPlateNumber(), r.getPlateType().name(), r.getVehicleType(), r.getSpaceCode(),
                r.getEntryTime().format(DatabaseManager.DT_FMT),
                r.getExitTime() == null ? null : r.getExitTime().format(DatabaseManager.DT_FMT),
                r.getDurationMinutes(), r.isMonthlyCardUsed() ? 1 : 0, nvl(r.getCardNo()),
                r.getBaseFee().toPlainString(), r.getDiscountFee().toPlainString(), r.getFinalFee().toPlainString(),
                r.getPaymentMethod().name(), r.getStatus().name(), nvl(r.getEntryGate()), nvl(r.getExitGate()),
                nvl(r.getRecognitionSource()), r.getConfidence(), nvl(r.getRemark())
        };
    }

    private static String nvl(String v) { return v == null ? "" : v; }

    private static ParkingRecord mapRow(ResultSet rs) throws SQLException {
        ParkingRecord r = new ParkingRecord();
        r.setId(rs.getInt("id"));
        r.setRecordNo(rs.getString("record_no"));
        r.setPlateNumber(rs.getString("plate_number"));
        r.setPlateType(PlateType.fromName(rs.getString("plate_type")));
        r.setVehicleType(rs.getString("vehicle_type"));
        r.setSpaceCode(rs.getString("space_code"));
        r.setEntryTime(LocalDateTime.parse(rs.getString("entry_time"), DatabaseManager.DT_FMT));
        String exit = rs.getString("exit_time");
        if (exit != null && !exit.isBlank()) r.setExitTime(LocalDateTime.parse(exit, DatabaseManager.DT_FMT));
        r.setDurationMinutes(rs.getLong("duration_minutes"));
        r.setMonthlyCardUsed(rs.getInt("monthly_card_used") == 1);
        r.setCardNo(rs.getString("card_no"));
        r.setBaseFee(new BigDecimal(rs.getString("base_fee")));
        r.setDiscountFee(new BigDecimal(rs.getString("discount_fee")));
        r.setFinalFee(new BigDecimal(rs.getString("final_fee")));
        r.setPaymentMethod(PaymentMethod.fromName(rs.getString("payment_method")));
        r.setStatus(RecordStatus.fromName(rs.getString("status")));
        r.setEntryGate(rs.getString("entry_gate"));
        r.setExitGate(rs.getString("exit_gate"));
        r.setRecognitionSource(rs.getString("recognition_source"));
        r.setConfidence(rs.getDouble("confidence"));
        r.setRemark(rs.getString("remark"));
        return r;
    }
}
