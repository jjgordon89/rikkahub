# RikkaHub Agent Development Rules

These rules are MANDATORY. They supplement CLAUDE.md and take precedence over default behavior.

## Rule tiers
- **[CORE] Core Protocol** — the vendor-portable substrate: context loading, L1/L2 state maintenance, capture approval,
  canonical ownership, context recovery, security, and git-safe operation. Always on; removing these breaks Salvor.
- **[STRICT] Optional Strict Engineering Defaults** — build counters (§0.1, §3), whole-file-read limits (§4.1),
  impact-analysis-before-every-edit (§4.3), env-var conventions (§4.4, §6.2), container permission gates (§5.1),
  branch-deletion hygiene (§6.11), pre-merge brain reconcile (§0.6, §10.2). Status: **DISABLED — [STRICT] items
  inactive until the team opts in.** §6.1, §6.4 and §6.10 stay in force. No mirror-parity paths are configured.
- **[EXPERIMENTAL] Beta features** — agentic provisional capture and the archive (§10.5–§10.6), **default OFF**.

---

## 0. CRITICAL: Task Termination Protocol [CORE; items 1 & 6 STRICT]
Before declaring any task "Complete" or "Done," verify and execute this checklist. **No task is complete until spokes
are synced and L1/L2 caches are updated.**

1. **[STRICT — disabled] Version Check:** versioning is owned by `app/build.gradle.kts`; Salvor imposes no counters.
2. **L1 Sync (`.salvor/active_state.md`):** Dense technical shorthand. Keep under 50 lines.
3. **L2 Sync (`.salvor/active_state_verbose.md`):** Offload full reasoning, logs, and nuance here.
4. **Spoke Sync:** Update the changed component's spoke `CLAUDE.md`. Update `.salvor/DOMAIN_REF.md` if domain logic
   changed; `.salvor/INFRA.md` if infra changed. Do NOT edit root CLAUDE.md for component-specific changes.
5. *(Production/Mirror parity: omitted — no paired paths configured.)*
6. **[STRICT — disabled] Brain Reconcile (feature branches):** §10.2 ceremony before a merge.

## 1. Context Recovery Procedure [CORE]
If asked for "context recovery" — or you find yourself in a logic loop, repeating already-falsified reasoning:
1. **Stop** all code generation.
2. **Re-read** `.salvor/active_state_verbose.md` from the beginning.
3. **Compare** current logic against "Learned Failures" in `.salvor/DOMAIN_REF.md` and L1/L2.
4. **Summarize** the source of the confusion before proceeding.

## 2. Continued Learning Protocol [CORE] — capture class: Decision / Domain Learning
Every domain discovery, hypothesis falsification, validation, vendor/model verdict, or parameter learning is a
**mandatory save checkpoint**.

**Trigger:** any of — hypothesis tested with evidence (accepted OR falsified); multi-dataset matrix / bakeoff result;
vendor / dependency probe with a verdict; new technique validated; Learned Failure (`LF:<slug>`) registered or updated;
a **deliberate design decision or load-bearing invariant**; or a taxonomy clarification that will outlive the refactor.

**Mandatory prompt:** at the trigger moment, pause and ask verbatim — the phrasing that matches the kind:

> "Save this as a domain learning? (yes/no)"  — an empirical **finding**
>
> "Record this as a design decision? (yes/no)"  — a **design decision / invariant**

Non-negotiable. Do not infer the answer, do not batch multiple discoveries into one prompt, do not defer.

**On `yes` — execute the full stack update:**
1. **Dedupe by subject first:** search the matching index (and `DOMAIN_REF.md`) by **Subject tags** before creating
   anything. If an overlapping artifact with the same claim exists, surface it and ask whether to augment it.
