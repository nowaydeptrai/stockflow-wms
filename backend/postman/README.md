# StockFlow Task 3 Postman suite

## Task 7 purchasing collection

Import `StockFlow-Task7.postman_collection.json` and `StockFlow-Task7-Local.postman_environment.json`. For development verification, run Session setup, Persistent-safe reads and rejections, then Session cleanup. Set `product_id` to an existing product for the availability query and enter local administrator credentials without exporting or sharing them.

For the complete isolated workflow, point `base_url` and `isolated_base_url` at a verified disposable backend on a separate address and set `allow_isolated_mutations` to `true`. Supply eligible warehouse, supplier, batch-tracked product, its base unit and an owned location. Run Session setup, Isolated purchasing workflow, then Session cleanup. The collection saves generated IDs locally, compares original and replayed results, and revokes only its current verification session. [Task 7 route and evidence summary](../docs/TASK7_FINAL_ACCEPTANCE_REPORT.md)

Use this suite against the local persistent development database. It exercises all six authentication and all fourteen administration routes. Live permission replacement is a denial check against the protected ADMIN role. Successful policy replacement and last-administrator mutations are covered in isolated PostgreSQL tests. [Scenarios and coverage](TEST_SCENARIOS.md)

## Import and run

1. Start the backend and confirm `GET http://127.0.0.1:8080/actuator/health` returns `UP`. For a database without an administrator, use the [first-administrator instructions](../docs/DEVELOPMENT_SETUP.md#first-administrator).
2. Import `StockFlow-Task3.postman_collection.json` and `StockFlow-Local.postman_environment.json`. Select the **StockFlow Local — Task 3** environment. Set local values for `admin_username`, `admin_password` and `test_warehouse_id`. Use an active, undeleted development warehouse. The collection restricts requests to an explicit HTTP loopback port.
3. Run the entire collection in order with **one iteration**. Use the desktop app or desktop agent. Keep the runtime environment changes locally so folder 12 can recover an interrupted run. The scripts generate a new verification username and password, discover role and permission IDs, and keep administrator credentials separate from the test-user token pair.
4. Expect five consecutive bad-password attempts for the disposable user. This scenario assumes the default five-failure threshold. Run sequentially and avoid concurrent login tests from the same source IP. If a run hits HTTP 429, wait at least a minute before retrying cleanup.
5. Run **12 — Verification Cleanup** by itself if the run stops early. Keep the same environment and run name. Cleanup searches for the exact disposable username or its renamed form, checks the account ID and absence of ADMIN, removes warehouse assignments, and deactivates the fixture. It logs out only the administrator families opened by the collection. Existing administrator sessions and audit history are preserved.

Keep credentials and mutated environment values local. Avoid syncing or exporting them to a shared workspace. Use a fresh environment per concurrent operator, and avoid saving token response bodies or request dumps. The committed environment has empty credentials and tokens.

## Development warehouse fixture

Use this only if the persistent development database has no active warehouse. From the repository root, create a uniquely tagged verification row and copy the returned ID into `test_warehouse_id`.

```powershell
$fixtureCode = 'SF-T3-QA-' + [guid]::NewGuid().ToString('N')
$fixtureId = docker compose exec -T postgres psql -U stockflow -d stockflow -qAt -v ON_ERROR_STOP=1 -c "INSERT INTO warehouses(code,name) VALUES ('$fixtureCode','Task 3 Postman verification') RETURNING id;"
if ($LASTEXITCODE -ne 0 -or $fixtureId -notmatch '^\d+$') { throw 'Could not provision the isolated warehouse fixture' }
$fixtureId
```

After folder 12 passes, retire that row by its exact generated code. Keep existing warehouses and audit records intact.

```powershell
if ($fixtureCode -notmatch '^SF-T3-QA-[a-f0-9]{32}$') { throw 'Expected generated fixture code' }
docker compose exec -T postgres psql -U stockflow -d stockflow -v ON_ERROR_STOP=1 -c "UPDATE warehouses SET status='INACTIVE' WHERE code='$fixtureCode';"
```

## Optional Newman execution

Newman runs this v2.1 collection with Node.js and npm. No runner dependency is added to the project. From `backend`, run this in Windows PowerShell. The ACL-restricted temporary environment lets the runner receive credentials without printing them or passing them on the command line. It is also the recovery state if the suite fails.

```powershell
$runnerDirectory = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ('StockFlow-Postman-' + [guid]::NewGuid().ToString('N')))
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls.exe $runnerDirectory.FullName /inheritance:r /grant:r "${identity}:(OI)(CI)F" | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Could not restrict the temporary environment directory' }
$runtimeEnvironment = Join-Path $runnerDirectory.FullName 'run.json'
$state = Get-Content -Raw .\postman\StockFlow-Local.postman_environment.json | ConvertFrom-Json
($state.values | Where-Object key -eq 'admin_username').value = Read-Host 'Local administrator username'
$secret = Read-Host 'Local administrator password' -AsSecureString
($state.values | Where-Object key -eq 'admin_password').value = [pscredential]::new('local', $secret).GetNetworkCredential().Password
($state.values | Where-Object key -eq 'test_warehouse_id').value = Read-Host 'Active development warehouse ID'
[IO.File]::WriteAllText($runtimeEnvironment, ($state | ConvertTo-Json -Depth 10), [Text.UTF8Encoding]::new($false))
Remove-Variable state,secret
npm.cmd exec --yes --package=newman@6.2.3 -- newman run .\postman\StockFlow-Task3.postman_collection.json -e $runtimeEnvironment --export-environment $runtimeEnvironment --bail
```

If the run fails after creating a fixture, run cleanup using the same temporary environment. If the process was killed before Newman exported its state, recover the generated fixture username from the administrator user list for that run and set `test_username` to the original `sf-t3-` name without the `-updated` suffix. Confirm the exact match before running cleanup.

```powershell
npm.cmd exec --yes --package=newman@6.2.3 -- newman run .\postman\StockFlow-Task3.postman_collection.json -e $runtimeEnvironment --folder '12 — Verification Cleanup' --export-environment $runtimeEnvironment --bail
```

Remove the credential-bearing temporary environment after the full run or recovery succeeds.

```powershell
Remove-Item -LiteralPath $runtimeEnvironment
Remove-Item -LiteralPath $runnerDirectory.FullName
```

[Newman documentation](https://learning.postman.com/docs/reference/newman-cli/command-line-integration-with-newman/)

## Task 8 acceptance collection

Import `StockFlow-Task8.postman_collection.json` and `StockFlow-Task8-Local.postman_environment.json`. The collection covers all 20 Task 8 routes and separates the persistent-safe probes from the isolated write folders.

- Run **Persistent-safe reads and rejections** against the loopback development server. Enter the administrator password as a local secret. The last probe verifies that logout revoked the same bearer and then clears the token. Use the Phase 89 PowerShell verifier for the authoritative persistent fingerprint comparison.
- Run **Isolated Sales journey** against a disposable backend on a different loopback port. Enter the warehouse, customer, product, unit and existing valued balance IDs for a compatible fixture. Set `isolated_base_url` and `allow_isolated_mutations=true`. The folder acquires its own session, generates operation keys, carries the original key into exact replay, and clears the redeemed selection credential.
- Run **Isolated cancellation and release examples** individually with a separate eligible unposted issue, unclaimed active reservation and unfulfilled order. Authenticate to that same disposable backend first and log out afterward. Supply their IDs and current versions. Leave secrets out of exported environments.

Phase 8.9 checked all route patterns and scripts statically, then executed the four anonymous persistent-safe GET definitions over loopback HTTP with Python. The full mutation journey uses isolated PostgreSQL integration tests. [Acceptance evidence](../docs/TASK8_FINAL_ACCEPTANCE_REPORT.md)

## Task 9 acceptance collection

Import `StockFlow-Task9.postman_collection.json` and `StockFlow-Task9-Local.postman_environment.json`. The collection has one example per Task 9 route. **Scoped read-only lists** uses `base_url` and an `access_token` issued by that backend.

For either journey, set `isolated_base_url` to a disposable backend on a different loopback port and set `allow_isolated_mutations=true`. Use two distinct administrators on that backend for `isolated_maker_token` and `isolated_checker_token`. Supply the active warehouse and owned location IDs, an eligible unbatched product and its base unit, and at least three units of available stock at the source. For a same-warehouse transfer, supply distinct source and destination locations. Run each journey in order. The collection runner repeats its posting request once using the original UUID and admitted version and compares the receipt.

Run **Isolated cancellation examples** individually with separate draft IDs and exact current versions. Keep the tokens in local secret variables and revoke the sessions against their issuing backends after verification. The exported environment has blank secrets.

From the repository root, run `node backend/scripts/verification/verify-task9-postman.cjs` for static validation. Append `--http` to execute six anonymous GET probes against persistent loopback port 8080 outside Postman. Use Phase 99 for authenticated persistent acceptance and Maven for isolated economic writes. [Final Task 9 acceptance evidence](../docs/TASK9_FINAL_ACCEPTANCE_REPORT.md)

## Task 10 stocktaking

Import the Task 10 collection and local environment. Run one iteration against the tested Phase 10.1 backend after confirming the missing-session sentinel is absent. Enter the administrator credentials locally and keep the environment private. The persistent-safe collection exercises all five routes by using rejected requests, then revokes the session and checks health. Successful count scenarios use isolated PostgreSQL fixtures. See the [stocktaking API](../docs/STOCKTAKING_API_DESIGN.md).

Phase 10.2 adds the six-request variance and correction folder. It uses authenticated missing-session probes and transient UUIDs. With a Phase 10.1 runtime, run only the original probe folder plus the separate login and cleanup requests.

Phase 10.3 adds the investigation and operational audit probe folder. It checks an absent count and the shape of an authorized audit page. Populated provenance, redaction, and warehouse isolation are verified in isolated PostgreSQL.

### Complete Task 10 acceptance run

Run the full Task 10 collection in one iteration with its local environment, covering all 13 routes, login and logout, three revoked-bearer checks, and final health. The Phase 104 verifier can launch the full Newman collection from its masked administrator prompt and then signs in separately for independent persistent checks. The runner keeps credentials and session tokens in memory. Set the Newman module parameter to an installed Newman package directory. Use the accepted loopback backend and confirm the missing-session sentinel is absent. Populated workflows and contention use the isolated Maven acceptance fixtures.

## Task 11 reporting

The Task 11 collection contains three authenticated Phase 111 read probes. Use a local token in the blank environment or let the persistent verifier pass its masked-prompt session to Newman in memory. The wider success and scope cases use isolated PostgreSQL. [Reporting API](../docs/REPORTING_API_DESIGN.md)

### Phase 112 order reporting

Run **Phase 112 order reporting probes** in the Task 11 collection. The two authenticated GETs verify report page shape and omission of default financial fields. The persistent verifier supplies the short-lived test bearer to Newman via stdin and revokes the session afterward. Keep saved bearer variables empty.

### Phase 113 operational reporting

Run **Phase 113 operational reporting probes** in the Task 11 collection. The three authenticated GETs exercise distribution, expiry with an explicit zero-day horizon, and blind count progress. They check the report page envelope and default omission of protected and financial fields.

### Phase 114 dashboard

Run **Phase 114 dashboard probe** in the Task 11 collection. It checks an authenticated dashboard request with a bounded historical window and verifies that current and movement value are absent without financial opt-in.

### Phase 115 CSV exports

Run **Phase 115 CSV export probes** in the Task 11 collection. The eight authenticated GET requests verify the CSV type, fixed attachment filenames, no-store policy and initial report column. The bounded movement probe uses an explicit historical date window. CSV export selectors exclude interactive paging parameters.

### Phase 116 security probes

Run **Phase 116 reporting security probes** in the Task 11 collection. The authenticated requests cover repeated warehouse selectors, blind stocktaking CSV headers, and default Dashboard omission of financial and correction fields. The isolated regression suite supplies the six-role, partial-grant and revocation coverage.
### Phase 117 reporting semantics

Run the Phase 117 reporting semantics probes on the tested artifact to check Purchasing and Sales page bounds, the bounded Dashboard trend window and safe CSV metadata. Performance measurements use the separate disposable PostgreSQL benchmark harness.
### Phase 118 complete Task 11 acceptance

Run the Task 11 collection across all seven folders. The release verifier supplies a masked administrator credential to the complete-suite runner, which uses its own session. It checks 24 requests and 24 assertions, revokes the session, and requires HTTP 401 before the verifier opens an independent session for its read-only artifact and fingerprint checks.
