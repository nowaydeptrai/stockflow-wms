> Approved scope (2026-12-12): [Local/Demo acceptance](../release/LOCAL_DEMO_ACCEPTANCE_REGISTER.md) is separate from [deferred production qualification](../release/PRODUCTION_READINESS_BACKLOG.md). Follow the [attended procedure](ATTENDED_DEMO_RUNBOOK.md). Fresh backup/monitor/watchdog verification passes; historical failures remain recorded. Archive retention now defaults to `preserve`, including legacy configurations; bounded archive deletion needs a separate explicit policy. Installed jobs are best effort, not unattended or availability guarantees. The owner is the designated attended operator and acknowledged the runbook; ordinary Edge acceptance remains pending. Earlier production-only gates and dates below are historical.

# Monitoring and incident response

The three owned demo jobs now run genuinely windowlessly through existing
`pythonw.exe` and a wrapper that forces `CREATE_NO_WINDOW` for child processes.
Schedules, security, logs and synchronous exit 0/2 reporting are retained. All
three actual scheduler runs passed with no new visible terminals observed; see
[windowless execution and verification](WINDOWLESS_DEMO_JOBS.md). D09 remains
paused; this operational fix changes no acceptance decision or credential.

Scope: Phase13.8 local production-style observability, using existing Spring Boot
Actuator/Micrometer, Nginx, Docker and Python. No exporter dependency, hosted
monitoring account, Prometheus/Grafana instance, socket sidecar or paid service is
required. No optional monitor is started automatically. This is not public
deployment acceptance, a paging service, a capacity benchmark or an SLA.

The Phase13.6 recovery verdict remains **CONDITIONAL PASS**. Phase13.7 release
remains blocked by **7 Critical and154 High package/image occurrences across69
distinct CVEs**, pending applicability/remediation review. Its detailed raw and
sanitized scanner evidence is retained for Phase13.9 without modification. Original
unavailable historical secret-scan findings remain unresolved. See the implementation
report and [CI/CD guide](../guides/CI_CD_GUIDE.md); monitoring does not waive those gates.

## Enablement and trust boundaries

Use the dedicated production configuration, never the owner's root/development
environment or persistent volume. Build the current backend under a new reviewed
tag, then set `PROD_BACKEND_IMAGE` and its inspected `PROD_BACKEND_EXPECTED_ID` in
that production configuration. Historical accepted image defaults remain in the
example to preserve prior deployments; those old images do not contain Phase13.8
classes/configuration. Do not retag or overwrite accepted images. The frontend and
migrator images can be reused: Nginx configuration is already a read-only production
mount, and schema/Flyway content is unchanged. Recreate only affected production
services after reviewing release/security/recovery blockers. The local verifier
builds only one new backend image, under a distinct candidate tag.

Production management HTTP binds **127.0.0.1:9090 inside the backend container**.
It is not published to the host, proxy or peer container network. Only GET health
and metrics routes are permitted on that listener; the separate security chain
also refuses non-loopback callers. The reverse proxy blocks `/actuator` even for
authenticated administrators. Environment/configuration, logger mutation, heap
and thread dumps are unexposed/denied. JMX endpoint exposure is disabled. Application
authentication, same-origin/CSRF/cookies and business RBAC remain unchanged.

The host-side monitor requires an authorized Docker operator, a broad existing
privilege that can also inspect container secrets. Loopback access is not a
separate fine-grained remote monitoring identity. Do not give Docker access to an
untrusted observer. There is no management password/token to put in environment
variables, command arguments or frontend assets, and no public metrics listener.

## Health and metrics

Get the exact backend ID through the guarded production command:

```text
python deployment/stack.py --env-file <production-env-file> ps -q backend
docker exec <backend-id> wget -q -O - http://127.0.0.1:9090/actuator/health/readiness
docker exec <backend-id> wget -q -O - http://127.0.0.1:9090/actuator/health/liveness
docker exec <backend-id> wget -q -O - http://127.0.0.1:9090/actuator/metrics/http.server.requests
docker exec <backend-id> wget -q -O - http://127.0.0.1:9090/actuator/metrics/hikaricp.connections.active
```

Root health returns status and possibly the fixed group names; details/components
are hidden. Readiness includes application readiness plus PostgreSQL DB health:
an unavailable database returns503. Liveness includes only application liveness,
so DB failure does not trigger a restart cascade. The production Docker healthcheck
uses readiness; the explicit development profile retains its8080 health probe.
An unhealthy Docker status alone does **not** restart a running container under
`unless-stopped`. Investigate dependency failures instead of repeatedly restarting.

