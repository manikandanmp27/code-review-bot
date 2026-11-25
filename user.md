# Implementation Guide: Backend Scaffolding

This document details each step implemented during the initial setup of the AI Code Review Bot, what was created, and why.

---

## 1. Root Configuration Files

### `docker-compose.yml`
- **What was done**: Configured a PostgreSQL 16 container (`reviewbot-postgres`) on port `5432`, persistent named volume (`postgres_data`), database name `reviewbot_db`, user `postgres`, password `postgres`, and a `pg_isready` healthcheck.
- **Why**: Provides an isolated, reproducible local database matching the target production version without requiring manual installation on developer machines.

### `.gitignore`
- **What was done**: Added exclusion rules for Java build targets (`target/`, `*.jar`), IDE files (`.idea/`, `.vscode/`, `*.iml`), OS files, local environment files (`.env`), and secret keys (`*.pem`, `*.key`).
- **Why**: Prevents committing build artifacts, machine-specific configurations, and sensitive credentials (especially GitHub App private keys).

### `.env.example`
- **What was done**: Documented all required environment variables for the database, GitHub App (`GITHUB_APP_ID`, `GITHUB_WEBHOOK_SECRET`, `GITHUB_APP_PRIVATE_KEY_PATH`), LLM provider, queue intervals, and logging.
- **Why**: Acts as a setup template for local and production deployments without exposing actual secrets in version control.

---

## 2. Backend Build & Application Entry

### `backend/pom.xml`
- **What was done**: Created a Maven project configuration using Java 21 and Spring Boot 3.3.5. Added dependencies:
  - `spring-boot-starter-web` (REST endpoints)
  - `spring-boot-starter-data-jpa` (ORM & database access)
  - `spring-boot-starter-validation` (Bean validation)
  - `org.postgresql:postgresql` (PostgreSQL JDBC driver)
  - `org.flywaydb:flyway-core` & `flyway-database-postgresql` (Database migrations)
  - `org.projectlombok:lombok` (Boilerplate reduction with compiler annotation processing)
  - `org.kohsuke:github-api:1.326` (GitHub integration)
  - `spring-boot-starter-test` & `org.testcontainers:postgresql` (Testing with real PostgreSQL containers)
- **Why**: Establishes the core tech stack required for resilient database access, schema migrations, GitHub API communication, and integration testing.

### `backend/src/main/java/com/reviewbot/ReviewBotApplication.java`
- **What was done**: Created the Spring Boot entry point class under `com.reviewbot`.
- **Why**: Standard entry point required to bootstrap the Spring context, component scanning, and application lifecycle.

---

## 3. Package Architecture Scaffolding

Created package structures and `package-info.java` files under `com.reviewbot`:

| Package | What Was Done | Why |
|---|---|---|
| `webhook` | Controller and signature verification module | Ingests GitHub webhooks, verifies HMAC SHA-256 signatures, deduplicates deliveries, and responds within 1s. |
| `github` | GitHub App API and auth client | Handles JWT signing, installation token caching, and API calls to fetch diffs and PR metadata. |
| `queue` | PostgreSQL queue worker | Implements concurrent job polling using `SELECT ... FOR UPDATE SKIP LOCKED`, state handling, and retries. |
| `pipeline` | Review pipeline orchestrator | Coordinates diff fetching, filtering, AI analysis, validation, and publishing into a single flow. |
| `diff` | Git patch parsing and line mapper | Parses unified diffs, filters ignored paths, chunks changes, and maps file lines to GitHub diff positions. |
| `analysis` | LLM prompt creation & provider interface | Defines `AnalysisProvider` abstraction and parses structured JSON findings from LLM responses. |
| `validation` | Finding validator and filter | Verifies findings exist in the diff, filters hallucinations, drops low-confidence items, and merges duplicates. |
| `publish` | GitHub review publisher | Formats findings, generates code suggestion blocks, and submits reviews via the GitHub API. |
| `domain` | Common JPA entities & repositories | Holds models for repositories, reviews, findings, and feedback. |
| `config` | Infrastructure configuration | Configures thread pools, async executors, REST clients, and security settings. |

