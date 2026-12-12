> Release workflow authorization update ? 2026-12-12 (Asia/Saigon): the owner approved the verified windowless fix and authorized candidate preparation, README rewrite, final checks, release commits, normal Git push and exact-commit hosted CI verification. Publication is authorized only if existing security/release gates permit it; otherwise a clearly labeled pre-release requires policy permission. Earlier statements below withholding commit/push authorization are historical and superseded within this scope. D09 remains OPEN, Task 13 remains NO-GO, and no further remediation, feature/infrastructure expansion, credential rotation or spending is authorized.

# Windowless StockFlow scheduled jobs

2026-12-12, Asia/Saigon. This change addresses visible terminal pop-ups only;
D09 remediation remains paused and scoped Task 13 acceptance is not changed.

## Cause and execution model

The three exact tasks under `\StockFlowTask13\` previously invoked console-mode
`python.exe` with `operations_jobs.py`. The jobs also invoke console programs,
including PowerShell for ACL checks/local event delivery, Docker CLI, whoami and
icacls. Suppressing only the parent window or minimizing it is insufficient.

The task now invokes the existing Python installation's **GUI-subsystem
`pythonw.exe`** directly with `deployment/windowless_jobs.py`. The wrapper applies
**CREATE_NO_WINDOW** to every subprocess call, including calls from imported
backup, crypto, monitor, preflight and secret-policy modules. Explicit new-console
or detached creation is refused. It never uses a minimized window, asynchronous
fire-and-forget launcher, new service/account or task-list Hidden setting.

The parent waits synchronously for the existing job implementation. PASS returns
exit **0**; ALERT/FAIL and launcher/configuration errors return **2**. Existing job
status/history, crypto validation, target/ACL/lineage guards, locks, retention and
local Windows events are unchanged. Missing pythonw stdout/stderr are handled
without creating a console. Unexpected launcher failures add a sanitized ignored
failure record with no exception text/secret values; Task Scheduler's nonzero
result remains authoritative.

## Scope and preserved settings

- Only `Demo Backup`, `Demo Monitor` and `Demo Watchdog` were updated in place.
- Daily 03:00 backup, five-minute monitor and fifteen-minute watchdog schedules,
  trigger boundaries, Interactive/Limited current-user principal, working
  directory, existing private configuration, settings and exact SDDL are retained.
- No task was disabled or recreated under a different identity. No unrelated task,
  Docker service, StockFlow service, credential, CA or D09 state was modified.
- Registration may serialize the existing security descriptor explicitly into
  task XML; actual owner/group/DACL is compared separately and must remain exact.
- No passwords, keys or private configuration values are placed in task arguments.
  The arguments retain only the existing protected configuration reference.

## Installation and inspection

From the repository root:

```powershell
.\deployment\demo-jobs.ps1 -Mode Inspect
.\deployment\demo-jobs.ps1 -Mode Silence
```

Inspect reports `Windowless=True`. Silence is an idempotent, exact-owned-task
action migration: it validates all three legacy/windowless executable/argument
pairs, user/SID, Limited/Interactive principal and working directory before writing.
It changes only the action executable/entry point, preserves the private config,
and refuses ambiguous/unrelated definitions. If registration changes non-action
settings/security, it restores the original definition and reports failure.
Normal new installations also use pythonw after verifying GUI PE subsystem 2.
Existing install proof/freshness and task-name collision guards are retained.

Do not substitute `-WindowStyle Minimized`, `Hidden` task metadata, `cmd start`,
an unobserved detached child or a credential-bearing task action. Do not silently
disable tasks on failure: report the blocker and obtain owner approval before any
temporary disable. Preserve Docker and StockFlow services.

## Actual verification

The three updated tasks were invoked through Task Scheduler and each returned
**0**, with a fresh LastRunTime and completion checked (not a stale success code).
An EVENT_OBJECT_SHOW hook plus 30ms visible-window polling observed their runs
for **60.535 seconds**: **zero new visible terminal windows**, from a baseline of
zero visible terminals. No UI input was used. Independent GUI-parent and direct
console Python/CMD/PowerShell descendant probes all returned console HWND **0**.
A real pythonw configuration-error probe returned **2** with no visible window.
This is bounded observed verification, not a claim about arbitrary future GUI
programs or unrelated Windows tasks.

Eight offline regression tests cover no-console flags, conflicting flag refusal,
idempotence, non-Windows behavior, absent/preserved streams, job-status exit codes
and redacted failure handling. CI requires this suite in addition to existing
operations/CA tests; omission is guarded. Scheduling/security snapshots and live
verification evidence remain private under ignored
`backend/logs/windowless-jobs-20261212/`.

The normal host/logon/Docker availability limitations still apply. Windowless
execution adds no unattended-production guarantee, remote paging or availability
SLA. No commit/push, infrastructure expansion, paid tool or additional spending.