2. **Dated artifact with ID + structured header:** a **finding** in
   `.salvor/domain-learnings/YYYY-MM-DD-[CATEGORY]-[OUTCOME].md` (ID `DL:<kebab-slug>`, or `LF:<kebab-slug>`;
   hypothesis, evidence, verdict, cross-links), **or** a **design decision** in `.salvor/decisions/YYYY-MM-DD-[slug].md`
   (ID `DEC:<kebab-slug>`; Context, Decision, Rationale, **Invariant**, **Coupling/blast-radius**, Alternatives).
   Every artifact opens with the header — ID / Subject / Claim / Evidence date / Status (§10.1).
3. **TOC update:** add a row to the matching index README.
4. **DOMAIN_REF.md:** reflect the new authoritative state. DOMAIN_REF is current truth; the artifact is the frozen
   audit trail.
5. **Stack evaluation — update if affected:** `CLAUDE.md` hub (only if project-wide context shifts); spoke
   `CLAUDE.md`; L1; L2; per-user auto-memory (if enabled — see §8).
6. **Confirmation report:** list which files were touched.

**On `no`:** acknowledge and continue. Do not silently save a partial version.

**Rationale:** analytical context is lost to chat rotation, compaction, and tool drift. Salvor may update concise
operational state as work progresses. It must ask before promoting a decision, domain learning, learned failure, or
deferred finding into the repository's durable shared engineering record.

## 3. Version Increment Rules [STRICT — disabled]
Versioning is owned by `app/build.gradle.kts` (`versionName`, `versionCode`). There is no `VERSION.md`, no
per-component counters and no derived constants. If the team opts in, define the counters here first.

## 4. Search & Tools [STRICT / enhanced]
1. **[STRICT — disabled] Search-Before-Read:** do not read any file >100 lines without first locating line ranges.
2. **[enhanced mode — inactive] Priority:** Serena symbolic tools first. In Core mode `grep`/`glob` are primary.
3. **[STRICT, enhanced mode — inactive] Impact before edits:** GitNexus impact analysis. In Core mode, state that
   impact analysis is unavailable rather than pretending it ran.
4. **[STRICT — disabled] App Name:** never hardcode the project name.

## 5. Infrastructure & Safety
1. **[STRICT — disabled] Docker / containers:** explicit permission for `build`, `up/down`, or `restart`.
2. **[CORE] Production endpoints / external APIs:** explicit permission required for any call that mutates external
   state, costs money, or touches shared infrastructure.

## 6. Coding required practices [STRICT — disabled, except §6.1, §6.4, §6.10 which are Core-grade]
1. **[CORE]** Read root `CLAUDE.md`, the relevant spoke `CLAUDE.md`(s), and referenced L1/L2 state before coding.
2. Do NOT hardcode values that change often — versions, run modes, endpoints. Wire them to variables.
3. *(Live ↔ Mirror parity: omitted — no paired paths configured.)*
4. **[CORE] Full code-path traversal.** When you change one area, follow every related code path and update it (a new
   setting must reach UI, import/export, audit output and every read site). If uncertain, STOP AND ASK.
5. **Smoke-test before declaring a numerically-sensitive fix done**, or state why it can't be smoke-tested.
6. **Verify long-running processes are alive before trusting output.**
7. **Identifier hygiene at external API boundaries.** Pass the domain-correct identifier (slug ≠ id ≠ external-id).
8. **Cache key invariants.** A cache key includes EVERY input that changes the output.
9. **The Learned Failure is the atomic unit of work.** Upgrading a fix updates every site listed under its
   `LF:<slug>` entry together.
10. **[CORE] Production-affecting code requires explicit operator ack before deploy.** Any path touching money,
    user data, external mutations, or shared infra — operator sees the diff first.
11. **Delete merged branches in the same step as the merge.**

## 7. Out-of-scope finding capture [CORE] — capture class: Deferred Finding
When work surfaces a bug, risk, or tech debt **not directly related to the current task**, prompt before doing
anything else with it. Never silently ignore it, never silently log it.

**Mandatory prompt:**

> "Log this to .salvor/DEFERRED_TODOS.md? (yes/no)"

