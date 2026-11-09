# Architecture: AI Code Review Bot

| | |
|---|---|
| **Status** | Draft v1.0 |
| **Author** | Maniboy |
| **Last updated** | 2026-11-07 |
| **Related** | [PRD.md](./PRD.md) |

---

## 1. Purpose

This document describes how the AI Code Review Bot is structured: its components, the review pipeline, data model, key design decisions, and how it is deployed and operated. Product goals and requirements live in the PRD.

## 2. System Context

```
+-----------+   webhooks    +---------------------+   REST    +-----------+
|  GitHub   | ------------> |  Review Bot Backend | <-------> |  GitHub   |
|  (PR      |               |    (Spring Boot)    |   API     |  API      |
|  events)  | <------------ |                     |           |           |
+-----------+  review posts +----------+----------+           +-----------+
                                       |
                    +------------------+------------------+
                    |                  |                  |
                    v                  v                  v
             +------------+    +---------------+    +-----------+
             | PostgreSQL |    | Analysis      |    |  React    |
             |            |    | provider      |    | Dashboard |
             |            |    | (LLM, behind  |    |           |
             |            |    |  an interface)|    |           |
             +------------+    +---------------+    +-----------+
```

External actors:
- **GitHub**: source of PR events; target for posted reviews.
- **Developers**: see comments on PRs; use the dashboard for history and settings.
- **Analysis provider**: an LLM service called through a provider-agnostic interface.

## 3. High-Level Design

The system is a single Spring Boot service with two responsibilities, split logically but deployed together for the MVP:

1. **Ingestion**: receive and verify webhooks, then enqueue work. Must respond fast.
2. **Review pipeline**: a background worker that fetches diffs, analyzes them, validates findings, and posts the review.

A separate React single-page app consumes a REST API exposed by the same backend.

### Why a modular monolith
- One deployable keeps the MVP simple to build, run, and debug.
- Clear package boundaries let components be split out later (for example, moving the worker into its own service) without a rewrite.

## 4. Components

### 4.1 Webhook Controller
- Endpoint: `POST /webhooks/github`
- Verifies the `X-Hub-Signature-256` header (HMAC SHA-256) against the raw request body, using constant-time comparison.
- Checks `X-GitHub-Delivery` for duplicates (idempotency).
- Accepts only relevant events and actions: `pull_request` (opened, synchronize, reopened, ready_for_review), plus `issue_comment` and `pull_request_review_comment` for interactions.
- Enqueues a job and returns `200` within one second. No analysis happens in the request thread.

### 4.2 GitHub Client
Responsibilities:
- **App authentication**: sign a short-lived JWT with the App private key, then exchange it for an installation access token. Tokens are cached per installation and refreshed before expiry.
- Fetch PR metadata, changed files, unified diff, and file contents where needed.
- Fetch `.reviewbot.yml` from the repository's default branch.
- Post reviews and comments, and read reactions.
- Respect rate limits using response headers and retry with backoff.

Recommended library: `hub4j/github-api`, wrapped behind an internal interface so it can be replaced or mocked in tests.

### 4.3 Job Queue
MVP: a PostgreSQL-backed queue.
- Jobs table with status (`queued`, `running`, `completed`, `failed`), attempt count, and `run_after` timestamp.
- Workers claim jobs using `SELECT ... FOR UPDATE SKIP LOCKED`, which allows several workers to run safely.
- Failed jobs are retried with exponential backoff up to a maximum, then marked failed.
- Stale `running` jobs (worker crashed) are reclaimed after a timeout.

Upgrade path: Redis or RabbitMQ if throughput or latency needs grow. The queue sits behind an interface to keep this change contained.

### 4.4 Review Worker (Pipeline Orchestrator)
Coordinates the steps in section 5. Stateless; all state lives in PostgreSQL.

### 4.5 Diff Processor
- Parses unified diffs into files, hunks, and lines.
- Builds a lookup from (file, new-file line number) to GitHub diff position, which GitHub's review API requires.
- Filters files using default and user-configured ignore patterns (lockfiles, minified files, generated code, binaries, vendored directories).
- Splits large changes into chunks, prioritizing source files over tests and docs.

This component carries the most subtle logic and gets the heaviest unit testing.

