# Product Requirements Document: AI Code Review Bot

| | |
|---|---|
| **Status** | Draft v1.0 |
| **Author** | Maniboy |
| **Last updated** | 2026-11-07 |
| **Project type** | GitHub App (backend service + web dashboard) |

---

## 1. Overview

AI Code Review Bot is a GitHub App that automatically reviews pull requests. When a PR is opened or updated, the bot analyzes the diff and posts a summary plus inline review comments on potential bugs, security issues, and code quality problems, each tagged with a severity level.

The goal is to give developers fast, useful, low-noise feedback before a human reviewer ever looks at the PR.

## 2. Problem Statement

- Human code review is slow, and PRs often wait hours or days for first feedback.
- Reviewers spend time on routine issues (null checks, unused variables, missing validation) instead of design and logic.
- Small teams, student projects, and open-source repos often have no dedicated reviewer at all.
- Existing automated tools (linters, static analyzers) catch syntax and style issues but miss context-dependent problems.

## 3. Goals and Non-Goals

### Goals
1. Deliver a first-pass review within 2 minutes of a PR being opened or updated.
2. Post comments that are accurate, actionable, and correctly attached to the right diff lines.
3. Keep noise low: developers should find most comments worth reading.
4. Let each repository configure the bot's behavior.
5. Provide visibility into review history and comment quality.

### Non-Goals
- Replacing human reviewers or approving/merging PRs automatically.
- Running or executing the code under review.
- Acting as a full static analysis or SAST replacement.
- Supporting platforms other than GitHub in v1 (GitLab, Bitbucket).
- Auto-committing fixes to branches in v1.

## 4. Target Users

| Persona | Needs |
|---|---|
| **Student / hackathon team** | Quick feedback without a senior reviewer; learning from comments |
| **Small startup team** | Extra review coverage on busy PRs |
| **Open-source maintainer** | First-pass triage of incoming contributions |
| **Individual developer** | A second pair of eyes on personal projects |

## 5. User Stories

1. As a developer, I want a summary of my PR so reviewers quickly understand what changed.
2. As a developer, I want inline comments on risky lines so I can fix issues before human review.
3. As a repo owner, I want to install the bot on selected repositories only.
4. As a repo owner, I want to configure strictness, ignored paths, and focus areas in a config file.
5. As a developer, I want to react to a comment (helpful / not helpful) so the bot improves.
6. As a developer, I want to ask the bot to explain a specific comment.
7. As a repo owner, I want a dashboard showing review activity and comment quality over time.

## 6. Functional Requirements

### 6.1 Core (MVP)

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-1 | Receive GitHub webhooks for `pull_request` events (opened, synchronize, reopened) | P0 |
| FR-2 | Verify webhook signatures (HMAC SHA-256) and reject invalid requests | P0 |
| FR-3 | Authenticate as a GitHub App (JWT, then installation access token) | P0 |
| FR-4 | Fetch the PR diff and changed files via the GitHub API | P0 |
| FR-5 | Filter out ignored files (lockfiles, generated code, binaries, vendored directories) | P0 |
| FR-6 | Analyze changes and produce structured findings (file, line, severity, category, message, optional suggestion) | P0 |
| FR-7 | Map findings to correct diff positions and post them as a single PR review | P0 |
| FR-8 | Post a PR summary comment describing what changed and key risks | P0 |
| FR-9 | Process reviews asynchronously; respond to webhooks immediately | P0 |
| FR-10 | Handle large PRs by chunking by file and capping total input size | P0 |
| FR-11 | Persist installations, repositories, reviews, and findings | P0 |

### 6.2 Configuration

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-12 | Read per-repo config from `.reviewbot.yml` on the default branch | P1 |
| FR-13 | Config options: strictness level, ignored paths, enabled categories, max comments per PR, language focus | P1 |
| FR-14 | Fall back to sensible defaults when no config exists | P1 |

**Example config**

```yaml
strictness: balanced        # relaxed | balanced | strict
max_comments: 10
categories: [bug, security, performance, readability]
ignore:
  - "**/*.lock"
  - "dist/**"
  - "**/generated/**"
```

