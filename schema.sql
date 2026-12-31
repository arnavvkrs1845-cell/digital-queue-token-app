-- =====================================================================
-- 🎟️ OmniQueue Pro — Digital Queue & Token Management System
-- Database Schema: queue_system_db
-- RDBMS: MySQL 8.0+
-- Configure DB credentials via DB_USER / DB_PASSWORD env vars or -Ddb.* flags
-- =====================================================================

CREATE DATABASE IF NOT EXISTS queue_system_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE queue_system_db;

-- ---------------------------------------------------------------------
-- 1. Customers Table (Supports Regular, Senior Citizen, and VIP Tiers)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customers (
    customer_id VARCHAR(50) NOT NULL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    customer_type VARCHAR(50) NOT NULL,
    priority_level VARCHAR(20) NOT NULL,
    priority_rank INT NOT NULL,
    age INT DEFAULT NULL,
    membership_tier VARCHAR(50) DEFAULT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_customer_type (customer_type),
    INDEX idx_priority_rank (priority_rank)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------
-- 2. Service Counters Table (Desks with Skill-Based Routing & CSAT)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS counters (
    counter_id INT NOT NULL PRIMARY KEY,
    counter_name VARCHAR(100) NOT NULL,
    specialization VARCHAR(100) NOT NULL,
    is_busy BOOLEAN DEFAULT FALSE,
    served_count INT DEFAULT 0,
    total_handling_minutes INT DEFAULT 0,
    avg_handling_time DECIMAL(5,2) DEFAULT 0.00,
    csat_score_sum INT DEFAULT 0,
    csat_count INT DEFAULT 0,
    avg_csat DECIMAL(3,2) DEFAULT 5.00,
    last_updated TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------
-- 3. Tokens Table (Lifecycle, SLA Targets, Anti-Starvation Aging)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tokens (
    token_id VARCHAR(50) NOT NULL PRIMARY KEY,
    sequence_number INT NOT NULL,
    customer_id VARCHAR(50) NOT NULL,
    service_type VARCHAR(50) NOT NULL,
    status ENUM('WAITING', 'SERVING', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'WAITING',
    issue_time DATETIME NOT NULL,
    sla_target_minutes INT NOT NULL,
    estimated_service_minutes INT NOT NULL,
    initial_rank INT NOT NULL,
    effective_priority_score DECIMAL(6,2) NOT NULL,
    assigned_counter_id INT DEFAULT NULL,
    service_start_time DATETIME DEFAULT NULL,
    service_end_time DATETIME DEFAULT NULL,
    actual_wait_minutes INT DEFAULT 0,
    simulated_aging_minutes INT DEFAULT 0,
    is_sla_breached BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_token_status (status),
    INDEX idx_issue_time (issue_time),
    INDEX idx_effective_score (effective_priority_score),
    CONSTRAINT fk_tokens_customer FOREIGN KEY (customer_id) REFERENCES customers(customer_id) ON DELETE CASCADE,
    CONSTRAINT fk_tokens_counter FOREIGN KEY (assigned_counter_id) REFERENCES counters(counter_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------
-- 4. Customer Feedback Table (Post-Service CSAT Surveys & Ratings)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customer_feedback (
    feedback_id INT AUTO_INCREMENT PRIMARY KEY,
    token_id VARCHAR(50) NOT NULL,
    counter_id INT DEFAULT NULL,
    customer_name VARCHAR(100) NOT NULL,
    rating_stars INT NOT NULL CHECK (rating_stars BETWEEN 1 AND 5),
    comments TEXT,
    submitted_at DATETIME NOT NULL,
    INDEX idx_feedback_counter (counter_id),
    INDEX idx_feedback_rating (rating_stars),
    CONSTRAINT fk_feedback_token FOREIGN KEY (token_id) REFERENCES tokens(token_id) ON DELETE CASCADE,
    CONSTRAINT fk_feedback_counter FOREIGN KEY (counter_id) REFERENCES counters(counter_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------
-- 5. Queue Audit & Event Log Table (Detailed State Transitions)
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS queue_events (
    event_id INT AUTO_INCREMENT PRIMARY KEY,
    event_type VARCHAR(50) NOT NULL,
    token_id VARCHAR(50) DEFAULT NULL,
    counter_id INT DEFAULT NULL,
    details TEXT,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_event_type (event_type),
    INDEX idx_event_token (token_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------
-- 6. Analytical Views for Reporting & Dashboards
-- ---------------------------------------------------------------------

-- View: Active Waiting Queue Ordered by Anti-Starvation Effective Score
CREATE OR REPLACE VIEW v_active_queue AS
SELECT 
    t.token_id,
    c.name AS customer_name,
    c.customer_type,
    c.priority_level,
    t.service_type,
    t.issue_time,
    t.sla_target_minutes,
    t.effective_priority_score,
    t.is_sla_breached,
    t.status
FROM tokens t
JOIN customers c ON t.customer_id = c.customer_id
WHERE t.status = 'WAITING'
ORDER BY t.effective_priority_score ASC, t.sequence_number ASC;

-- View: Desk Performance & CSAT Leaderboard
CREATE OR REPLACE VIEW v_counter_leaderboard AS
SELECT 
    counter_id,
    counter_name,
    specialization,
    is_busy,
    served_count,
    avg_handling_time,
    avg_csat
FROM counters
ORDER BY served_count DESC, avg_csat DESC;

-- View: Executive System Overview
CREATE OR REPLACE VIEW v_executive_overview AS
SELECT
    (SELECT COUNT(*) FROM tokens) AS total_tokens_issued,
    (SELECT COUNT(*) FROM tokens WHERE status = 'WAITING') AS total_waiting,
    (SELECT COUNT(*) FROM tokens WHERE status = 'SERVING') AS total_serving,
    (SELECT COUNT(*) FROM tokens WHERE status = 'COMPLETED') AS total_completed,
    (SELECT COUNT(*) FROM tokens WHERE status = 'CANCELLED') AS total_cancelled,
    (SELECT COUNT(*) FROM tokens WHERE is_sla_breached = TRUE) AS total_sla_breaches,
    (SELECT ROUND(AVG(rating_stars), 2) FROM customer_feedback) AS overall_avg_csat;

-- Pre-seed default service desks
INSERT INTO counters (counter_id, counter_name, specialization, is_busy, served_count, total_handling_minutes, avg_handling_time, csat_score_sum, csat_count, avg_csat)
VALUES 
    (1, 'Counter Desk 1', 'Rapid Cash & Bill Pay Specialization', FALSE, 0, 0, 0.00, 0, 0, 5.00),
    (2, 'Counter Desk 2', 'Comprehensive Account Services Specialization', FALSE, 0, 0, 0.00, 0, 0, 5.00),
    (3, 'Counter Desk 3', 'Priority VIP & Advisory Desk Specialization', FALSE, 0, 0, 0.00, 0, 0, 5.00)
ON DUPLICATE KEY UPDATE counter_name = VALUES(counter_name), specialization = VALUES(specialization);
