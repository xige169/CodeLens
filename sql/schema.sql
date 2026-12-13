CREATE TABLE IF NOT EXISTS sys_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  password_hash VARCHAR(100) NOT NULL,
  role VARCHAR(12) NOT NULL,
  enabled BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS problem (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  teacher_id BIGINT NOT NULL,
  title VARCHAR(200) NOT NULL,
  description TEXT NOT NULL,
  difficulty VARCHAR(20) NOT NULL,
  input_spec TEXT NOT NULL,
  output_spec TEXT NOT NULL,
  reference_code MEDIUMTEXT,
  time_limit_ms INT NOT NULL,
  memory_mb INT NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
  revision INT NOT NULL DEFAULT 1,
  fixture_code VARCHAR(20) UNIQUE,
  FOREIGN KEY (teacher_id) REFERENCES sys_user(id)
);

CREATE TABLE IF NOT EXISTS test_case (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  problem_id BIGINT NOT NULL,
  input_data MEDIUMTEXT NOT NULL,
  expected_output MEDIUMTEXT NOT NULL,
  kind VARCHAR(10) NOT NULL,
  visible BOOLEAN NOT NULL,
  feature VARCHAR(120),
  FOREIGN KEY (problem_id) REFERENCES problem(id)
);

CREATE TABLE IF NOT EXISTS submission (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  student_id BIGINT NOT NULL,
  problem_id BIGINT NOT NULL,
  revision INT NOT NULL,
  language VARCHAR(10) NOT NULL,
  source_code MEDIUMTEXT NOT NULL,
  source_hash CHAR(64) NOT NULL,
  snapshot LONGTEXT NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY (student_id) REFERENCES sys_user(id),
  FOREIGN KEY (problem_id) REFERENCES problem(id)
);

CREATE TABLE IF NOT EXISTS judge_result (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  submission_id BIGINT NOT NULL,
  judge_mode VARCHAR(12) NOT NULL,
  verdict VARCHAR(24) NOT NULL,
  compile_log MEDIUMTEXT NOT NULL,
  environment VARCHAR(500) NOT NULL,
  summary TEXT NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  FOREIGN KEY (submission_id) REFERENCES submission(id)
);

CREATE TABLE IF NOT EXISTS judge_case_result (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  judge_id BIGINT NOT NULL,
  case_id BIGINT NOT NULL,
  verdict VARCHAR(16) NOT NULL,
  actual_output MEDIUMTEXT,
  elapsed_ms BIGINT,
  memory_kb BIGINT,
  UNIQUE (judge_id,case_id),
  FOREIGN KEY (judge_id) REFERENCES judge_result(id)
);

CREATE TABLE IF NOT EXISTS evaluation (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  submission_id BIGINT NOT NULL,
  judge_id BIGINT,
  strategy VARCHAR(24) NOT NULL,
  status VARCHAR(16) NOT NULL,
  judge_mode VARCHAR(12) NOT NULL,
  llm_mode VARCHAR(12) NOT NULL,
  score_valid BOOLEAN NOT NULL DEFAULT FALSE,
  total_score DECIMAL(5,2),
  diagnostic_valid BOOLEAN NOT NULL DEFAULT FALSE,
  rule_version VARCHAR(32) NOT NULL,
  prompt_version VARCHAR(32) NOT NULL,
  failure VARCHAR(200),
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  finished_at DATETIME(6),
  INDEX idx_evaluation_queue (status,id),
  FOREIGN KEY (submission_id) REFERENCES submission(id),
  FOREIGN KEY (judge_id) REFERENCES judge_result(id)
);

CREATE TABLE IF NOT EXISTS evaluation_dimension (
  evaluation_id BIGINT NOT NULL,
  dimension VARCHAR(24) NOT NULL,
  score DECIMAL(5,2),
  maximum INT NOT NULL,
  basis TEXT NOT NULL,
  PRIMARY KEY(evaluation_id, dimension),
  FOREIGN KEY (evaluation_id) REFERENCES evaluation(id)
);

CREATE TABLE IF NOT EXISTS evaluation_error (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  evaluation_id BIGINT NOT NULL,
  category VARCHAR(32) NOT NULL,
  subtype VARCHAR(40) NOT NULL,
  is_primary BOOLEAN NOT NULL,
  verification_status VARCHAR(16) NOT NULL,
  details MEDIUMTEXT NOT NULL,
  FOREIGN KEY (evaluation_id) REFERENCES evaluation(id)
);

CREATE TABLE IF NOT EXISTS evaluation_feedback (
  evaluation_id BIGINT PRIMARY KEY,
  feedback MEDIUMTEXT NOT NULL,
  FOREIGN KEY (evaluation_id) REFERENCES evaluation(id)
);

CREATE TABLE IF NOT EXISTS llm_call_log (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  evaluation_id BIGINT NOT NULL,
  model_name VARCHAR(180) NOT NULL,
  prompt_version VARCHAR(32) NOT NULL,
  request_body LONGTEXT NOT NULL,
  response_body LONGTEXT,
  elapsed_ms BIGINT NOT NULL,
  status VARCHAR(32) NOT NULL,
  FOREIGN KEY (evaluation_id) REFERENCES evaluation(id)
);

CREATE TABLE IF NOT EXISTS model_settings (
  id TINYINT PRIMARY KEY,
  revision BIGINT NOT NULL DEFAULT 0,
  mode VARCHAR(10) NOT NULL DEFAULT 'MOCK',
  base_url VARCHAR(512) NOT NULL DEFAULT '',
  model_name VARCHAR(180) NOT NULL DEFAULT '',
  encrypted_key VARBINARY(8192)
);
INSERT IGNORE INTO model_settings (id) VALUES (1);

CREATE TABLE IF NOT EXISTS problem_bookmark (
  student_id BIGINT NOT NULL,
  problem_id BIGINT NOT NULL,
  PRIMARY KEY (student_id, problem_id),
  FOREIGN KEY (student_id) REFERENCES sys_user(id),
  FOREIGN KEY (problem_id) REFERENCES problem(id)
);
