ALTER TABLE jobs
ADD COLUMN run_after TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_jobs_status_run_after_created_at
    ON jobs (status, run_after ASC, created_at ASC);