Micrometer supplies HTTP COUNT/TOTAL_TIME/MAX, outcomes/statuses, JVM memory/GC/
threads, process/system CPU and Hikari active/max/pending connections. Timers/gauges
may appear only after their first activity. The monitor excludes self-traffic on
`/actuator` from HTTP request timers, uses interval deltas for mean latency and
server-error rate, and resets its rate baseline after JVM restart or counter reset.
It does not claim a p95/p99 distribution: histograms are disabled to limit memory.
URI values use framework route templates with a hard100-value timer-tag cap;
additional URI series are dropped, not requests. No user/warehouse/account/financial
tags are added. Review that bound if the accepted API surface grows.

## Lightweight monitor and alerts

```text
python deployment/monitor.py --env-file <production-env-file>
python deployment/monitor.py --env-file <production-env-file> --thresholds <reviewed-thresholds.json> --watch
```

Default execution takes one read-only sample, emits allowlisted JSON, and exits0
when normal or2 on an alert/sample failure. No sender, webhook, email or external
service is contacted. An OS scheduler can interpret exit2 locally. The monitor
never changes service state, credentials, databases, volumes or logs.

Copy `deployment/monitoring.example.json` to a separate operator configuration.
Defaults are30 seconds between completed samples, two consecutive unhealthy
samples before a watch alert fires,85% of any container memory limit,1000MiB
aggregate memory,180% aggregate Docker CPU,80% Hikari utilization or any pending
connection,1000ms interval mean HTTP latency,5% server errors with at least20 new
requests, and2GiB minimum disk free. Docker CPU percentages sum across CPUs;100%
means one fully used logical CPU. These are initial small-host thresholds, not
capacity guarantees. Tune against measured normal behavior; interval5–3600s and
bounded finite positive threshold values are enforced.

Readiness/liveness, container and metric failures produce stable codes such as
`READINESS_DOWN`, `CONTAINER_UNHEALTHY`, `METRICS_UNAVAILABLE`, `DB_POOL_PRESSURE`,
`HTTP_ERRORS_HIGH`, `HTTP_LATENCY_HIGH` and `DISK_LOW`. A stopped DB also marks the
Docker-volume disk sample unavailable; the host disk reading remains available.
Consecutive unhealthy samples apply to overall alert state, not per-alert identities.
No rate alert is calculated from the first sample or a reset baseline. Below the
minimum request count, latency/error rate alerts are intentionally suppressed.

Host free space and the PostgreSQL volume filesystem are sampled; the smaller
observed free value is used. This does not prove Docker Desktop virtual-disk quota,
thin-provisioned host capacity or every remote filesystem's available space.
Monitor those host-specific boundaries separately. Limit scheduled monitor runtime
with the OS scheduler and prohibit overlapping jobs. Sampling includes Docker CLI
startup and short loopback requests; actual cadence is sample duration plus interval.

`--watch` retains only one prior sample and a failure count in memory, with no
internal files. Avoid redirecting it into an unbounded file. If persistence is
needed, use an existing bounded OS log sink/rotation policy and review its free
storage. No schedule, OS logging policy or permanent background process was installed
by verification. Prometheus/Grafana remain absent and disabled by default.

## Privacy, correlation and log retention

The proxy generates a fresh32-hex `X-Request-ID`, replaces all client-supplied IDs,
passes it upstream and returns it on HTTPS responses, including errors. Backend
request completion and static frontend access records carry that ID. Direct
authorized internal backend requests get a fresh ID unless a valid32-hex ID is
supplied; correlation is diagnostic metadata, never an authentication credential.
Malformed/direct injected IDs are rejected by format and replaced. Proxy-owned
requests cannot choose their correlation value.

Backend console JSON includes time, fixed service/event, level/logger class,
correlation, bounded method/category, status and elapsed milliseconds. Only the
exception **class** may be included. Arbitrary message text, formatted arguments,
unknown MDC, stack traces, SQL, header/cookie/body/query values, usernames, IPs,
personal names and monetary values are never serialized by the production encoder.
Development logging is unchanged. Do not override the production logging config,
enable SQL/bind/Tomcat request dumps or add dynamic logger names containing data.