Bundle findings that emerge together into one prompt. **On `yes`:**
1. Read `.salvor/DEFERRED_TODOS.md` first and **deduplicate by subject**.
2. If new, append `### deferred:<kebab-slug> — <short title>` (never a sequential number) with **Subject**, **Where**,
   **What**, **Severity** (Low / Medium / High — impact if left ~6 months) and **Suggested fix**.
3. Do not derail the current task — capture and continue.

When fixed: delete its entry and reference the ID in the fixing commit (`closes deferred:<slug>`).

## 8. Memory layers & canonical ownership [CORE]
- **Shared and Git-tracked does not mean co-canonical. Every durable fact has one canonical owner.** Other shared files
  contain concise routing, summaries, or links to that owner.
- **Per-user, optional, NOT shared (Claude Code only):** auto-memory under `~/.claude/`. Never put shared truth there.
- **ONE-OWNER RULE:**

  | Durable fact | Canonical owner |
  |--------------|-----------------|
  | Concise current state | `.salvor/active_state.md` |
  | Curated recovery history | `.salvor/active_state_verbose.md` |
  | Current domain facts + terminology | `.salvor/DOMAIN_REF.md` |
  | Design rationale | decision artifact (`.salvor/decisions/`); existing ADRs stay in `docs/adr/` |
  | Tool security model | `docs/security-model.md` |
  | Validated empirical discovery | domain-learning artifact (`.salvor/domain-learnings/`) |
  | Incident / failed-approach evidence | postmortem artifact (`.salvor/postmortems/`) |
  | Deferred findings | `.salvor/DEFERRED_TODOS.md` |
  | App version | `app/build.gradle.kts` |
  | Vendor context routing | thin vendor adapter (`AGENTS.md`, `GEMINI.md`) |

- **Serena memory and GitNexus context (if ever enabled) are NOT co-canonical:** derived retrieval aids only.
- **Vendor adapters are NOT co-canonical:** thin routing only.
- **Component spokes link to the owner rather than duplicate.**

## 9. Security & Git-safe operation [CORE]
1. **NEVER persist** to any memory/knowledge file: API keys, passwords, tokens, private keys, cookies, `.env` or
   `local.properties` contents, credential-bearing URLs, user PII, production datasets, unredacted logs, dependency
   dumps, large build output, or hidden model reasoning. **Redact before writing.**
2. `.gitignore` does not remove committed data. If credentials were committed: revoke them AND remediate history.
3. **Git-safe operation:** never blanket-stage, never commit without explicit approval, never silently overwrite files
   or another tool's managed sections. Stage explicit path lists; show `git diff --cached` for requested commits.

## 10. Distributed Brain: IDs, Reconcile & Audit [CORE; §10.2 trigger 1 STRICT]
The brain travels through Git. This section keeps it single-truth with no central ID authority.

### 10.1 Knowledge IDs [CORE]
- Every durable artifact has a **self-allocating slug ID** — `<CLASS>:<kebab-slug>`: `LF:`, `DL:`, `DEC:`, `PM:`,
  `deferred:`. **Never a sequential number.**
- Every artifact opens with the **structured header**: **ID** · **Subject** (tags) · **Claim** (one-line invariant) ·
  **Evidence date** · **Status** (`live` | `superseded-by: <id>`).
- IDs are immutable once merged to the integration branch. A slug collision at reconcile time is a probable duplicate.
  Superseded artifacts keep their ID; never delete an ID from a registry.

### 10.2 Brain Reconcile (merge/pull ceremony)
**Triggers:**
1. **[STRICT — disabled] Pre-merge:** reconcile a feature branch against its target before the PR or merge.
2. **[CORE] Post-pull:** at session start, if incoming commits touched `.salvor/`, the version source or `RULES.md`,
   ask verbatim:
   > "Incoming brain changes detected — run brain reconcile? (yes/no)"

**Procedure:** three-way diff over the brain surfaces → semantic comparison (§10.4) → per-surface resolution. Every
merge/augment/supersede of durable knowledge is operator-gated, verbatim:
> "Merge these two <class> artifacts into one? (yes/no)"

