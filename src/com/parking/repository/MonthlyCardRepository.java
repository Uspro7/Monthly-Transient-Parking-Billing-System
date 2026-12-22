package com.parking.repository;

import com.parking.model.*;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 月卡数据访问仓库（DAO）。
 */
public class MonthlyCardRepository {
    private final DatabaseManager db;
    public MonthlyCardRepository(DatabaseManager db) { this.db = db; }

    public List<MonthlyCard> findAll() {
        return db.query("SELECT * FROM monthly_cards ORDER BY id DESC", MonthlyCardRepository::mapRow);
    }

    public Optional<MonthlyCard> findByPlate(String plateNumber) {
        return db.queryOne("SELECT * FROM monthly_cards WHERE plate_number = ?",
                MonthlyCardRepository::mapRow, plateNumber.trim().toUpperCase());
    }

    public Optional<MonthlyCard> findByCardNo(String cardNo) {
        return db.queryOne("SELECT * FROM monthly_cards WHERE card_no = ?", MonthlyCardRepository::mapRow, cardNo);
    }

    public void insert(MonthlyCard c) {
        String createdAt = (c.getCreatedAt() == null ? LocalDateTime.now() : c.getCreatedAt()).format(DatabaseManager.DT_FMT);
        int id = db.insertKey("""
                INSERT INTO monthly_cards
                (card_no, plate_number, plate_type, vehicle_type, owner_name, phone, bound_space_code,
                 card_type, start_date, end_date, total_paid, status, remark, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                cardArgs(c, createdAt));
        if (id > 0) c.setId(id);
    }

    public void update(MonthlyCard c) {
        db.update("""
                UPDATE monthly_cards
                SET card_no = ?, plate_number = ?, plate_type = ?, vehicle_type = ?, owner_name = ?,
                    phone = ?, bound_space_code = ?, card_type = ?, start_date = ?, end_date = ?,
                    total_paid = ?, status = ?, remark = ?
                WHERE id = ?""",
                cardArgs(c, c.getId()));
    }

    public void deleteById(int id) {
        db.update("DELETE FROM monthly_cards WHERE id = ?", id);
    }

    private static Object[] cardArgs(MonthlyCard c, Object tail) {
        return new Object[]{
                c.getCardNo(), c.getPlateNumber(), c.getPlateType().name(), c.getVehicleType(),
                c.getOwnerName(), nvl(c.getPhone()), nvl(c.getBoundSpaceCode()), c.getCardType().name(),
                c.getStartDate().format(DatabaseManager.D_FMT), c.getEndDate().format(DatabaseManager.D_FMT),
                c.getTotalPaid().toPlainString(), c.getStatus().name(), nvl(c.getRemark()), tail
        };
    }

    private static String nvl(String v) { return v == null ? "" : v; }

    private static MonthlyCard mapRow(ResultSet rs) throws SQLException {
        MonthlyCard c = new MonthlyCard();
        c.setId(rs.getInt("id"));
        c.setCardNo(rs.getString("card_no"));
        c.setPlateNumber(rs.getString("plate_number"));
        c.setPlateType(PlateType.fromName(rs.getString("plate_type")));
        c.setVehicleType(rs.getString("vehicle_type"));
        c.setOwnerName(rs.getString("owner_name"));
        c.setPhone(rs.getString("phone"));
        c.setBoundSpaceCode(rs.getString("bound_space_code"));
        c.setCardType(CardType.fromName(rs.getString("card_type")));
        c.setStartDate(LocalDate.parse(rs.getString("start_date"), DatabaseManager.D_FMT));
        c.setEndDate(LocalDate.parse(rs.getString("end_date"), DatabaseManager.D_FMT));
        c.setTotalPaid(new BigDecimal(rs.getString("total_paid")));
        c.setStatus(CardStatus.fromName(rs.getString("status")));
        c.setRemark(rs.getString("remark"));
        String created = rs.getString("created_at");
        if (created != null && !created.isBlank()) c.setCreatedAt(LocalDateTime.parse(created, DatabaseManager.DT_FMT));
        return c;
    }
}