- **Why**: Establishes clear modular boundaries upfront to avoid tight coupling and circular dependencies as features are implemented.

---

## 4. Database Migration & Configuration

### `backend/src/main/resources/application.yml`
- **What was done**: Configured datasource properties using environment variables with local Docker defaults, HikariCP pool settings, Hibernate `ddl-auto: validate`, Flyway auto-migration, app settings, and logging levels.
- **Why**: Follows 12-factor configuration principles and ensures Hibernate does not alter the database schema directly, delegating all changes to Flyway.

### `backend/src/main/resources/db/migration/V1__init_schema.sql`
- **What was done**: Created initial PostgreSQL DDL migration:
  - `webhook_deliveries`: Tracks incoming delivery IDs, event types, payloads (JSONB), and timestamps.
  - `jobs`: Stores review queue jobs with status (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`), attempts, errors, and metadata.
  - Indexes: `idx_jobs_status_created_at` (for `SKIP LOCKED` queries), `idx_webhook_deliveries_received_at`, `idx_jobs_delivery_id`, and `idx_jobs_repo_pr_head`.
- **Why**: Enables immediate asynchronous webhook acknowledgment and safe, concurrent worker processing.

---

## 5. Domain Schema Migration & JPA Entities

### `backend/src/main/resources/db/migration/V2__add_domain_tables.sql`
- **What was done**: Added core domain tables:
  - `installations`: Tracks GitHub App installation IDs and associated account logins.
  - `repositories`: Stores repositories linked to installations, cached config (`config_json`), and active flag.
  - `reviews`: Stores review runs per PR commit (`PENDING`, `RUNNING`, `COMPLETED`, `FAILED`), execution duration, and summary.
  - `findings`: Stores AI review findings per file/line, severity, category, confidence, suggestions, and feedback.
  - Indexes and constraints: Foreign key cascades, unique constraints (`uq_reviews_repo_pr_commit`), and lookup indexes.
- **Why**: Provides the schema needed to persist GitHub installation state, repository settings, review executions, and inline comments.

### JPA Entities & Spring Data Repositories (`com.reviewbot.domain`)
- **What was done**:
  - Enums: `ReviewStatus`, `FindingSeverity`, `FindingCategory`, `FeedbackType`, `JobStatus`.
  - Entities: `Installation`, `RepositoryEntity`, `Review`, `Finding`, `WebhookDelivery`, `Job`.
  - Repositories: `InstallationRepository`, `RepositoryEntityRepository`, `ReviewRepository`, `FindingRepository`, `WebhookDeliveryRepository`, and `JobRepository` (with `claimNextPendingJob()` using `SKIP LOCKED`).
- **Why**: Maps the database tables to Java domain models with type-safe relationships and ready-to-use persistence operations.

---

## 6. Webhook Ingestion & Signature Verification

### Webhook Signature Verification (`WebhookSignatureVerifier.java`)
- **What was done**: Implemented HMAC SHA-256 validation comparing computed hash with `X-Hub-Signature-256` using constant-time comparison (`MessageDigest.isEqual`).
- **Why**: Prevents spoofed webhook requests and timing attack vulnerabilities.

### Webhook Service & Controller (`WebhookController.java`, `WebhookService.java`)
- **What was done**:
  - Endpoint `POST /webhooks/github` accepting raw payload and GitHub headers.
  - Delivery deduplication via `WebhookDeliveryRepository.existsById()`.
  - Event filtering: acknowledges `ping`, processes `pull_request` (`opened`, `synchronize`, `reopened`), and ignores non-relevant actions.
  - Job creation: extracts PR metadata and stores a `PENDING` job in the `jobs` table, returning `200 OK` in milliseconds.
- **Why**: Serves as the high-throughput entry door, guaranteeing fast webhook acknowledgment without blocking on review processing.

### Webhook Unit & Slice Tests
- **What was done**: Created `WebhookSignatureVerifierTest`, `WebhookControllerTest` (MockMvc), and `WebhookServiceTest`.
- **Why**: Proves that valid signatures pass, invalid signatures fail (401), duplicate deliveries are ignored, and pull request jobs are enqueued correctly.

---

## 7. Asynchronous Job Queue & Worker (Phase 2)

### Scheduling Migration (`V3__add_job_run_after.sql`) & Entity Updates
- **What was done**: Added `run_after` column (`TIMESTAMPTZ`) and composite index `idx_jobs_status_run_after_created_at` to `jobs`. Updated `Job` entity and `JobRepository` queries (`claimNextPendingJob`, `reclaimStaleJobs`, `failTimedOutJobs`).
- **Why**: Supports delayed retry execution with exponential backoff and worker crash recovery.

### Queue Service & Worker (`JobQueueService.java`, `JobWorker.java`, `SchedulingConfig.java`)
- **What was done**:
  - Enabled Spring `@Scheduled` in isolated `SchedulingConfig` (configurable via `app.queue.enabled`).
  - `JobQueueService`: Handles short, atomic transactions to claim jobs with `SELECT ... FOR UPDATE SKIP LOCKED`, mark completion, schedule exponential backoff retries (10s, 30s, 90s), and reclaim timed-out `PROCESSING` jobs.
  - `JobWorker`: Polls the queue at `app.queue.poll-interval-ms`, executes claimed jobs outside the DB transaction via `ReviewPipeline`, and triggers periodic stale job recovery.
- **Why**: Safely processes jobs concurrently without holding database locks during slow external HTTP/LLM calls, and handles transient failures gracefully.

### Pipeline Interface & Stub (`ReviewPipeline.java`, `StubReviewPipeline.java`)
- **What was done**: Created `ReviewPipeline` interface and a placeholder `StubReviewPipeline` implementation.
- **Why**: Decouples the job worker from review logic so the queue works end-to-end before GitHub and LLM modules are built.

### Queue Unit Tests (`JobQueueServiceTest.java`, `JobWorkerTest.java`)
- **What was done**: Added tests covering job claiming, completion, exponential backoff timing, max-attempt failure, stale job recovery, and worker fault isolation.
- **Why**: Verifies queue reliability and ensures one failing job does not crash the background worker loop.

---

## 8. GitHub App Authentication & Integration Gateway (Phase 3)

### GitHub App Configuration (`GitHubProperties.java`)
- **What was done**: Bound `app.github.*` properties (`appId`, `privateKeyPath`, `privateKey`, `apiUrl`, `webhookSecret`).
- **Why**: Centralizes GitHub App credentials with support for both file-based keys (`.pem`) and raw environment variables.

### App JWT Signer (`GitHubJwtProvider.java`)
- **What was done**: Implemented RSA private key loading supporting both standard PKCS#8 (`BEGIN PRIVATE KEY`) and GitHub's default PKCS#1 (`BEGIN RSA PRIVATE KEY`). Signs RS256 JWTs valid for 9 minutes with a 60-second backdate for clock drift.
- **Why**: Required by GitHub API to authenticate as an App before requesting installation tokens.

### Installation Token Caching (`GitHubInstallationTokenService.java`)
- **What was done**: Implemented exchange of App JWT for short-lived installation access tokens via `POST /app/installations/{id}/access_tokens`. Tokens are cached in-memory and proactively refreshed 5 minutes before expiration.
- **Why**: Avoids hitting GitHub API rate limits on token generation while keeping requests authenticated.

### GitHub Integration Gateway (`GitHubGateway.java`, `DefaultGitHubGateway.java`)
- **What was done**:
  - `fetchDiff`: Retrieves unified diff plain text via `Accept: application/vnd.github.v3.diff`.
  - `fetchPullRequestDetails`: Retrieves PR metadata (title, headSha, baseSha, draft flag).
  - `fetchRepositoryConfig`: Reads `.reviewbot.yml` (or `.github/.reviewbot.yml`) from target commit ref with 404 fallback.
  - `postReview`: Submits complete PR reviews (summary body + inline comments) in a single atomic GitHub API call.
- **Why**: Provides a single clean gateway interface abstracting GitHub REST API details away from the review pipeline.

### Unit Tests (`GitHubJwtProviderTest.java`, `GitHubInstallationTokenServiceTest.java`, `DefaultGitHubGatewayTest.java`)
- **What was done**: Added tests for RS256 key parsing, cryptographic signature validation, token cache/refresh logic, and mock REST API interaction using `MockRestServiceServer`.
- **Why**: Guarantees GitHub authentication and gateway operations work reliably without hitting live GitHub APIs during builds.

---

## 9. Diff Processing Engine (Phase 4)

### Unified Git Diff Parser (`DiffParser.java`, `model/*`)
- **What was done**: Parsed unified git diff strings into structured models (`ParsedDiff`, `FileDiff`, `DiffHunk`, `DiffLine`, `ChangeType`). Calculated 1-based diff positions matching GitHub's inline comment specifications and built bidirectional line-to-position mappings.
- **Why**: GitHub review comments require precise diff positions within hunks; the bot must know whether a line was touched in the PR to avoid commenting on unchanged code.

### Ignore Filter Engine (`DiffFileFilter.java`)
- **What was done**: Filtered out noise files using default globs (lockfiles, minified assets, binaries, build outputs) and repo-configured ignore patterns using Spring's `AntPathMatcher`.
- **Why**: Prevents wasting LLM tokens and generating useless comments on lockfiles, generated code, or binary files.

### Diff Chunker (`DiffChunker.java`, `DiffChunk.java`)
- **What was done**: Split large pull request diffs into manageable chunks under a maximum character/token budget, prioritizing core source code first, tests second, and documentation/configs third.
- **Why**: Ensures large PRs fit within LLM context windows without token overflow or quality degradation.

### Unit Tests (`DiffParserTest.java`, `DiffFileFilterTest.java`, `DiffChunkerTest.java`)
- **What was done**: Added tests validating multi-hunk diff position calculations, new file creations, line modification flags, pattern filtering, and file prioritization/chunking.
- **Why**: Ensures the most algorithmic and nuanced part of the system is robustly verified before integration.

---

## 10. AI Analysis & Finding Validation Engine (Phase 5)

### Prompt Generation & Analysis Models (`PromptBuilder.java`, `analysis/model/*`)
- **What was done**: Created `PromptBuilder` for system prompts and user prompts that inject diff chunks, PR metadata, and repository configuration, strictly enforcing a structured JSON output schema.
- **Why**: Ensures the LLM generates actionable, parseable findings with severity, category, line numbers, evidence snippets, and suggestions.

### Provider-Agnostic LLM Client (`AnalysisProvider.java`, `GeminiAnalysisProvider.java`)
- **What was done**: Defined the `AnalysisProvider` abstraction and implemented `GeminiAnalysisProvider` using Google Gemini's REST API (`generateContent`) with `response_mime_type: application/json` and safe offline fallback when no API key is set.
- **Why**: Allows swapping AI providers (Gemini, OpenAI, Anthropic, or local LLMs) without modifying the pipeline.

### 5-Stage Finding Validation Engine (`FindingValidator.java`, `validation/model/*`)
- **What was done**: Implemented a 5-step filter on all raw findings:
  1. **Confidence Threshold**: Discards any finding below the configured threshold (default 0.65).
  2. **Hallucination Detection**: Discards findings for files not present in the PR diff.
  3. **Diff Position Lookup**: Checks if the line is in touched diff hunks (`canPostInline = true`); routes out-of-hunk findings to summary.
  4. **Deduplication**: Drops duplicate findings using a content/location fingerprint.
  5. **Ranking & Capping**: Sorts inline findings by severity (CRITICAL > HIGH > MEDIUM > LOW > INFO) and confidence, capping at `max_comments` and moving overflow to the summary.
- **Why**: Prevents posting noisy comments, hallucinated line numbers, or comments that GitHub's review API would reject.

### Unit Tests (`PromptBuilderTest.java`, `GeminiAnalysisProviderTest.java`, `FindingValidatorTest.java`)
- **What was done**: Added tests verifying prompt construction, mock Gemini API parsing, confidence filtering, hallucination rejection, diff position resolution, deduplication, and severity capping.
- **Why**: Confirms the AI analysis and validation logic is thoroughly tested and reliable before connecting to live PRs.

---

## 11. End-to-End Review Pipeline & Review Publishing (Phase 6)

### Review Publisher (`ReviewPublisher.java`)
- **What was done**: Formatted GitHub reviews bundling PR overview, finding statistics, general out-of-diff observations, and inline comments with severity badges and ````suggestion```` markdown blocks.
- **Why**: Submits all findings in a single atomic GitHub Review API call, providing a clean developer experience with only one notification per review.

### Pipeline Orchestrator (`DefaultReviewPipeline.java`)
- **What was done**: Replaced `StubReviewPipeline` with the complete review lifecycle:
  1. Resolves `RepositoryEntity` and marks `Review` as `RUNNING`.
  2. Fetches raw PR diff and `.reviewbot.yml` configuration via `GitHubGateway`.
  3. Parses diff into hunks and line-to-position mappings (`DiffParser`).
  4. Applies ignore filters to drop lockfiles, minified files, and binary assets (`DiffFileFilter`).
  5. Chunks remaining diff files prioritizing core source code (`DiffChunker`).
  6. Submits chunks to `AnalysisProvider` (`GeminiAnalysisProvider`).
  7. Sanitizes findings with `FindingValidator` (hallucination drops, confidence threshold, diff position assignment, dedupe, severity capping).
  8. Posts atomic review (summary + all inline comments) to GitHub via `ReviewPublisher`.
  9. Persists final `Review` entity (`status = COMPLETED`, duration, summary) and all `Finding` records into PostgreSQL.
- **Why**: Connects all decoupled architectural components into a resilient, production-grade automated review engine.

### Webhook Service Auto-Registration
- **What was done**: Updated `WebhookService` to automatically upsert `Installation` and `RepositoryEntity` records upon incoming PR webhook deliveries.
- **Why**: Guarantees database relational integrity (`Installations` -> `Repositories` -> `Reviews` -> `Findings`) on every PR event.

### Unit & Integration Tests (`ReviewPublisherTest.java`, `DefaultReviewPipelineTest.java`)
- **What was done**: Added tests validating review summary generation, inline comment suggestion formatting, and full pipeline flow from job claim to database persistence.
- **Why**: Confirms end-to-end execution behaves correctly across all components.

---

## 12. Local Environment & Runtime Compatibility Fixes

### JDK 24 / Lombok Compatibility
- **Issue**: Running under Oracle JDK 24 caused `maven-compiler-plugin` to crash with `java.lang.ExceptionInInitializerError: com.sun.tools.javac.code.TypeTag :: UNKNOWN`.
- **Resolution**: Upgraded Lombok to `1.18.38` in `backend/pom.xml` across dependencies and annotation processor paths, and configured testCompile annotation processor override.

### Spring Dependency Injection & Multi-Constructor Disambiguation
- **Issue**: `BeanCreationException` on `geminiAnalysisProvider`: `No default constructor found` because classes had overloaded constructors for testing without explicit `@Autowired` annotations.
- **Resolution**: Added `@Autowired` to the Spring-managed constructors in `GeminiAnalysisProvider`, `DefaultGitHubGateway`, and `GitHubInstallationTokenService`.

### PostgreSQL Port Mapping & Environment Config
- **Issue**: Port 5432 is occupied by local Windows PostgreSQL service.
- **Resolution**: Docker mapped PostgreSQL to host port `5433` (`5433:5432`), database `reviewbot_db`. Implemented `DotenvEnvironmentPostProcessor` with `META-INF/spring.factories` to seamlessly load `.env` parameters into Spring Boot without manual export.

### GitHub API URI Path Segment Encoding & Model Configuration
- **Issue**: `DefaultGitHubGateway` passed `repoFullName` (`owner/repo`) as a single URI template parameter `{repo}`, causing Spring's `RestClient` to URL-encode `/` into `%2F`, which returned `404 Not Found` from GitHub API. Additionally, `gemini-1.5-pro` is deprecated in `v1beta`.
- **Resolution**: Updated `DefaultGitHubGateway` to separate `repoFullName` into `{owner}` and `{repo}` path parameters. Updated `ANALYSIS_PROVIDER_MODEL` to `gemini-2.5-flash`. Verified end-to-end against live PR on `manikandanmp27/dbms_lab`.