| Surface | Resolution rule |
|---------|-----------------|
| Artifacts (DL / DEC / PM / LF) | Winner absorbs loser with provenance; loser becomes a `superseded-by:` stub. |
| `.salvor/DOMAIN_REF.md` | One `Status: live` entry per contradiction; loser marked superseded with date + why. |
| L1 | NEVER textually merged — re-synthesize from both sides' L2 + artifacts (≤50 lines). |
| L2 | Union, chronological order, collapse duplicates. |
| Index READMEs + `DEFERRED_TODOS.md` | Union rows, re-sort, dedupe. |
| `RULES.md` | Conflicting edits to Salvor-managed sections are ALWAYS operator-decided. |
| `.serena/memories/` | Re-derive from canonical artifacts. |
| Spoke `CLAUDE.md` | Update knowledge references to reconciled IDs. |

End with a confirmation report of every touched file.

### 10.3 Brain Audit
- **Cadence:** `AUDIT_INTERVAL_DAYS = 3` (operator-tunable), tracked by `## Last Brain Audit:` in L1. At session start,
  if overdue, ask verbatim:
  > "Brain audit is due (last run N days ago) — run it now? (yes/no)"
- **Sweep:** §10.4 all-pairs; contradictions against DOMAIN_REF; missing headers; stale L1 lines; dangling links;
  aging deferred findings; L1 ≤50 lines and L2 rotation.
- Findings use the §10.2 operator gates. Update the L1 audit line and land the run as an ordinary commit (with
  approval, §9.3).

### 10.4 Semantic comparison (never filename-only)
1. **Pair by Subject:** compare artifacts sharing ≥1 Subject tag.
2. **Compare Claims** (read both in full):
   - same claim → **duplicate** — merge (keep richer body, union evidence, one live ID)
   - compatible, different facets → **overlapping** — augment the canonical one
   - incompatible → **contradictory** — operator decides (show both evidence dates, newest presumed); one stays `live`
   - one retests/upgrades the other → **supersedes** (§6.9 atomicity)
3. No pair → **distinct**.

### 10.5 [EXPERIMENTAL] Agentic provisional capture — default OFF
**Config: `AGENT_CAPTURE = off`** (`off` | `provisional`). When `off`, ALL durable capture is user-gated per §2/§7.

When the operator sets `provisional`:
- **Trust tier.** Agent-created artifacts carry `Contributed-by: agent — <vendor/model>, <date>` and
  `Review: unreviewed`. Human-gated captures carry `Contributed-by: operator-approved`.
- **Per-class policy.** Allowed: Deferred Findings, Domain Learnings, Learned Failures (Claim and evidence
  mandatory). Design Decisions: proposals only (`Review: proposed`). RULES changes: never agentic.
- **Consumption rule.** `Review: unreviewed` is hypothesis, not invariant: cite provenance, never let it relax a rule
  or override ratified knowledge.
- **L1 marking.** Shorthand from unreviewed knowledge carries `(prov)`.
- **Commit trailer.** `Salvor-Contribution: agent`; it must agree with the header.
- **Ratification.** The Brain Audit presents each unreviewed/proposed artifact individually:
  > "Ratify this agent contribution? (yes / no / archive)"
  `yes` → `Review: ratified`; `no` → redirect stub stays, content moves to archive; `archive` → moved untouched.

### 10.6 [EXPERIMENTAL] Archive — `.salvor/archive/`
- **Layout:** mirrors the live folders. Archived artifacts keep ID and content; live registry keeps a
  `Status: archived` pointer.
- **Aging:** `ARCHIVE_AFTER_DAYS = 90`. The audit asks:
  > "Archive N stale unreviewed contributions? (yes/no)"
  Ratified knowledge never ages out.
- **Load rule:** never read `.salvor/archive/` unless explicitly instructed.
- **Un-archive:** late ratification moves the artifact back.
- Offloading is out of core scope; Salvor installs no hooks.