### 6.3 Interaction and Feedback

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-15 | Use GitHub "suggested change" blocks for fixes where applicable | P1 |
| FR-16 | Record thumbs up / thumbs down reactions on bot comments | P1 |
| FR-17 | Respond to `@reviewbot explain` replies on a comment thread | P2 |
| FR-18 | Use accumulated feedback to adjust confidence thresholds | P2 |

### 6.4 Dashboard

| ID | Requirement | Priority |
|----|-------------|----------|
| FR-19 | Sign in with GitHub and list installed repositories | P1 |
| FR-20 | Show review history per repo (PR, status, number of findings, time taken) | P1 |
| FR-21 | Show findings breakdown by category and severity | P1 |
| FR-22 | Show feedback stats (helpful vs. not helpful) | P2 |
| FR-23 | Edit repo settings from the UI | P2 |

## 7. Comment Quality Requirements

Quality matters more than volume. A noisy bot gets ignored.

- Every finding must reference code that actually exists in the diff (verified before posting).
- Each finding includes a severity (`critical`, `high`, `medium`, `low`) and a category (`bug`, `security`, `performance`, `readability`, `suggestion`).
- Findings below a confidence threshold are discarded.
- Duplicate or near-duplicate findings are merged.
- Maximum comments per PR is capped (default 10), prioritized by severity.
- Comments must be concise, explain why it matters, and suggest a fix when possible.

## 8. System Architecture

```
GitHub PR event
      |  (webhook)
      v
Spring Boot API --> verify signature --> enqueue review job
      |
      v
Review worker
  1. Fetch diff and file contents (GitHub API)
  2. Filter and chunk files
  3. Run analysis, get structured findings
  4. Validate findings against the diff
  5. Map to diff positions, dedupe, rank, cap
  6. Post review to GitHub
      |
      v
PostgreSQL (installations, repos, reviews, findings, feedback)
      |
      v
React dashboard (via REST API)
```

### Components

| Component | Responsibility |
|-----------|----------------|
| Webhook controller | Receive and validate events, enqueue jobs, return 200 quickly |
| GitHub client | App authentication, token refresh, diff fetching, review posting |
| Job queue | Reliable async processing with retries (DB-backed for MVP) |
| Analysis service | Prompt construction, chunking, structured output parsing |
| Validator | Verifies findings against the actual diff, maps line positions |
| Persistence layer | Stores reviews, findings, and feedback |
| Dashboard API and UI | Review history, stats, and settings |

### Tech Stack

| Layer | Choice |
|-------|--------|
| Backend | Java, Spring Boot |
| Database | PostgreSQL |
| Queue | DB-backed jobs (MVP), Redis or RabbitMQ later |
| Frontend | React |
| Analysis | LLM behind a provider-agnostic interface |
| Hosting | Any platform with a public HTTPS URL (Render, Railway, or VPS) |
| Local dev | ngrok or smee.io for webhook tunneling |

## 9. Data Model

**installations**
- `id`, `github_installation_id`, `account_login`, `created_at`

**repositories**
- `id`, `installation_id`, `full_name`, `config_json`, `active`

**reviews**
- `id`, `repository_id`, `pr_number`, `commit_sha`, `status` (queued, running, completed, failed), `summary`, `duration_ms`, `created_at`

**findings**
- `id`, `review_id`, `file_path`, `line`, `severity`, `category`, `message`, `suggestion`, `confidence`, `posted` (boolean), `feedback` (helpful, not_helpful, none)

## 10. Non-Functional Requirements

| Area | Requirement |
|------|-------------|
| **Performance** | First review posted within 2 minutes for PRs up to 500 changed lines |
| **Reliability** | Failed jobs retry with backoff; webhook handling is idempotent (duplicate deliveries do not cause duplicate reviews) |
| **Scalability** | Handle concurrent PRs across multiple repos without blocking webhook responses |
| **Security** | Verify all webhook signatures; store private keys and secrets in environment variables or a secrets manager; use least-privilege GitHub App permissions |
| **Privacy** | Do not retain source code beyond processing; store only findings metadata; never log full diffs |
| **Cost control** | Cap tokens per review, skip unchanged files on new commits, cache results by commit SHA |
| **Observability** | Structured logs, review duration and failure metrics, error alerts |

