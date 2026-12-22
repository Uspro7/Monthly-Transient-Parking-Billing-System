package com.parking.repository;

import com.parking.model.BillingRule;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * 计费规则数据访问仓库（DAO）。
 */
public class BillingRuleRepository {
    private final DatabaseManager db;
    public BillingRuleRepository(DatabaseManager db) { this.db = db; }

    public List<BillingRule> findAll() {
        return db.query("SELECT * FROM billing_rules ORDER BY CASE vehicle_type WHEN 'CAR' THEN 1 WHEN 'NEV' THEN 2 WHEN 'TRUCK' THEN 3 ELSE 4 END",
                BillingRuleRepository::mapRow);
    }

    public Optional<BillingRule> findByVehicleType(String vehicleType) {
        return db.queryOne("SELECT * FROM billing_rules WHERE vehicle_type = ?",
                BillingRuleRepository::mapRow, vehicleType.toUpperCase());
    }

    public void save(BillingRule r) {
        String sql = """
                INSERT INTO billing_rules
                (vehicle_type, rule_name, free_minutes, first_hour_fee, extra_hour_fee, daily_cap, discount_rate, enabled, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(vehicle_type) DO UPDATE SET
                    rule_name = excluded.rule_name, free_minutes = excluded.free_minutes,
                    first_hour_fee = excluded.first_hour_fee, extra_hour_fee = excluded.extra_hour_fee,
                    daily_cap = excluded.daily_cap, discount_rate = excluded.discount_rate,
                    enabled = excluded.enabled, description = excluded.description""";
        db.update(sql, r.getVehicleType().toUpperCase(), r.getRuleName(), r.getFreeMinutes(),
                r.getFirstHourFee().toPlainString(), r.getExtraHourFee().toPlainString(),
                r.getDailyCap().toPlainString(), r.getDiscountRate().toPlainString(),
                r.isEnabled() ? 1 : 0, r.getDescription() == null ? "" : r.getDescription());
    }

    private static BillingRule mapRow(ResultSet rs) throws SQLException {
        BillingRule r = new BillingRule();
        r.setId(rs.getInt("id"));
        r.setVehicleType(rs.getString("vehicle_type"));
        r.setRuleName(rs.getString("rule_name"));
        r.setFreeMinutes(rs.getInt("free_minutes"));
        r.setFirstHourFee(new BigDecimal(rs.getString("first_hour_fee")));
        r.setExtraHourFee(new BigDecimal(rs.getString("extra_hour_fee")));
        r.setDailyCap(new BigDecimal(rs.getString("daily_cap")));
        r.setDiscountRate(new BigDecimal(rs.getString("discount_rate")));
        r.setEnabled(rs.getInt("enabled") == 1);
        r.setDescription(rs.getString("description"));
        return r;
    }
}
