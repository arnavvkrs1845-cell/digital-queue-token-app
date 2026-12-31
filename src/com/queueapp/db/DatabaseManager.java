package com.queueapp.db;

import com.queueapp.model.*;
import com.queueapp.service.ServiceCounter;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Thread-safe Database Manager for OmniQueue Pro.
 * Provides Dual-Persistence:
 * 1. Live MySQL Relational Database (User: root, Password: root, Database: queue_system_db)
 * 2. Automated SQL Statement Logger appending all runtime transactions to 'database_inserts.sql'.
 */
public class DatabaseManager {
    private static volatile DatabaseManager instance;

    private static final String DEFAULT_HOST = "localhost";
    private static final int DEFAULT_PORT = 3306;
    private static final String DEFAULT_DB = "queue_system_db";
    private static final String DEFAULT_USER = "root";
    private static final String DEFAULT_PASS = "";

    private static final String SQL_LOG_FILENAME = "database_inserts.sql";
    private static final DateTimeFormatter SQL_DATETIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String dbHost;
    private final int dbPort;
    private final String dbName;
    private final String jdbcUrl;
    private final String dbUser;
    private final String dbPass;
    private final File sqlLogFile;

    private Connection connection;
    private boolean isConnected = false;

    private DatabaseManager() {
        this.dbUser = resolveSetting("DB_USER", "db.user", DEFAULT_USER);
        this.dbPass = resolveSetting("DB_PASSWORD", "db.password", DEFAULT_PASS);
        this.dbHost = resolveSetting("DB_HOST", "db.host", DEFAULT_HOST);
        int parsedPort = DEFAULT_PORT;
        try {
            parsedPort = Integer.parseInt(resolveSetting("DB_PORT", "db.port", String.valueOf(DEFAULT_PORT)));
        } catch (NumberFormatException ignored) {}
        this.dbPort = parsedPort;
        this.dbName = resolveSetting("DB_NAME", "db.name", DEFAULT_DB);

        this.jdbcUrl = String.format("jdbc:mysql://%s:%d/%s?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
                dbHost, dbPort, dbName);
        this.sqlLogFile = new File(SQL_LOG_FILENAME);

        initSqlLogFile();
        connectToMysql();
    }

    private static String resolveSetting(String envKey, String propKey, String fallback) {
        String envVal = System.getenv(envKey);
        if (envVal != null && !envVal.isEmpty()) {
            return envVal;
        }
        String propVal = System.getProperty(propKey);
        if (propVal != null && !propVal.isEmpty()) {
            return propVal;
        }
        return fallback;
    }

    public static DatabaseManager getInstance() {
        if (instance == null) {
            synchronized (DatabaseManager.class) {
                if (instance == null) {
                    instance = new DatabaseManager();
                }
            }
        }
        return instance;
    }