### 4.6 Analysis Service
- Builds prompts from the diff chunks, the repo config, and limited surrounding context.
- Calls the analysis provider through an `AnalysisProvider` interface, so the provider can be swapped without touching the pipeline.
- Requests **structured JSON output** matching the finding schema, and parses it strictly. Malformed output triggers one retry, then the chunk is skipped and logged.

### 4.7 Finding Validator
Applied to every finding before it can be posted:
1. **Evidence check**: the quoted code snippet must exist in the diff at or near the stated line.
2. **Position mapping**: the line must map to a valid diff position; otherwise the finding is moved into the summary rather than posted inline.
3. **Confidence threshold**: findings below the configured threshold are dropped.
4. **Deduplication**: identical or near-identical findings are merged.
5. **Ranking and cap**: sorted by severity and confidence, then capped at `max_comments`.

### 4.8 Review Publisher
- Posts one PR review containing the summary and all inline comments (one notification instead of many).
- Uses suggested-change blocks where a concrete fix is available.
- Stores GitHub's returned comment IDs so reactions and replies can be tied back to findings.

### 4.9 Config Loader
- Reads and validates `.reviewbot.yml`; falls back to defaults on absence or invalid content.
- Caches parsed config per repository and commit.
- Invalid config produces a visible note in the review summary instead of silent failure.

### 4.10 Dashboard API and UI
- REST endpoints for repositories, reviews, findings, feedback stats, and settings.
- Authentication through GitHub OAuth; a user sees only repositories from their own installations.
- React SPA for review history, category and severity breakdowns, and feedback stats.

## 5. Review Pipeline (Sequence)

```
GitHub          Webhook API        Queue           Worker            Analysis      PostgreSQL
  |  PR event       |                 |                |                  |              |
  |---------------->|                 |                |                  |              |
  |                 | verify sig      |                |                  |              |
  |                 | dedupe delivery |                |                  |              |
  |                 |---------------->| enqueue job    |                  |              |
  |<----- 200 ------|                 |                |                  |              |
  |                 |                 |--- claim ----->|                  |              |
  |<----------------------- fetch diff + config -------|                  |              |
  |                 |                 |                | filter + chunk   |              |
  |                 |                 |                |----- analyze --->|              |
  |                 |                 |                |<-- findings -----|              |
  |                 |                 |                | validate, map,   |              |
  |                 |                 |                | dedupe, rank     |              |
  |<------------------ post review --------------------|                  |              |
  |                 |                 |                |-------- store review + findings->|
```

### Step-by-step
1. **Receive**: verify signature, deduplicate by delivery ID, enqueue, return 200.
2. **Claim**: a worker claims the job and marks the review `running`.
3. **Fetch**: get the PR diff, changed file list, and repo config.
4. **Incremental scope**: on a `synchronize` event, review only changes since the last reviewed commit SHA.
5. **Filter and chunk**: apply ignore rules, cap total size, prioritize files.
6. **Analyze**: each chunk is sent to the analysis provider; findings are returned as JSON.
7. **Validate**: evidence check, position mapping, confidence filter, dedupe, rank, cap.
8. **Publish**: post a single review with the summary and inline comments.
9. **Persist**: store the review, findings, and GitHub comment IDs; mark `completed`.
10. **Failure handling**: on error, retry with backoff; after final failure, mark `failed` and optionally post a brief notice.

## 6. Data Model

```
installations 1 ---- * repositories 1 ---- * reviews 1 ---- * findings
                                               |
                                               * jobs (one active per review)
```

### Tables

**installations**
| Column | Type | Notes |
|---|---|---|
| id | bigint PK | |
| github_installation_id | bigint unique | |
| account_login | text | |
| created_at | timestamptz | |

**repositories**
| Column | Type | Notes |
|---|---|---|
| id | bigint PK | |
| installation_id | bigint FK | |
| full_name | text | `owner/repo` |
| config_json | jsonb | cached parsed config |
| active | boolean | |

**reviews**
| Column | Type | Notes |
|---|---|---|
| id | bigint PK | |
| repository_id | bigint FK | |
| pr_number | int | |
| commit_sha | text | head commit reviewed |
| base_sha | text | last reviewed commit for incremental runs |
| status | text | queued, running, completed, failed |
| summary | text | |
| duration_ms | int | |
| created_at | timestamptz | |

Unique constraint on (`repository_id`, `pr_number`, `commit_sha`) provides idempotency.

