# 🤖 AI Code Review Bot

[![Java](https://img.shields.io/badge/Java-21%20%7C%2024-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.5-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue.svg)](https://www.postgresql.org/)
[![Google Gemini](https://img.shields.io/badge/AI-Google%20Gemini%202.5-8E75C2.svg)](https://ai.google.dev/)
[![Flyway](https://img.shields.io/badge/Flyway-Migrations-red.svg)](https://flywaydb.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED.svg)](https://www.docker.com/)

An autonomous, enterprise-grade GitHub App that automatically reviews Pull Requests in real-time. The bot ingests PR events via webhooks, parses and chunks code diffs, evaluates security vulnerabilities and bugs using Google Gemini LLMs, validates findings with a 5-stage filter, and publishes atomic reviews containing high-level summaries and actionable inline comments directly to GitHub.

---

## 📑 Table of Contents

- [Key Features](#-key-features)
- [Architecture & Workflow](#-architecture--workflow)
- [Tech Stack](#-tech-stack)
- [Repository Structure](#-repository-structure)
- [Prerequisites](#-prerequisites)
- [Environment Setup (`.env`)](#-environment-setup-env)
- [Running Locally](#-running-locally)
- [Testing End-to-End](#-testing-end-to-end)
- [Per-Repository Configuration (`.reviewbot.yml`)](#-per-repository-configuration-reviewbotyml)
- [Database Schema & Migrations](#-database-schema--migrations)

---

## ✨ Key Features

- **Automated First-Pass Reviews**: Triggers instantly on `pull_request.opened` and `pull_request.synchronize` events.
- **Atomic Review Publishing**: Submits an overarching PR summary and all inline findings in a single atomic GitHub Review API call, preventing notification spam.
- **One-Click Fixes**: Generates native GitHub ````suggestion```` markdown blocks allowing developers to commit recommended fixes directly from GitHub's UI.
- **Intelligent Diff Filtering & Chunking**: Automatically ignores lockfiles (`package-lock.json`, `pom.xml`, `yarn.lock`), build artifacts, minified assets, and images to conserve LLM context and eliminate noise.
- **5-Stage Finding Validation Engine**:
  1. *Confidence Thresholding*: Discards low-confidence LLM hallucinations.
  2. *Hallucination Detection*: Rejects findings on files or lines not present in the diff.
  3. *Diff-Position Mapping*: Maps file line numbers to exact GitHub diff hunk offsets.
  4. *Deduplication*: Strips repeated findings across overlapping chunks.
  5. *Severity Ranking & Capping*: Enforces a configurable comment budget, prioritizing `CRITICAL` and `HIGH` findings.
- **Resilient DB-Backed Job Queue**: Uses PostgreSQL `FOR UPDATE SKIP LOCKED` for concurrent, horizontally scalable job consumption with exponential retry backoff and stale-worker recovery.
- **Self-Hosted Data Ownership**: All webhook deliveries, review metadata, and historical findings are stored in your own PostgreSQL database for compliance and team quality metrics.

---

## 🏛 Architecture & Workflow

```mermaid
flowchart TD
    GH[GitHub PR Event] -->|Webhook| SM[Smee.io Webhook Proxy]
    SM -->|POST /webhooks/github| WC[WebhookController]
    WC -->|HMAC SHA-256 Verify| WS[WebhookService]
    WS -->|Store Delivery & Enqueue Job| DB[(PostgreSQL 16)]
    
    subgraph Background Processing
        JW[JobWorker Poller] -->|FOR UPDATE SKIP LOCKED| DB
        JW -->|Execute Review| RP[DefaultReviewPipeline]
        
        RP -->|Fetch PR Diff & Config| GHAPI[GitHub REST API]
        RP -->|Parse & Clean| DP[DiffParser & DiffFileFilter]
        RP -->|Split into Chunks| DC[DiffChunker]
        RP -->|LLM Code Analysis| GEM[Google Gemini 2.5]
        RP -->|Sanitize & Map Offsets| FV[5-Stage FindingValidator]
        RP -->|Submit Atomic Review| PUB[ReviewPublisher]
        PUB -->|Post Comments & Suggestions| GHAPI
        RP -->|Persist Review & Findings| DB
    end
```

---

## 🛠 Tech Stack

| Component | Technology | Description |
|---|---|---|
| **Runtime & Framework** | Java 21 / 24, Spring Boot 3.3.5 | Modern backend with virtual-thread capability and WebClient/RestClient. |
| **Database & ORM** | PostgreSQL 16, Spring Data JPA, Hibernate | Relational persistence with JSONB and transaction safety. |
| **Database Migrations** | Flyway 10.x | Version-controlled schema migrations (`V1` to `V3`). |
| **AI / LLM Engine** | Google Gemini API (`gemini-2.5-flash` / `pro`) | Fast, high-context code reasoning and structured JSON output. |
| **GitHub Integration** | GitHub REST API, RS256 JWT, Smee.io | Custom GitHub App authentication (PKCS#1 / PKCS#8 auto-conversion). |
| **Containerization** | Docker, Docker Compose | Isolated, reproducible PostgreSQL database environment. |

---

## 📂 Repository Structure

```text
code-review-bot/
├── .env.example                               # Environment variable template
├── docker-compose.yml                         # PostgreSQL 16 container definition
├── github-app-private-key.pem                 # GitHub App RS256 private key (git-ignored)
├── user.md                                    # Architectural decision and implementation log
└── backend/
    ├── pom.xml                                # Maven build specification (Java 21/24, Spring Boot 3.3.5)
    └── src/
        ├── main/
        │   ├── java/com/reviewbot/
        │   │   ├── ReviewBotApplication.java  # Spring Boot entry point
        │   │   ├── analysis/                  # LLM integration (GeminiAnalysisProvider, PromptBuilder)
        │   │   ├── config/                    # DotenvEnvironmentPostProcessor, Jackson config
        │   │   ├── diff/                      # DiffParser, DiffChunker, DiffFileFilter
        │   │   ├── domain/                    # Entities (Job, Review, Finding, Installation, Repo)
        │   │   ├── github/                    # JWT generator, Installation token cache, Gateway
        │   │   ├── pipeline/                  # DefaultReviewPipeline orchestrator
        │   │   ├── publish/                   # ReviewPublisher (Markdown & suggestion builder)
        │   │   ├── queue/                     # JobQueueService, JobWorker (SKIP LOCKED poller)
        │   │   ├── validation/                # 5-Stage FindingValidator
        │   │   └── webhook/                   # Controller, HMAC signature verifier, DTOs
        │   └── resources/
        │       ├── application.yml            # Application configuration
        │       ├── META-INF/spring.factories  # Dotenv auto-configuration binding
        │       └── db/migration/              # Flyway migrations (V1, V2, V3)
        └── test/                              # Comprehensive unit and integration test suite
```

---

## 📋 Prerequisites

Before running the application, ensure the following are installed:
- **Java Development Kit (JDK)**: Java 21 or Java 24
- **Apache Maven**: Version 3.9+
- **Docker & Docker Compose**: Docker Desktop running on host
- **Node.js & npm**: For running `smee-client`
- **Google Gemini API Key**: From [Google AI Studio](https://aistudio.google.com/)
- **GitHub App**: Created in your GitHub account with:
  - Permissions: **Pull requests** (`Read & Write`), **Contents** (`Read-only`), **Metadata** (`Read-only`)
  - Events: Subscribed to **Pull request** events
  - Private Key: Generated and saved as `github-app-private-key.pem`

---

## ⚙️ Environment Setup (`.env`)

Copy `.env.example` to `.env` in the root directory:

```bash
cp .env.example .env
```

Configure your credentials:

```dotenv
# Server Configuration
SERVER_PORT=8080

# PostgreSQL Database Configuration
POSTGRES_DB=reviewbot_db
POSTGRES_USER=postgres
POSTGRES_PASSWORD=postgres
POSTGRES_PORT=5433
POSTGRES_HOST=localhost
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5433/reviewbot_db
SPRING_DATASOURCE_USERNAME=postgres
SPRING_DATASOURCE_PASSWORD=postgres

# GitHub App Credentials
GITHUB_APP_ID=your_github_app_id
GITHUB_WEBHOOK_SECRET=your_webhook_secret
GITHUB_APP_PRIVATE_KEY_PATH=./github-app-private-key.pem

# AI Analysis Provider
ANALYSIS_PROVIDER=gemini
ANALYSIS_PROVIDER_API_KEY=your_gemini_api_key
ANALYSIS_PROVIDER_MODEL=gemini-2.5-flash
ANALYSIS_REQUEST_TIMEOUT_MS=30000

# Queue & Review Parameters
QUEUE_POLL_INTERVAL_MS=2000
QUEUE_MAX_ATTEMPTS=3
QUEUE_LOCK_TIMEOUT_SECONDS=300
REVIEW_MAX_COMMENTS=10
```

---

## 🚀 Running Locally

### Step 1: Start PostgreSQL via Docker
```powershell
docker compose up -d
```
*PostgreSQL will start on port `5433` (mapped from `5432` to avoid local port conflicts).*

### Step 2: Start Smee Webhook Proxy
```powershell
npx -y smee-client -u https://smee.io/<YOUR_SMEE_CHANNEL> -t http://localhost:8080/webhooks/github
```

### Step 3: Start Spring Boot Backend
```powershell
mvn spring-boot:run -f backend/pom.xml -DskipTests
```

---

## 🧪 Testing End-to-End

1. Install your GitHub App onto a test repository.
2. In your GitHub App settings, set the **Webhook URL** to your Smee channel URL (e.g., `https://smee.io/ReA0sRE62Z9lf7AU`).
3. Create a branch and open a Pull Request with modified code in that repository.
4. Watch the pipeline execute:
   - Smee logs: `POST http://localhost:8080/webhooks/github - 200`
   - Spring Boot logs:
     ```text
     Claimed review job [id=...] for repository <owner>/<repo>, PR #...
     Starting review pipeline for job=..., pr=#...
     Submitting review to <owner>/<repo> #... (inlineComments=4, summaryComments=0)
     Review completed successfully for job=..., url=https://github.com/...#pullrequestreview-...
     ```
5. Check your GitHub PR page to view the automated review, breakdown summary, and inline suggestions!

---

## 🔧 Per-Repository Configuration (`.reviewbot.yml`)

Repositories can customize the bot's behavior by placing a `.reviewbot.yml` file in the root directory or inside `.github/`:

```yaml
version: "1"

# Severity levels to report: CRITICAL, HIGH, MEDIUM, LOW, INFO
min_severity: "MEDIUM"

# Confidence threshold to post comments (0.0 to 1.0)
confidence_threshold: 0.70

# Maximum number of inline comments posted per review
max_comments: 8

# File exclusion patterns (glob)
ignore:
  - "dist/**"
  - "generated/**"
  - "**/*.min.js"
  - "docs/**"

# Custom prompt instructions for this repository
rules:
  - "Always verify that database transactions are explicitly annotated with @Transactional"
  - "Ensure all REST endpoint parameters have validation annotations (@Valid, @NotNull)"
```

---

## 🗄 Database Schema & Migrations

Database migrations are managed via **Flyway**:

- **`V1__init_schema.sql`**:
  - `webhook_deliveries`: Deduplication log storing raw payloads and delivery IDs.
  - `jobs`: Background queue table supporting `SELECT FOR UPDATE SKIP LOCKED` concurrency.
- **`V2__add_domain_tables.sql`**:
  - `installations`: Registered GitHub App installations.
  - `repositories`: Monitored repositories and active flags.
  - `reviews`: Execution state, duration, commit SHA, and summary text.
  - `findings`: Individual findings categorized by severity, line number, diff position, and suggestion.
- **`V3__add_job_run_after.sql`**:
  - Adds exponential backoff scheduling column `run_after` and composite queue indices.

---

## 📄 License

This project is licensed under the MIT License - see the LICENSE file for details.
