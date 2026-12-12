CREATE TABLE IF NOT EXISTS experiment_call (
  run_id CHAR(32) NOT NULL,
  dataset_sha256 CHAR(64) NOT NULL,
  sample_id BIGINT NOT NULL,
  strategy VARCHAR(20) NOT NULL,
  round_no INT NOT NULL,
  attempt_no INT NOT NULL,
  model_name VARCHAR(200) NOT NULL,
  status VARCHAR(40) NOT NULL,
  elapsed_ms BIGINT NOT NULL,
  request_body LONGTEXT NOT NULL,
  response_body LONGTEXT,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (run_id, sample_id, strategy, round_no, attempt_no)
);