**findings**
| Column | Type | Notes |
|---|---|---|
| id | bigint PK | |
| review_id | bigint FK | |
| file_path | text | |
| line | int | |
| severity | text | critical, high, medium, low |
| category | text | bug, security, performance, readability, suggestion |
| confidence | real | 0 to 1 |
| message | text | |
| suggestion | text | nullable |
| github_comment_id | bigint | nullable |
| posted | boolean | |
| feedback | text | helpful, not_helpful, none |

**jobs**
| Column | Type | Notes |
|---|---|---|
| id | bigint PK | |
| type | text | review, feedback_sync, explain |
| payload | jsonb | |
| status | text | |
| attempts | int | |
| run_after | timestamptz | |
| locked_at | timestamptz | |

**webhook_deliveries**
| Column | Type | Notes |
|---|---|---|
| delivery_id | text PK | from `X-GitHub-Delivery` |
| received_at | timestamptz | |

Source code is not stored. Only findings metadata and short evidence snippets are retained.

## 7. API Surface

### Webhook
| Method | Path | Purpose |
|---|---|---|
| POST | `/webhooks/github` | GitHub event intake |

### Dashboard REST API
| Method | Path | Purpose |
|---|---|---|
| GET | `/api/me` | Current user and installations |
| GET | `/api/repos` | List accessible repositories |
| GET | `/api/repos/{id}/reviews` | Review history (paginated) |
| GET | `/api/reviews/{id}` | Review detail with findings |
| GET | `/api/repos/{id}/stats` | Category, severity, and feedback stats |
| PUT | `/api/repos/{id}/settings` | Update repo settings |

### Internal interfaces
```java
interface AnalysisProvider {
    List<Finding> analyze(AnalysisRequest request);
}

interface JobQueue {
    void enqueue(Job job);
    Optional<Job> claimNext();
    void complete(Job job);
    void fail(Job job, Throwable error);
}

interface GitHubGateway {
    PullRequestDiff fetchDiff(long installationId, String repo, int prNumber);
    void postReview(long installationId, String repo, int prNumber, ReviewPayload payload);
}
```

## 8. Package Structure (Backend)

```
com.reviewbot
├── webhook        # controller, signature verification, delivery dedupe
├── github         # app auth, API client, gateway implementation
├── queue          # job model, queue implementation, worker runner
├── pipeline       # review orchestration
├── diff           # diff parser, position mapper, file filters, chunker
├── analysis       # provider interface, prompt builder, response parser
├── validation     # finding validator, dedupe, ranking
├── publish        # review builder and poster
├── config         # .reviewbot.yml loader and defaults
├── domain         # entities and repositories
├── api            # dashboard REST controllers and DTOs
└── common         # errors, logging, utilities
```

## 9. Key Design Decisions

| # | Decision | Rationale | Trade-off |
|---|---|---|---|
| 1 | Respond to webhooks immediately, process async | GitHub times out slow endpoints and retries them | Requires a queue and job state |
| 2 | PostgreSQL-backed queue for MVP | No extra infrastructure; transactional with app data | Lower throughput than a dedicated broker |
| 3 | Structured JSON output from analysis | Reliable parsing and validation | Needs schema enforcement and retries on bad output |
| 4 | Verify every finding against the diff | Prevents hallucinated comments | Some valid findings are demoted to the summary |
| 5 | One review per run, not many separate comments | Fewer notifications; atomic result | Slightly more complex payload building |
| 6 | Provider-agnostic `AnalysisProvider` interface | Swap or compare providers; simpler testing | One extra abstraction layer |
| 7 | Incremental review on new commits | Lower cost and less repeated noise | Must track last reviewed SHA correctly |
| 8 | Store findings, not source code | Privacy and smaller storage footprint | Cannot re-run analysis without re-fetching code |
| 9 | Modular monolith | Fast to build and operate | Needs discipline to keep module boundaries clean |

## 10. Cross-Cutting Concerns

### Security
- Webhook signature verification on every request, constant-time compare.
- App private key and webhook secret kept in environment variables or a secrets manager, never in the repository.
- Installation tokens are short-lived and never persisted.
- Least-privilege App permissions (see PRD section 10).
- Dashboard access scoped by installation; OAuth state parameter used to prevent CSRF.
- Input from PRs (titles, code, comments) is treated as untrusted. Prompt construction separates instructions from content, and model output is never executed or used to build shell commands or queries.
- PRs from forks run with read-only context and no repository secrets.

