package com.parking.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * SQLite 数据库连接与初始化管理器（默认仅初始化 48 个空闲车位、计费规则与基础设置，无 mock 业务数据）。
 */
public class DatabaseManager {

    public static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    public static final DateTimeFormatter D_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final Path dbPath;
    private final String jdbcUrl;

    public DatabaseManager(Path dbPath) {
        this.dbPath = dbPath;
        this.jdbcUrl = "jdbc:sqlite:" + dbPath.toAbsolutePath();
    }

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
        List<T> list = new ArrayList<>();
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            bindParams(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapper.map(rs));
            }
            return list;
        } catch (SQLException e) {
            throw new RuntimeException("数据库查询失败: " + e.getMessage(), e);
        }
    }

    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... args) {
        List<T> rows = query(sql, mapper, args);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public int update(String sql, Object... args) {
        try (Connection conn = getConnection(); PreparedStatement ps = conn.prepareStatement(sql)) {
            bindParams(ps, args);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("数据库写入失败: " + e.getMessage(), e);
        }
    }

    public int insertKey(String sql, Object... args) {
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindParams(ps, args);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getInt(1) : -1;
            }
        } catch (SQLException e) {
            throw new RuntimeException("数据库插入失败: " + e.getMessage(), e);
        }
    }

    private static void bindParams(PreparedStatement ps, Object[] args) throws SQLException {
        for (int i = 0; i < args.length; i++) {
            if (args[i] == null) ps.setNull(i + 1, Types.VARCHAR);
            else ps.setObject(i + 1, args[i]);
        }
    }

    public Path getDbPath() {
        return dbPath;
    }

    public Connection getConnection() throws SQLException {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ignored) {
        }
        Connection conn = DriverManager.getConnection(jdbcUrl);
        try (Statement st = conn.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA foreign_keys=ON;");
            st.execute("PRAGMA busy_timeout=5000;");
        }
        return conn;
    }

    public void initialize() {
        try {
            Path parent = dbPath.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
        } catch (IOException e) {
            throw new RuntimeException("无法创建数据库目录: " + dbPath, e);
        }

        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS parking_spaces (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        code TEXT UNIQUE NOT NULL,
                        zone TEXT NOT NULL,
                        floor TEXT NOT NULL,
                        type TEXT NOT NULL,
                        status TEXT NOT NULL,
                        current_plate TEXT,
                        bound_card_plate TEXT,
                        remark TEXT DEFAULT ''
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS monthly_cards (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        card_no TEXT UNIQUE NOT NULL,
                        plate_number TEXT UNIQUE NOT NULL,
                        plate_type TEXT NOT NULL,
                        vehicle_type TEXT NOT NULL,
                        owner_name TEXT NOT NULL,
                        phone TEXT,
                        bound_space_code TEXT,
                        card_type TEXT NOT NULL,
                        start_date TEXT NOT NULL,
                        end_date TEXT NOT NULL,
                        total_paid TEXT NOT NULL,
                        status TEXT NOT NULL,
                        remark TEXT DEFAULT '',
                        created_at TEXT NOT NULL
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS parking_records (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        record_no TEXT UNIQUE NOT NULL,
                        plate_number TEXT NOT NULL,
                        plate_type TEXT NOT NULL,
                        vehicle_type TEXT NOT NULL,
                        space_code TEXT NOT NULL,
                        entry_time TEXT NOT NULL,
                        exit_time TEXT,
                        duration_minutes INTEGER DEFAULT 0,
                        monthly_card_used INTEGER DEFAULT 0,
                        card_no TEXT DEFAULT '',
                        base_fee TEXT DEFAULT '0.00',
                        discount_fee TEXT DEFAULT '0.00',
                        final_fee TEXT DEFAULT '0.00',
                        payment_method TEXT DEFAULT 'FREE',
                        status TEXT NOT NULL,
                        entry_gate TEXT DEFAULT '入口',
                        exit_gate TEXT DEFAULT '',
                        recognition_source TEXT DEFAULT '实拍事件流',
                        confidence REAL DEFAULT 1.0,
                        remark TEXT DEFAULT ''
                    )""");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS billing_rules (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        vehicle_type TEXT UNIQUE NOT NULL,
                        rule_name TEXT NOT NULL,
                        free_minutes INTEGER NOT NULL,
                        first_hour_fee TEXT NOT NULL,
                        extra_hour_fee TEXT NOT NULL,
                        daily_cap TEXT NOT NULL,
                        discount_rate TEXT NOT NULL,
                        enabled INTEGER DEFAULT 1,
                        description TEXT DEFAULT ''
                    )""");
            st.execute("CREATE TABLE IF NOT EXISTS app_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS audit_logs (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        created_at TEXT NOT NULL,
                        category TEXT NOT NULL,
                        action TEXT NOT NULL,
                        target TEXT DEFAULT '',
                        detail TEXT DEFAULT ''
                    )""");
            st.execute("CREATE INDEX IF NOT EXISTS idx_records_plate ON parking_records(plate_number)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_records_status ON parking_records(status)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_records_entry_time ON parking_records(entry_time)");
            st.execute("CREATE INDEX IF NOT EXISTS idx_cards_plate ON monthly_cards(plate_number)");

            seedDefaultRules(conn);
            seedDefaultSettings(conn);
            if (isTableEmpty(conn, "parking_spaces")) {
                seedEmptySpaces(conn);
            }
        } catch (SQLException e) {
            throw new RuntimeException("初始化 SQLite 数据库失败: " + e.getMessage(), e);
        }
    }

    public void clearAllBusinessData() {
        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            conn.setAutoCommit(false);
            try {
                st.execute("DELETE FROM parking_records");
                st.execute("DELETE FROM monthly_cards");
                st.execute("DELETE FROM audit_logs");
                st.execute("UPDATE parking_spaces SET status = 'FREE', current_plate = NULL, bound_card_plate = NULL");
                conn.commit();
            } catch (Exception ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("清空业务数据失败: " + e.getMessage(), e);
        }
    }

    public void backupTo(Path targetPath) throws IOException {
        Path parent = targetPath.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        try (Connection conn = getConnection(); Statement st = conn.createStatement()) {
            st.execute("PRAGMA wal_checkpoint(FULL);");
        } catch (SQLException ignored) {
        }
        Files.copy(dbPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
    }

    private boolean isTableEmpty(Connection conn, String tableName) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            return rs.next() && rs.getInt(1) == 0;
        }
    }

    private void seedDefaultRules(Connection conn) throws SQLException {
        String sql = """
                INSERT OR IGNORE INTO billing_rules
                (vehicle_type, rule_name, free_minutes, first_hour_fee, extra_hour_fee, daily_cap, discount_rate, enabled, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?)""";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            Object[][] rules = {
                    {"CAR", "小型汽车标准", 30, "5.00", "3.00", "40.00", "1.00", "30分钟免费，首小时5元，续停3元/时，封顶40元"},
                    {"NEV", "新能源优惠标准", 60, "5.00", "3.00", "35.00", "0.80", "60分钟免费，超时8折，封顶35元"},
                    {"TRUCK", "大型车辆标准", 20, "10.00", "6.00", "80.00", "1.00", "20分钟免费，首小时10元，续停6元/时，封顶80元"}
            };
            for (Object[] r : rules) {
                ps.setString(1, (String) r[0]);
                ps.setString(2, (String) r[1]);
                ps.setInt(3, (Integer) r[2]);
                ps.setString(4, (String) r[3]);
                ps.setString(5, (String) r[4]);
                ps.setString(6, (String) r[5]);
                ps.setString(7, (String) r[6]);
                ps.setString(8, (String) r[7]);
                ps.executeUpdate();
            }
        }
    }

    private void seedDefaultSettings(Connection conn) throws SQLException {
        String sql = "INSERT OR IGNORE INTO app_settings (key, value) VALUES (?, ?)";
        String[][] defaults = {
                {"lot_name", "智慧星城地下停车场"},
                {"entry_gate_name", "入口"},
                {"exit_gate_name", "出口"},
                {"camera_device", "/dev/video0"}
        };
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (String[] kv : defaults) {
                ps.setString(1, kv[0]);
                ps.setString(2, kv[1]);
                ps.executeUpdate();
            }
        }
    }

    private void seedEmptySpaces(Connection conn) throws SQLException {
        String sql = """
                INSERT INTO parking_spaces (code, zone, floor, type, status, current_plate, bound_card_plate, remark)
                VALUES (?, ?, ?, ?, 'FREE', NULL, NULL, ?)""";
        Object[][] zones = {
                {"A", 16, "A区", "B1", "STANDARD", "普通车位"},
                {"B", 12, "B区", "B1", "EV_CHARGING", "充电车位"},
                {"C", 12, "C区", "B2", "MONTHLY_RESERVED", "月卡专位"},
                {"D", 8, "D区", "F1", "LARGE", "大型车位"}
        };
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (Object[] z : zones) {
                int count = (Integer) z[1];
                for (int i = 1; i <= count; i++) {
                    ps.setString(1, String.format("%s-%02d", z[0], i));
                    ps.setString(2, (String) z[2]);
                    ps.setString(3, (String) z[3]);
                    ps.setString(4, (String) z[4]);
                    ps.setString(5, (String) z[5]);
                    ps.executeUpdate();
                }
            }
        }
    }
}