Proxy/frontend access JSON contains generated correlation, fixed/allowlisted method,
status, time, timings and response byte count. It omits paths, query strings, IPs,
referrers, user agents, cookies, authorization and payloads. Arbitrary HTTP methods
map to OTHER. Nginx free-text error logs are sent to `/dev/null` because they can
include raw request lines. Use structured upstream status/timing, backend events,
health and private reproduction for diagnosis. Startup configuration failures may
still use Nginx's own bounded startup stderr; never put secret values in configuration.

PostgreSQL statement/error-statement and parameter logging are disabled, verbosity
is terse, and only fatal server messages remain. This prevents nonfatal business
constraint errors from exposing record values. Migration/bootstrap logs remain
operator-private with the existing credential-safe orchestration. Immutable business
posting/audit evidence remains in the database; access logs are not its replacement.

All five production Compose services use Docker `json-file`,5MiB per file and three
files: nominally75MiB total, plus final-record/driver metadata overhead. Retention is
by size/count, not a promise of days or incident durability. No application files or
Docker volumes receive a second unbounded log copy. Real rotation was exercised at
smaller verification-only limits without changing the5MiB/three-file production
policy. Do not manually edit Docker-managed log files, prune owner resources or
clear accepted evidence to free space. Large build caches, private test evidence,
backups and database growth have separate retention requirements.

## Incident diagnosis

1. Record UTC incident time, affected production project/image and a response
   `X-Request-ID`. Record status/latency and safe codes, never bearer tokens,
   cookies, request bodies or financial/customer records.
2. Inspect exact project service state with `stack.py ... ps`, take a monitor sample
   and compare readiness/liveness. No metrics through ingress is expected.503
   readiness with200 liveness points to dependency/readiness failure; both down
   suggests an application/process issue. Review Hikari pending/active/max, CPU,
   memory and disk alerts before restarting anything.
3. Read bounded recent logs through `stack.py ... logs --since 10m --tail 200 backend
   proxy frontend`. Filter parsed JSON by exact request ID. A proxy error without
   a backend completion suggests routing/availability failure. A backend4xx is
   generally auth/permission/validation;5xx plus pool/readiness failures suggests
   a DB or application problem. Logger and exception class provide safe subsystem
   clues; free-text exception details are deliberately unavailable.
4. For DB failure, inspect that production PostgreSQL health/network/volume and
   approved file-secret availability. Use existing secure DB-client procedures;
   never print passwords, environment dumps or substitute `PGPASSWORD` into shell
   commands. Do not reset/truncate a database to recover availability. Restore
   connectivity/credentials through the accepted controlled procedure and observe
   readiness plus a representative authorized read recovering without duplicate writes.
5. For memory/CPU/disk pressure, stop nonessential synthetic verification traffic,
   preserve bounded evidence and inspect resource limits/free space. Escalate to
   the operator before any cleanup outside uniquely owned disposable resources.
   There is no automatic global prune, accepted-artifact deletion or paid capacity
   upgrade. Avoid enabling verbose production logs under pressure.
6. Reproduce code faults on fresh synthetic infrastructure using the exact candidate
   image and source. Do not remove the production encoder to expose real inputs.
   Record safe status/class/ID evidence and verify normal/auth-failure/error behavior
   after a fix. For suspected compromise, use the existing secret/session rotation
   controls and reconcile post-backup revocations.
7. For data/host loss, use [the disaster recovery runbook](DISASTER_RECOVERY_RUNBOOK.md),
   including isolated restore, reconciliation and manual cutover. Its encryption,
   offline-copy and replacement-host gates remain unresolved. Keep Phase13.7 scan
   evidence for Phase13.9; do not waive vulnerability gates to restore a green status.

## Evidence and limits

Focused tests and measurements are recorded in the implementation report and
ignored `backend/logs/phase138/`. Accepted Phase13.0–13.7 architectural, TLS, business
and scan evidence is reused where unchanged. Only the observability backend is
rebuilt; frontend/migrator/accepted artifacts and the owner database are preserved.
Small single-host samples show observed overhead, not a causal load benchmark or
production SLA. Docker working set differs from raw cgroup memory, CPU samples are
noisy, and the host monitor's Python CPU/RSS exclude child Docker CLI/daemon overhead.

Reference behavior: [Spring Boot logging](https://docs.spring.io/spring-boot/4.0/reference/features/logging.html),
[Actuator health](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html)
and [Micrometer metrics](https://docs.spring.io/spring-boot/reference/actuator/metrics.html).
Phase13.8 stops before Phase13.9; no publication or public deployment is implied.
