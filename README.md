# code-review-bot
AI-powered GitHub App that automatically reviews pull requests, posting a summary and inline comments on bugs, security issues, and code quality, with severity labels and per-repo configuration. Built with Spring Boot, PostgreSQL, and React.

AI Code Review Bot:
An AI-powered GitHub App that reviews pull requests automatically. When a PR is opened or updated, the bot analyzes the diff and posts a concise summary along with inline comments on potential bugs, security vulnerabilities, and readability issues, each tagged with a severity level.

Features
Automatic review on PR open and new commits
PR summary describing what changed
Inline comments mapped to exact diff lines
Severity labels: bug, security, style, suggestion
Per-repository configuration via .reviewbot.yml
Ignore rules for lockfiles, generated files, and oversized diffs
Dashboard with review history and feedback insights
How it works
GitHub sends a webhook when a pull request is opened or updated
The backend verifies the signature and queues a review job
The diff is fetched, filtered, and analyzed
Findings are validated against the diff and posted back as a PR review
Results are stored for the dashboard and feedback tracking
Tech stack

Spring Boot, PostgreSQL, React, GitHub Apps API, Webhooks