### Privacy
- Diffs are processed in memory and not written to logs.
- Only short evidence snippets tied to findings are stored.
- Retention policy: review data is deleted when a repository is uninstalled, plus a configurable maximum age.

### Reliability
- Idempotent processing keyed on delivery ID and (repo, PR, commit SHA).
- Retries with exponential backoff and jitter; dead-job handling after max attempts.
- Per-installation concurrency limits so one busy repo cannot starve others.
- Graceful degradation: if inline mapping fails, content moves to the summary; if analysis fails, a short notice is posted instead of nothing.

### Cost and Rate Control
- Hard caps on files, lines, and input size per review.
- Skip unchanged files and cache results per commit SHA.
- Throttle analysis calls per installation and handle provider rate limits with backoff.

### Observability
- Structured JSON logs with delivery ID, review ID, repo, and PR number as correlation fields.
- Metrics: webhook latency, queue depth, review duration, findings per review, failure rate, retry count.
- Health endpoint (`/actuator/health`) and alerts on failure-rate spikes and queue backlog.

## 11. Deployment

```
              Internet
                 |
         HTTPS (public URL)
                 |
        +-----------------+
        |  Reverse proxy  |
        |  / platform LB  |
        +--------+--------+
                 |
        +--------v--------+        +--------------+
        | Spring Boot app |------->| PostgreSQL   |
        | (API + workers) |        | (managed)    |
        +--------+--------+        +--------------+
                 |
        Static hosting for React build (or served by the app)
```

- **Environments**: local (ngrok or smee.io for webhooks), staging, production.
- **Hosting**: any platform offering a public HTTPS endpoint and managed PostgreSQL (Render, Railway, or a small VPS).
- **Configuration**: 12-factor style environment variables.
- **Database migrations**: Flyway or Liquibase, run on startup.
- **CI/CD**: GitHub Actions runs tests on every PR and deploys on merge to `main`.

### Environment Variables
| Variable | Purpose |
|---|---|
| `GITHUB_APP_ID` | GitHub App identifier |
| `GITHUB_APP_PRIVATE_KEY` | App private key (PEM) |
| `GITHUB_WEBHOOK_SECRET` | Webhook signature secret |
| `GITHUB_OAUTH_CLIENT_ID` / `GITHUB_OAUTH_CLIENT_SECRET` | Dashboard sign-in |
| `DATABASE_URL` | PostgreSQL connection string |
| `ANALYSIS_PROVIDER` | Which analysis provider implementation to use |
| `ANALYSIS_API_KEY` | Credential for the analysis provider |
| `MAX_FILES_PER_REVIEW` / `MAX_INPUT_CHARS` | Size caps |

## 12. Testing Strategy

| Level | Focus |
|---|---|
| **Unit** | Diff parser and position mapper (most critical), validator, config loader, signature verification |
| **Integration** | Webhook to queue to worker flow using a test database and a mocked GitHub gateway |
| **Contract** | Analysis response parsing against recorded sample outputs, including malformed cases |
| **End-to-end** | A test repository with scripted PRs, verifying that comments land on the right lines |
| **Evaluation** | Benchmark of 20-30 PRs with planted bugs, measuring precision, recall, and noise (see PRD section 11) |

## 13. Scalability and Evolution

**Current limits (MVP)**: a single app instance with a DB-backed queue comfortably handles small-team workloads.

**Growth path**
1. Run multiple app instances; `SKIP LOCKED` keeps workers from colliding.
2. Split the review worker into its own deployable service.
3. Move the queue to Redis or RabbitMQ.
4. Add read replicas or caching for dashboard queries.
5. Add result caching and a lightweight pre-filter to skip trivial PRs.
6. Support additional platforms (such as GitLab) by implementing a new gateway behind the same interface.

## 14. Open Technical Questions

1. How much surrounding file context should be sent with each hunk, and how is the cost balanced against accuracy?
2. How should multi-file reasoning (for example, a changed function signature used elsewhere) be handled in v1?
3. Should the dashboard live in the same deployable or as a separately hosted static site?
4. What retention period is appropriate for stored findings?
5. How should forked PRs from untrusted contributors be handled by default?
