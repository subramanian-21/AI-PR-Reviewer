# AI PR Reviewer

Pull request reviews that understand your **design docs**. The app writes an architecture doc set for each repo,
has a team admin review and commit it, keeps it in sync with the code, and then reviews PRs against it,
including cross-repo API contracts inside a workspace.

## Concepts

| Level | What it is |
|---|---|
| Platform | An SCM + OAuth app (GitHub today), configured by the system admin in **Admin** |
| Team | Created automatically on first sign-in. Roles: ADMIN / MEMBER (a team admin is admin in every workspace; a team keeps at least one admin) |
| Workspace | A set of interconnected repos inside a team. Roles: ADMIN / MEMBER |
| Repo | A GitHub repo with its docs on a configurable branch + folder (default `docs/design/` on the default branch) |

### Doc set (lives in your repo, not in this app)

```
docs/design/
  ARCHITECTURE.md        overview: modules, layers, provides/consumes, rules, ignore globs
  CODE_STRUCTURE.md      packages, layers, conventions
  designs/<module>.md    design per module
  specs/<module>.md      functional spec per module
```

Every file starts with `ai-review` YAML front matter (`type`, `title`, `covers`, `related`, `provides`, `consumes`,
`rules`, `ignore`, `last_synced_sha`, `version`). Facts (modules, endpoints, consumed APIs) come from a JavaParser scan; the AI writes only the prose, rules and open questions.
Text between `<!-- ai-review:locked -->` and `<!-- /ai-review:locked -->` is never rewritten by the AI.

### Flows

1. **Generate**: any member generates a draft (job). Code is downloaded as a zipball and processed **in memory only**.
2. **Draft**: edit directly, ask the AI for changes (shown as a diff to accept), answer open questions, regenerate a doc, compare/roll back revisions, comment.
3. **Admin review**: submit → admin approves (commit or PR to the doc branch, orphan branch created if needed), requests changes or rejects. An admin may approve their own draft.
4. **Sync**: per repo, `last_synced_sha..HEAD`. No architecture change → only the SHA moves. Architecture change (endpoints, consumed APIs, uncovered code, build files) → AI drafts updates for only the affected docs; admins review them.
5. **Review**: *Quick* (no docs, language-level) or *Full* (needs ARCHITECTURE + CODE_STRUCTURE; outdated docs allowed with a warning, or *Sync & review*). Reads only the diff, the changed files, matching docs, up to 5 context requests and sibling repos' provides/consumes. Passes: per-file → architecture/spec → verify. Findings need verified evidence and must pass the confidence threshold.
6. **Publish**: pick findings → inline comments + summary on the PR under your own account.

Postgres stores only metadata (doc index cards), drafts until committed, reviews and findings. Tokens are AES-GCM encrypted.

## Run locally

Requirements: Java 17, Maven, Docker (for Postgres), and the `claude` CLI (local LLM provider).

1. Create a GitHub OAuth app with callback `http://localhost:8080/login/oauth2/code/1` (platform id 1 is seeded from the env vars below).
2. Copy `.env.example` to `.env` and fill in `APP_CRYPTO_KEY` (`openssl rand -base64 32`), `BOOTSTRAP_ADMIN_LOGIN`, `BOOTSTRAP_GITHUB_CLIENT_ID/SECRET`.
3. Start Postgres and the app:

```bash
docker compose up -d postgres
```

```bash
set -a && source .env && set +a && mvn spring-boot:run
```

Open http://localhost:8080 and sign in with GitHub.

### LLM providers

| `LLM_PROVIDER` | Used for | How |
|---|---|---|
| `claude-cli` (default) | local development | runs `claude -p` with `--output-format json` in an empty temp dir; `CLAUDE_MODEL` (default `sonnet`) |
| `ollama` | deployed (`prod` profile) | Spring AI Ollama chat model; `OLLAMA_MODEL` (default `qwen2.5-coder:7b`) |

## Deploy (Ollama)

```bash
docker compose --profile prod up -d --build
```

Then pull the model once: `docker compose exec ollama ollama pull qwen2.5-coder:7b`. Set the OAuth callback to your public URL `/login/oauth2/code/1`.

## Layout

```
common/   enums (SMALLINT codes), errors, crypto, audit, notifications, async jobs, utils
domain/   JPA entities + repositories (no relationships; plain FK ids)
security/ OAuth2 login with DB-backed client registrations, access guard
platform/ admin platform config      team/ workspace/   membership, invites, repos
scm/      GitHub REST client (git data API, zipball, reviews)
llm/      gateway (claude CLI / Ollama), JSON output + retry, prompts
doc/      scanner, front matter, generator, drafts, validator, publisher
sync/     architecture change detection + doc sync
review/   review engine, risk, redaction, cross-repo contracts, finding validation
web/      REST controllers;  static/ vanilla JS dashboard
```

## Not done yet

- No tests (planned next).
- GitLab is not implemented (the platform type is configurable).
- The validator does not yet check `provides` against the code.
