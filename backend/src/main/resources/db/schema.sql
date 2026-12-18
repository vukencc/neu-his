-- Codex 辅助搭建。科室字典供 H2 与 MySQL 共享，仅在空库执行。
CREATE TABLE department (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    dept_code VARCHAR(64) NOT NULL UNIQUE,
    dept_name VARCHAR(64) NOT NULL,
    dept_type VARCHAR(64) NOT NULL,
    delmark TINYINT NOT NULL DEFAULT 1,
    CHECK (delmark IN (0, 1))
);

-- Codex 辅助实现。模拟医生各有一个每日班次，排班实例保留当日余号和停诊状态。
CREATE TABLE triage_doctor (
    id BIGINT PRIMARY KEY,
    department_id BIGINT NOT NULL,
    doctor_name VARCHAR(40) NOT NULL,
    job_title VARCHAR(40) NOT NULL,
    specialty VARCHAR(80) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    fee DECIMAL(8,2) NOT NULL,
    capacity INT NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    FOREIGN KEY (department_id) REFERENCES department(id),
    CHECK (start_time < end_time AND capacity > 0 AND fee >= 0 AND enabled IN (0, 1))
);
CREATE TABLE triage_slot (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    doctor_id BIGINT NOT NULL,
    slot_date DATE NOT NULL,
    remaining INT NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    UNIQUE (doctor_id, slot_date),
    FOREIGN KEY (doctor_id) REFERENCES triage_doctor(id),
    CHECK (remaining >= 0 AND enabled IN (0, 1))
);

-- 每个模拟会话只允许一条挂号。回执快照不受日后科室更名、费用或时段调整影响。
CREATE TABLE triage_booking (
    receipt_no VARCHAR(40) PRIMARY KEY,
    owner_key CHAR(36) NOT NULL UNIQUE,
    confirmation_id CHAR(36) NOT NULL UNIQUE,
    department_id BIGINT NOT NULL,
    slot_id BIGINT NOT NULL,
    doctor_name VARCHAR(40) NOT NULL,
    department_name VARCHAR(64) NOT NULL,
    slot_date DATE NOT NULL,
    slot_period VARCHAR(40) NOT NULL,
    fee DECIMAL(8,2) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (slot_id) REFERENCES triage_slot(id),
    FOREIGN KEY (department_id) REFERENCES department(id)
);