    private synchronized void connectToMysql() {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
            this.connection = DriverManager.getConnection(jdbcUrl, dbUser, dbPass);
            this.isConnected = true;
            System.out.println("🗄️ [DatabaseManager] Connected to MySQL database '" + dbName + "' successfully as user '" + dbUser + "'.");
            ensureSchemaExists();
        } catch (ClassNotFoundException e) {
            System.err.println("⚠️ [DatabaseManager] MySQL JDBC Driver not found in classpath. Operations will be persisted to " + SQL_LOG_FILENAME);
            this.isConnected = false;
        } catch (SQLException e) {
            System.err.println("⚠️ [DatabaseManager] Could not connect to MySQL at " + jdbcUrl + " (" + e.getMessage() + "). Operations will be saved to " + SQL_LOG_FILENAME);
            this.isConnected = false;
        }
    }

    private synchronized Connection getConnection() {
        try {
            if (connection == null || connection.isClosed() || !connection.isValid(2)) {
                connectToMysql();
            }
        } catch (SQLException e) {
            this.isConnected = false;
        }
        return connection;
    }

    public boolean isConnected() {
        return isConnected;
    }

    public String getSqlLogFilePath() {
        return sqlLogFile.getAbsolutePath();
    }

    /**
     * Initializes the database_inserts.sql file with standard SQL headers if empty.
     */
    private void initSqlLogFile() {
        if (!sqlLogFile.exists() || sqlLogFile.length() == 0) {
            synchronized (sqlLogFile) {
                try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(sqlLogFile, StandardCharsets.UTF_8, false)))) {
                    writer.println("-- =====================================================================");
                    writer.println("-- 🎟️ OmniQueue Pro — Live MySQL Runtime Transaction Log");
                    writer.println("-- Auto-generated by DatabaseManager (com.queueapp.db.DatabaseManager)");
                    writer.println("-- Target Database: " + dbName + " (User: " + dbUser + ")");
                    writer.println("-- This file stores every token, customer, desk update, and CSAT review.");
                    writer.println("-- =====================================================================");
                    writer.println();
                    writer.println("CREATE DATABASE IF NOT EXISTS " + dbName + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;");
                    writer.println("USE " + dbName + ";");
                    writer.println();
                } catch (IOException e) {
                    System.err.println("❌ Failed to initialize " + SQL_LOG_FILENAME + ": " + e.getMessage());
                }
            }
        }
    }

    /**
     * Appends an SQL statement to the database_inserts.sql file in a thread-safe manner.
     */
    public void appendToSqlFile(String comment, String sqlStatement) {
        synchronized (sqlLogFile) {
            try (PrintWriter writer = new PrintWriter(new BufferedWriter(new FileWriter(sqlLogFile, StandardCharsets.UTF_8, true)))) {
                String timestamp = LocalDateTime.now().format(SQL_DATETIME_FORMATTER);
                if (comment != null && !comment.isEmpty()) {
                    writer.println("-- [" + timestamp + "] " + comment);
                }
                writer.println(sqlStatement.trim() + (sqlStatement.trim().endsWith(";") ? "" : ";"));
                writer.println();
                writer.flush();
            } catch (IOException e) {
                System.err.println("❌ Error writing to " + SQL_LOG_FILENAME + ": " + e.getMessage());
            }
        }
    }

    private void ensureSchemaExists() {
        Connection conn = getConnection();
        if (!isConnected || conn == null) return;
        try (Statement stmt = conn.createStatement()) {
            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS customers ("
                    + "customer_id VARCHAR(50) NOT NULL PRIMARY KEY, "
                    + "name VARCHAR(100) NOT NULL, "
                    + "customer_type VARCHAR(50) NOT NULL, "
                    + "priority_level VARCHAR(20) NOT NULL, "
                    + "priority_rank INT NOT NULL, "
                    + "age INT DEFAULT NULL, "
                    + "membership_tier VARCHAR(50) DEFAULT NULL, "
                    + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS counters ("
                    + "counter_id INT NOT NULL PRIMARY KEY, "
                    + "counter_name VARCHAR(100) NOT NULL, "
                    + "specialization VARCHAR(100) NOT NULL, "
                    + "is_busy BOOLEAN DEFAULT FALSE, "
                    + "served_count INT DEFAULT 0, "
                    + "total_handling_minutes INT DEFAULT 0, "
                    + "avg_handling_time DECIMAL(5,2) DEFAULT 0.00, "
                    + "csat_score_sum INT DEFAULT 0, "
                    + "csat_count INT DEFAULT 0, "
                    + "avg_csat DECIMAL(3,2) DEFAULT 5.00, "
                    + "last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");

            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS tokens ("
                    + "token_id VARCHAR(50) NOT NULL PRIMARY KEY, "
                    + "sequence_number INT NOT NULL, "
                    + "customer_id VARCHAR(50) NOT NULL, "
                    + "service_type VARCHAR(50) NOT NULL, "
                    + "status ENUM('WAITING', 'SERVING', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'WAITING', "
                    + "issue_time DATETIME NOT NULL, "
                    + "sla_target_minutes INT NOT NULL, "
                    + "estimated_service_minutes INT NOT NULL, "
                    + "initial_rank INT NOT NULL, "
                    + "effective_priority_score DECIMAL(6,2) NOT NULL, "
                    + "assigned_counter_id INT DEFAULT NULL, "
                    + "service_start_time DATETIME DEFAULT NULL, "
                    + "service_end_time DATETIME DEFAULT NULL, "
                    + "actual_wait_minutes INT DEFAULT 0, "
                    + "simulated_aging_minutes INT DEFAULT 0, "
                    + "is_sla_breached BOOLEAN DEFAULT FALSE, "
                    + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                    + "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");

            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS customer_feedback ("
                    + "feedback_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "token_id VARCHAR(50) NOT NULL, "
                    + "counter_id INT DEFAULT NULL, "
                    + "customer_name VARCHAR(100) NOT NULL, "
                    + "rating_stars INT NOT NULL CHECK (rating_stars BETWEEN 1 AND 5), "
                    + "comments TEXT, "
                    + "submitted_at DATETIME NOT NULL)");

            stmt.executeUpdate("CREATE TABLE IF NOT EXISTS queue_events ("
                    + "event_id INT AUTO_INCREMENT PRIMARY KEY, "
                    + "event_type VARCHAR(50) NOT NULL, "
                    + "token_id VARCHAR(50) DEFAULT NULL, "
                    + "counter_id INT DEFAULT NULL, "
                    + "details TEXT, "
                    + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        } catch (SQLException e) {
            System.err.println("⚠️ [DatabaseManager] Table verification warning: " + e.getMessage());
        }
    }

    // =========================================================================
    // CRUD Operations (MySQL Live + SQL File Append)
    // =========================================================================

    /**
     * Persists or updates a customer in the database and writes SQL.
     */
    public void saveCustomer(Customer customer) {
        if (customer == null) return;

        String customerType = switch (customer.getPriorityLevel()) {
            case VIP -> "VIP";
            case SENIOR -> "SENIOR";
            case REGULAR -> "REGULAR";
        };

        Integer age = null;
        if (customer instanceof SeniorCustomer sc) {
            age = sc.getAge();
        }

        String tier = null;
        if (customer instanceof VIPCustomer vc) {
            tier = vc.getMembershipTier();
        }

        // 1. Live MySQL execution
        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "INSERT INTO customers (customer_id, name, customer_type, priority_level, priority_rank, age, membership_tier) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE name=VALUES(name), customer_type=VALUES(customer_type), "
                    + "priority_level=VALUES(priority_level), priority_rank=VALUES(priority_rank), age=VALUES(age), membership_tier=VALUES(membership_tier)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, customer.getCustomerId());
                ps.setString(2, customer.getName());
                ps.setString(3, customerType);
                ps.setString(4, customer.getPriorityLevel().name());
                ps.setInt(5, customer.getPriorityLevel().getRank());
                if (age != null) ps.setInt(6, age); else ps.setNull(6, Types.INTEGER);
                if (tier != null) ps.setString(7, tier); else ps.setNull(7, Types.VARCHAR);
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL saveCustomer error: " + e.getMessage());
            }
        }

        // 2. Append to SQL file
        String rawSql = String.format("INSERT INTO customers (customer_id, name, customer_type, priority_level, priority_rank, age, membership_tier) "
                        + "VALUES ('%s', '%s', '%s', '%s', %d, %s, %s) "
                        + "ON DUPLICATE KEY UPDATE name=VALUES(name), customer_type=VALUES(customer_type), priority_level=VALUES(priority_level), "
                        + "priority_rank=VALUES(priority_rank), age=VALUES(age), membership_tier=VALUES(membership_tier);",
                escapeSql(customer.getCustomerId()), escapeSql(customer.getName()), customerType,
                customer.getPriorityLevel().name(), customer.getPriorityLevel().getRank(),
                age == null ? "NULL" : age.toString(),
                tier == null ? "NULL" : "'" + escapeSql(tier) + "'");
        appendToSqlFile("REGISTER CUSTOMER: " + customer.getName() + " (" + customer.getCustomerId() + ")", rawSql);
    }

    /**
     * Persists or updates a token when issued.
     */
    public void saveToken(Token token) {
        if (token == null) return;
        saveCustomer(token.getCustomer());

        String issueTimeStr = token.getIssueTime().format(SQL_DATETIME_FORMATTER);

        // 1. Live MySQL execution
        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "INSERT INTO tokens (token_id, sequence_number, customer_id, service_type, status, issue_time, "
                    + "sla_target_minutes, estimated_service_minutes, initial_rank, effective_priority_score, assigned_counter_id, "
                    + "actual_wait_minutes, is_sla_breached) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE status=VALUES(status), effective_priority_score=VALUES(effective_priority_score), "
                    + "assigned_counter_id=VALUES(assigned_counter_id), actual_wait_minutes=VALUES(actual_wait_minutes), is_sla_breached=VALUES(is_sla_breached)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, token.getFormattedTokenId());
                ps.setInt(2, token.getSequenceNumber());
                ps.setString(3, token.getCustomer().getCustomerId());
                ps.setString(4, token.getServiceType().name());
                ps.setString(5, token.getStatus().name());
                ps.setString(6, issueTimeStr);
                ps.setInt(7, token.getSlaTargetMinutes());
                ps.setInt(8, token.getEstimatedServiceMinutes());
                ps.setInt(9, token.getCustomer().getPriorityLevel().getRank());
                ps.setDouble(10, token.getEffectivePriorityScore());
                if (token.getAssignedCounterId() != null) ps.setInt(11, token.getAssignedCounterId()); else ps.setNull(11, Types.INTEGER);
                ps.setLong(12, token.getActualElapsedWaitMinutes());
                ps.setBoolean(13, token.isSlaBreached());
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL saveToken error: " + e.getMessage());
            }
        }

        // 2. Append to SQL file
        String rawSql = String.format("INSERT INTO tokens (token_id, sequence_number, customer_id, service_type, status, issue_time, "
                        + "sla_target_minutes, estimated_service_minutes, initial_rank, effective_priority_score, assigned_counter_id, "
                        + "actual_wait_minutes, is_sla_breached) "
                        + "VALUES ('%s', %d, '%s', '%s', '%s', '%s', %d, %d, %d, %.2f, %s, %d, %s) "
                        + "ON DUPLICATE KEY UPDATE status=VALUES(status), effective_priority_score=VALUES(effective_priority_score), "
                        + "assigned_counter_id=VALUES(assigned_counter_id), actual_wait_minutes=VALUES(actual_wait_minutes), is_sla_breached=VALUES(is_sla_breached);",
                escapeSql(token.getFormattedTokenId()), token.getSequenceNumber(), escapeSql(token.getCustomer().getCustomerId()),
                token.getServiceType().name(), token.getStatus().name(), issueTimeStr,
                token.getSlaTargetMinutes(), token.getEstimatedServiceMinutes(), token.getCustomer().getPriorityLevel().getRank(),
                token.getEffectivePriorityScore(), token.getAssignedCounterId() == null ? "NULL" : token.getAssignedCounterId().toString(),
                token.getActualElapsedWaitMinutes(), token.isSlaBreached() ? "TRUE" : "FALSE");
        appendToSqlFile("ISSUE TOKEN: " + token.getFormattedTokenId() + " (" + token.getCustomer().getName() + ")", rawSql);
        logEvent("TOKEN_ISSUED", token.getFormattedTokenId(), null, "Token generated for " + token.getCustomer().getName() + " [Service: " + token.getServiceType().getServiceName() + "]");
    }

    /**
     * Updates token status to SERVING when called by a service counter.
     */
    public void updateTokenServing(Token token, int counterId) {
        if (token == null) return;
        String nowStr = LocalDateTime.now().format(SQL_DATETIME_FORMATTER);

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "UPDATE tokens SET status = 'SERVING', assigned_counter_id = ?, service_start_time = ?, "
                    + "actual_wait_minutes = ?, is_sla_breached = ? WHERE token_id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, counterId);
                ps.setString(2, nowStr);
                ps.setLong(3, token.getActualElapsedWaitMinutes());
                ps.setBoolean(4, token.isSlaBreached());
                ps.setString(5, token.getFormattedTokenId());
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL updateTokenServing error: " + e.getMessage());
            }
        }

        String rawSql = String.format("UPDATE tokens SET status = 'SERVING', assigned_counter_id = %d, service_start_time = '%s', "
                        + "actual_wait_minutes = %d, is_sla_breached = %s WHERE token_id = '%s';",
                counterId, nowStr, token.getActualElapsedWaitMinutes(), token.isSlaBreached() ? "TRUE" : "FALSE", escapeSql(token.getFormattedTokenId()));
        appendToSqlFile("TOKEN DISPATCHED TO DESK " + counterId + ": " + token.getFormattedTokenId(), rawSql);
        logEvent("TOKEN_SERVING", token.getFormattedTokenId(), counterId, "Token dispatched to Counter #" + counterId);
    }

    /**
     * Updates token status to COMPLETED when desk worker finishes.
     */
    public void updateTokenCompleted(Token token) {
        if (token == null) return;
        String nowStr = LocalDateTime.now().format(SQL_DATETIME_FORMATTER);

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "UPDATE tokens SET status = 'COMPLETED', service_end_time = ?, actual_wait_minutes = ? WHERE token_id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, nowStr);
                ps.setLong(2, token.getActualElapsedWaitMinutes());
                ps.setString(3, token.getFormattedTokenId());
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL updateTokenCompleted error: " + e.getMessage());
            }
        }

        String rawSql = String.format("UPDATE tokens SET status = 'COMPLETED', service_end_time = '%s', actual_wait_minutes = %d WHERE token_id = '%s';",
                nowStr, token.getActualElapsedWaitMinutes(), escapeSql(token.getFormattedTokenId()));
        appendToSqlFile("TOKEN SERVICE COMPLETED: " + token.getFormattedTokenId(), rawSql);
        logEvent("TOKEN_COMPLETED", token.getFormattedTokenId(), token.getAssignedCounterId(), "Customer service concluded successfully.");
    }

    /**
     * Updates token status to CANCELLED.
     */
    public void updateTokenCancelled(Token token) {
        if (token == null) return;
        String nowStr = LocalDateTime.now().format(SQL_DATETIME_FORMATTER);

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "UPDATE tokens SET status = 'CANCELLED', service_end_time = ? WHERE token_id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, nowStr);
                ps.setString(2, token.getFormattedTokenId());
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL updateTokenCancelled error: " + e.getMessage());
            }
        }

        String rawSql = String.format("UPDATE tokens SET status = 'CANCELLED', service_end_time = '%s' WHERE token_id = '%s';",
                nowStr, escapeSql(token.getFormattedTokenId()));
        appendToSqlFile("TOKEN CANCELLED: " + token.getFormattedTokenId(), rawSql);
        logEvent("TOKEN_CANCELLED", token.getFormattedTokenId(), null, "Token cancelled by user request.");
    }

    /**
     * Saves service counter operational metrics into MySQL and SQL file.
     */
    public void saveCounter(ServiceCounter counter) {
        if (counter == null) return;

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "INSERT INTO counters (counter_id, counter_name, specialization, is_busy, served_count, "
                    + "total_handling_minutes, avg_handling_time, csat_score_sum, csat_count, avg_csat) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON DUPLICATE KEY UPDATE counter_name=VALUES(counter_name), specialization=VALUES(specialization), "
                    + "is_busy=VALUES(is_busy), served_count=VALUES(served_count), total_handling_minutes=VALUES(total_handling_minutes), "
                    + "avg_handling_time=VALUES(avg_handling_time), csat_score_sum=VALUES(csat_score_sum), "
                    + "csat_count=VALUES(csat_count), avg_csat=VALUES(avg_csat)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, counter.getCounterId());
                ps.setString(2, counter.getCounterName());
                ps.setString(3, counter.getSpecialization().getDisplayName());
                ps.setBoolean(4, counter.isBusy());
                ps.setInt(5, counter.getServedCount());
                ps.setInt(6, (int) Math.round(counter.getAverageHandlingTimeMinutes() * counter.getServedCount()));
                ps.setDouble(7, counter.getAverageHandlingTimeMinutes());
                ps.setInt(8, counter.getCsatScoreSum());
                ps.setInt(9, counter.getCsatCount());
                ps.setDouble(10, counter.getAverageCsat());
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL saveCounter error: " + e.getMessage());
            }
        }

        String rawSql = String.format("INSERT INTO counters (counter_id, counter_name, specialization, is_busy, served_count, "
                        + "total_handling_minutes, avg_handling_time, csat_score_sum, csat_count, avg_csat) "
                        + "VALUES (%d, '%s', '%s', %s, %d, %d, %.2f, %d, %d, %.2f) "
                        + "ON DUPLICATE KEY UPDATE is_busy=VALUES(is_busy), served_count=VALUES(served_count), "
                        + "total_handling_minutes=VALUES(total_handling_minutes), avg_handling_time=VALUES(avg_handling_time), "
                        + "csat_score_sum=VALUES(csat_score_sum), csat_count=VALUES(csat_count), avg_csat=VALUES(avg_csat);",
                counter.getCounterId(), escapeSql(counter.getCounterName()), escapeSql(counter.getSpecialization().getDisplayName()),
                counter.isBusy() ? "TRUE" : "FALSE", counter.getServedCount(),
                (int) Math.round(counter.getAverageHandlingTimeMinutes() * counter.getServedCount()),
                counter.getAverageHandlingTimeMinutes(),
                counter.getCsatScoreSum(),
                counter.getCsatCount(), counter.getAverageCsat());
        appendToSqlFile("UPDATE DESK STATS: " + counter.getCounterName(), rawSql);
    }

    /**
     * Persists customer CSAT survey feedback into database and SQL file.
     */
    public void saveFeedback(String tokenId, CustomerFeedback feedback, int counterId, String customerName) {
        if (tokenId == null || feedback == null) return;
        String nowStr = feedback.getSubmittedAt().format(SQL_DATETIME_FORMATTER);

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "INSERT INTO customer_feedback (token_id, counter_id, customer_name, rating_stars, comments, submitted_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, tokenId);
                ps.setInt(2, counterId);
                ps.setString(3, customerName != null ? customerName : "Valued Customer");
                ps.setInt(4, feedback.getRatingStars());
                ps.setString(5, feedback.getComments());
                ps.setString(6, nowStr);
                ps.executeUpdate();
            } catch (SQLException e) {
                System.err.println("⚠️ MySQL saveFeedback error: " + e.getMessage());
            }
        }

        String rawSql = String.format("INSERT INTO customer_feedback (token_id, counter_id, customer_name, rating_stars, comments, submitted_at) "
                        + "VALUES ('%s', %d, '%s', %d, '%s', '%s');",
                escapeSql(tokenId), counterId, escapeSql(customerName != null ? customerName : "Valued Customer"),
                feedback.getRatingStars(), escapeSql(feedback.getComments()), nowStr);
        appendToSqlFile("CSAT SURVEY SUBMITTED FOR " + tokenId + " (" + feedback.getRatingStars() + "★)", rawSql);
    }

    /**
     * Records an audit event in MySQL and SQL file.
     */
    public void logEvent(String eventType, String tokenId, Integer counterId, String details) {
        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            String sql = "INSERT INTO queue_events (event_type, token_id, counter_id, details) VALUES (?, ?, ?, ?)";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, eventType);
                if (tokenId != null) ps.setString(2, tokenId); else ps.setNull(2, Types.VARCHAR);
                if (counterId != null) ps.setInt(3, counterId); else ps.setNull(3, Types.INTEGER);
                ps.setString(4, details);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        }

        String rawSql = String.format("INSERT INTO queue_events (event_type, token_id, counter_id, details) VALUES ('%s', %s, %s, '%s');",
                escapeSql(eventType), tokenId == null ? "NULL" : "'" + escapeSql(tokenId) + "'",
                counterId == null ? "NULL" : counterId.toString(),
                escapeSql(details));
        appendToSqlFile("AUDIT LOG: " + eventType, rawSql);
    }

    /**
     * Synchronizes current snapshot of memory tokens and counters to MySQL and SQL file.
     */
    public synchronized void syncAll(List<Token> allTokens, Collection<ServiceCounter> counters) {
        if (counters != null) {
            for (ServiceCounter c : counters) {
                saveCounter(c);
            }
        }
        if (allTokens != null) {
            for (Token t : allTokens) {
                saveToken(t);
                if (t.getFeedback() != null) {
                    int cId = t.getAssignedCounterId() != null ? t.getAssignedCounterId() : 1;
                    saveFeedback(t.getFormattedTokenId(), t.getFeedback(), cId, t.getCustomer().getName());
                }
            }
        }
    }

    /**
     * Retrieves database statistics for CLI and web dashboards.
     */
    public Map<String, Object> getDatabaseStatistics() {
        Map<String, Object> stats = new HashMap<>();
        stats.put("connected", isConnected);
        stats.put("host", dbHost);
        stats.put("port", dbPort);
        stats.put("databaseName", dbName);
        stats.put("user", dbUser);
        stats.put("sqlLogPath", sqlLogFile.getAbsolutePath());
        stats.put("sqlFileSizeKb", sqlLogFile.exists() ? (sqlLogFile.length() / 1024.0) : 0.0);

        Connection conn = isConnected ? getConnection() : null;
        if (conn != null) {
            try (Statement stmt = conn.createStatement()) {
                ResultSet rs = stmt.executeQuery("SELECT "
                        + "(SELECT COUNT(*) FROM customers) AS total_customers, "
                        + "(SELECT COUNT(*) FROM tokens) AS total_tokens, "
                        + "(SELECT COUNT(*) FROM tokens WHERE status = 'WAITING') AS waiting_tokens, "
                        + "(SELECT COUNT(*) FROM tokens WHERE status = 'COMPLETED') AS completed_tokens, "
                        + "(SELECT COUNT(*) FROM customer_feedback) AS feedback_count, "
                        + "(SELECT COUNT(*) FROM counters) AS total_counters");
                if (rs.next()) {
                    stats.put("totalCustomers", rs.getInt("total_customers"));
                    stats.put("totalTokens", rs.getInt("total_tokens"));
                    stats.put("waitingTokens", rs.getInt("waiting_tokens"));
                    stats.put("completedTokens", rs.getInt("completed_tokens"));
                    stats.put("feedbackCount", rs.getInt("feedback_count"));
                    stats.put("totalCounters", rs.getInt("total_counters"));
                }
            } catch (SQLException e) {
                stats.put("error", e.getMessage());
            }
        }
        return stats;
    }

    private static String escapeSql(String val) {
        if (val == null) return "";
        return val.replace("'", "''").replace("\\", "\\\\");
    }
}
