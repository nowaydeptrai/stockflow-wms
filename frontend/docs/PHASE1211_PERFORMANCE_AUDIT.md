# Phase 12.11 performance audit

## Reproducible method

`frontend/scripts/measure-frontend.mjs before|after` builds no data and benchmarks the production `dist` through a temporary Vite preview at https://localhost:5177. It uses installed headless Edge, a fresh context/cache-disabled CDP session for each sample, 4× CPU throttling, 40 ms network latency, 1,250,000 bytes/s bandwidth and deterministic synthetic API replies delayed exactly 100 ms. Five cold samples each measure login heading or authorized dashboard KPI visibility. The same Node 24.14.0/toolchain and method are used before and after. These are frontend controlled-load measurements, not production or database benchmarks.

Raw samples, per-file bytes/gzip, resource timings and viewport screenshots are in ignored `backend/logs/phase1211/before-performance.json` and `after-performance.json`; comparison is `comparison.json`. All gzip figures in the table use Node `gzipSync()` consistently for both artifacts. Vite's console estimation is separately recorded by the production build and can differ slightly. Total gzip is the sum of independently compressed files, not an archive size.

## Build measurements

| Measure | Accepted baseline | Final Phase 12.11 |
| --- | ---: | ---: |
| Initial/largest JavaScript entry | 503,865 B | **365,537 B** |
| Entry gzip, consistent measurement | 147,441 B | **113,710 B** |
| Dashboard cold-route JavaScript loaded | 503,865 B | **396,359 B** across six scripts |
| Dashboard route JavaScript gzip | 147,441 B | **125,923 B** |
| Total JavaScript across all routes | 503,865 B | 530,162 B |
| Sum of all JavaScript gzip | 147,441 B | 174,778 B |
| Entire build, including CSS/HTML/public assets | 531,674 B | 561,564 B |
| Entire build, sum of per-file gzip | 155,479 B | 183,692 B |

The entry shrank **27.5% raw / 22.9% gzip**. The largest deferred feature chunk is Administration at 18,960 B / 5,880 B gzip; Sales is 16,308 B / 5,455 B gzip. Vite's final console reports an approximately 365.54 kB entry / 114.90 kB gzip with no 500 kB advisory. The warning threshold was not raised. Total output grew because of the new recovery/selector features, route boundaries and per-file compression overhead; there is no claim that the entire application became smaller.

## Runtime measurements

| Cold marker, five runs | Baseline median | Final median |
| --- | ---: | ---: |
| Login heading visible | 957.7 ms | 952.6 ms |
| Authorized dashboard KPI visible | 1,274.3 ms | 1,229.0 ms |

These small local differences (~0.5% and ~3.6%) do not establish a production latency improvement or SLA. The substantive measured improvement is the initial payload reduction. Initial splitting alone exposed a dashboard waterfall (~1,557 ms median); simply warming import URLs did not remove the first lazy-boundary delay. Requested-route code and authorized navigation intent now prepare public component constructors in parallel with session restoration. Each mounted route freezes its constructor selection so later warming cannot replace an active editor. Intermediate evidence is retained as `splitting-without-warming-performance.json`. The final benchmark uses the resulting code path and exact same conditions as baseline.

## Runtime and reporting controls

- Route-level code splitting covers all feature families. Public code warming performs no protected API or report prefetch. Login loads no operational feature code unless the user initially requested a protected deep link. Feature error boundaries require an explicit reload.
- Search waits 250 ms, uses bounded 20-row pages, cancels obsolete requests and shares only identical concurrent GETs per Session. Settled responses are removed; no business/report cache, new polling or full-dataset client load was introduced. Source-line selectors reuse the already-loaded bounded document detail.
- Reports keep server cursors, existing filter bounds, explicit financial/variance opt-ins and exact lossless quantities/amounts. CSV remains an independent backend snapshot with authenticated no-store transport and a bounded blob download.
- Authenticated disposable V42 evidence measured local Dashboard API wall time at **105 ms**. Matching JSON plus CSV wall times were quantity 73, valuation 53, movements 62, purchasing 69, sales 68, warehouses 60, batches 54 and stocktaking 70 ms. These include browser/loopback transport and are fixture measurements; they are not isolated database timings or before/after backend claims. Evidence: `backend/logs/task12-phase1211-reports.json` annotations.
- Task 11's broad-cohort dashboard latency remains a backend limitation. No SQL, indexes, reporting cache, materialized view, schema or deployment infrastructure was changed. Exact quantities, ledger value, commercial values and incompatible-unit boundaries are preserved.
- The production dependency inventory and npm audit were captured. The dependency audit reports zero known vulnerabilities. No package version, lockfile resolution or manual chunk-warning override was changed in this phase.

Production build, type checking, lint, 52 unit tests and the production Edge checks pass. Further performance conclusions require representative production-like datasets and agreed targets; those were not invented for this phase.

## Phase 12.12 superseding acceptance

This Phase 12.11 record remains historical. See [final acceptance](TASK12_FINAL_ACCEPTANCE_REPORT.md) for the current production candidate, newly executed frontend/live checks, final measurements, preservation and remaining launch gates. Phase 12.12 evidence uses a separate phase1212 namespace and does not replace these accepted artifacts.


Final Phase 12.12 candidate measurements: entry 365,537 B / 113,709 B gzip; all JS 530,373 B / 174,813 B gzip; whole dist 561,775 B / 183,727 B summed gzip. Five-run cold medians were 1,035.4 ms login and 1,343.6 ms dashboard under the same controlled method, slower than the earlier local samples. These are not new improvement/SLA claims. Real disposable dashboard 110 ms and paired projection JSON/CSV 55–84 ms are separate fixture API measurements. Raw timings and all file sizes are in backend/logs/phase1212/after-performance.json. See the final acceptance report for largest chunks, ranges and limitations.
