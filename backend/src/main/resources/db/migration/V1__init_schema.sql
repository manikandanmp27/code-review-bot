-- Table: webhook_deliveries
-- Records raw incoming GitHub webhook events for deduplication and audit
CREATE TABLE webhook_deliveries (
    id VARCHAR(64) NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(32) NOT NULL DEFAULT 'RECEIVED',
    CONSTRAINT pk_webhook_deliveries PRIMARY KEY (id)
);

-- Index for querying recent deliveries and stale record cleanup
CREATE INDEX idx_webhook_deliveries_received_at ON webhook_deliveries (received_at DESC);

-- Table: jobs
-- Asynchronous queue jobs dispatched to process pull request code reviews
CREATE TABLE jobs (
    id BIGSERIAL NOT NULL,
    delivery_id VARCHAR(64) NOT NULL,
    installation_id BIGINT NOT NULL,
    repository_id BIGINT NOT NULL,
    pr_number INT NOT NULL,
    head_sha VARCHAR(64) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_jobs PRIMARY KEY (id),
    CONSTRAINT fk_jobs_webhook_delivery FOREIGN KEY (delivery_id) 
        REFERENCES webhook_deliveries (id) ON DELETE CASCADE,
    CONSTRAINT chk_jobs_status CHECK (status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'FAILED'))
);

-- Index for worker claiming jobs via SELECT ... FOR UPDATE SKIP LOCKED
CREATE INDEX idx_jobs_status_created_at ON jobs (status, created_at ASC);

-- Index for foreign key lookups
CREATE INDEX idx_jobs_delivery_id ON jobs (delivery_id);

-- Composite index to check existing pending or active jobs for a specific PR commit
CREATE INDEX idx_jobs_repo_pr_head ON jobs (repository_id, pr_number, head_sha);