### GitHub App Permissions (least privilege)
- Pull requests: read and write
- Contents: read
- Metadata: read
- Issues: read and write (for summary comments)
- Subscribed events: `pull_request`, `pull_request_review_comment`, `issue_comment`

## 11. Success Metrics

| Metric | Target |
|--------|--------|
| Precision (comments judged useful) | 70% or higher on the evaluation set |
| Recall on planted bugs | 60% or higher |
| Noise rate | 5 or fewer comments per PR on average |
| Time to first review | Under 2 minutes (p95) |
| Webhook response time | Under 1 second |
| Helpful reaction ratio | 60% or higher of reacted comments |
| Review failure rate | Under 2% |

### Evaluation Plan
1. Build a benchmark of 20-30 PRs, including PRs with deliberately planted bugs and security flaws.
2. Manually label each bot comment as useful, neutral, or wrong.
3. Compute precision, recall, and comments per PR.
4. Re-run after every significant prompt or pipeline change to catch regressions.
5. Publish results in the README.

## 12. Risks and Mitigations

| Risk | Impact | Mitigation |
|------|--------|-----------|
| Hallucinated or incorrect findings | Loss of user trust | Require quoted code evidence; verify against the diff; confidence threshold |
| Noisy comments | Bot gets ignored | Comment cap, severity ranking, strictness setting, dedupe |
| Wrong line mapping | Comments land on wrong lines | Dedicated diff parser with unit tests; fall back to a summary comment when mapping fails |
| Very large PRs | Timeouts, high cost | Chunking, file prioritization, token caps, partial review with a notice |
| Rate limits (GitHub or analysis provider) | Delayed or failed reviews | Queue with backoff, per-installation throttling |
| Sensitive code exposure | Privacy and compliance concerns | Minimal retention, no diff logging, clear data-handling docs |
| Duplicate reviews from retried webhooks | Spam on PRs | Idempotency keys on delivery ID and commit SHA |

## 13. Milestones

| Week | Milestone | Deliverables |
|------|-----------|--------------|
| 1 | Foundation | Register GitHub App, webhook endpoint with signature verification, fetch PR diff, post a hardcoded comment |
| 2 | Core review | Analysis pipeline with structured output, summary plus inline comments, line mapping |
| 3 | Robustness | PostgreSQL storage, config file support, ignore rules, chunking, retries, error handling |
| 4 | Polish and launch | React dashboard, deployment, evaluation benchmark, README with demo GIF |

### Post-MVP Backlog
- Reply to comments (`@reviewbot explain`)
- Feedback-driven tuning
- Multi-language-specific rule packs
- Team-level analytics
- Slack or email notifications
- GitLab support

## 14. Open Questions

1. Should the bot post a single review or individual comments? (Current decision: single review for fewer notifications.)
2. How should the bot behave on draft PRs? (Proposed: skip by default, configurable.)
3. Should reviews re-run on every push or only on request after the first review? (Proposed: re-run on push, reviewing only new changes.)
4. What is the policy for forks and PRs from untrusted contributors?
5. Hosted service for others, or self-hosted tool only?

## 15. Appendix

### Finding Schema (internal)

```json
{
  "file": "src/main/java/UserService.java",
  "line": 42,
  "severity": "high",
  "category": "bug",
  "confidence": 0.86,
  "evidence": "user.getProfile().getName()",
  "message": "getProfile() can return null here, which will throw a NullPointerException.",
  "suggestion": "Add a null check before accessing the profile."
}
```

### Glossary
- **Diff position:** the line offset within a unified diff hunk, required by GitHub's review API (different from the file line number).
- **Installation:** an instance of the GitHub App installed on a user or organization account.
- **Idempotency:** processing the same event more than once produces the same result as processing it once.
