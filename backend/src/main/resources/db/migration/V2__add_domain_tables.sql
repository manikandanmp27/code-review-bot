-- Table: installations
-- Stores GitHub App installations on developer accounts or organizations
CREATE TABLE installations (
    id BIGSERIAL NOT NULL,
    github_installation_id BIGINT NOT NULL,
    account_login VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_installations PRIMARY KEY (id),
    CONSTRAINT uq_installations_github_id UNIQUE (github_installation_id)
);

CREATE INDEX idx_installations_account_login ON installations (account_login);

-- Table: repositories
-- Repositories where the GitHub App is installed and active
CREATE TABLE repositories (
    id BIGSERIAL NOT NULL,
    installation_id BIGINT NOT NULL,
    github_repo_id BIGINT NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    config_json JSONB,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_repositories PRIMARY KEY (id),
    CONSTRAINT fk_repositories_installation FOREIGN KEY (installation_id)
        REFERENCES installations (id) ON DELETE CASCADE,
    CONSTRAINT uq_repositories_github_repo_id UNIQUE (github_repo_id)
);

CREATE INDEX idx_repositories_installation_id ON repositories (installation_id);
CREATE INDEX idx_repositories_full_name ON repositories (full_name);

-- Table: reviews
-- Pull request review lifecycle executions
CREATE TABLE reviews (
    id BIGSERIAL NOT NULL,
    repository_id BIGINT NOT NULL,
    pr_number INT NOT NULL,
    commit_sha VARCHAR(64) NOT NULL,
    base_sha VARCHAR(64),
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    summary TEXT,
    duration_ms INT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    CONSTRAINT pk_reviews PRIMARY KEY (id),
    CONSTRAINT fk_reviews_repository FOREIGN KEY (repository_id)
        REFERENCES repositories (id) ON DELETE CASCADE,
    CONSTRAINT chk_reviews_status CHECK (status IN ('PENDING', 'RUNNING', 'COMPLETED', 'FAILED')),
    CONSTRAINT uq_reviews_repo_pr_commit UNIQUE (repository_id, pr_number, commit_sha)
);

CREATE INDEX idx_reviews_repo_pr ON reviews (repository_id, pr_number);
CREATE INDEX idx_reviews_status ON reviews (status);

-- Table: findings
-- Review issues and suggestions identified by the analysis engine
CREATE TABLE findings (
    id BIGSERIAL NOT NULL,
    review_id BIGINT NOT NULL,
    file_path VARCHAR(512) NOT NULL,
    line_number INT NOT NULL,
    severity VARCHAR(32) NOT NULL,
    category VARCHAR(64) NOT NULL,
    confidence REAL NOT NULL DEFAULT 1.0,
    message TEXT NOT NULL,
    suggestion TEXT,
    github_comment_id BIGINT,
    posted BOOLEAN NOT NULL DEFAULT FALSE,
    feedback VARCHAR(32) NOT NULL DEFAULT 'NONE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_findings PRIMARY KEY (id),
    CONSTRAINT fk_findings_review FOREIGN KEY (review_id)
        REFERENCES reviews (id) ON DELETE CASCADE,
    CONSTRAINT chk_findings_severity CHECK (severity IN ('CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFO')),
    CONSTRAINT chk_findings_feedback CHECK (feedback IN ('NONE', 'HELPFUL', 'NOT_HELPFUL'))
);

CREATE INDEX idx_findings_review_id ON findings (review_id);
CREATE INDEX idx_findings_github_comment_id ON findings (github_comment_id);

