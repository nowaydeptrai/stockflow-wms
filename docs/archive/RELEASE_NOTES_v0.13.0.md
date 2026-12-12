# Draft release notes - v0.13.0

Prepared 2026-12-10 (Asia/Saigon). **Local infrastructure candidate only; release
BLOCKED and unpublished.** No commit/tag/push, image publication, cloud deployment
or paid infrastructure. Cost: 0 VND. Application package versions are unchanged.

Task 13 adds an isolated production-style Compose deployment around the existing
modular monolith: hardened Java/static Nginx/PG16 images, trusted local HTTPS,
private networks, file-secret identities, one-shot Flyway migrations, non-root/
read-only runtime controls, allowlisted logs, private metrics, guarded backup/
recovery and local demo tooling. Supported base updates were verified in 13.9;
no final-phase image rebuild was needed.

Synthetic demo: https://localhost:18443. From the initialized repository root:

```powershell
python deployment/demo.py start
python deployment/demo.py status
python deployment/demo.py stop
```

`status` identifies the protected viewer-password file; credentials are never
published. Only localhost ingress ports are bound. Owner data/keys, accepted
images and artifacts are preserved. Final audited net-zero transfer/adjustment
and independent blind stocktaking checks still reconcile 15 physical/3 reserved/
12 available/150 VND. Temporary verification accounts are inactive/sessions revoked.

Accepted evidence: 447 backend regressions, 52 frontend units/seven Chromium cases
(inherited 13.9); 47 deployment/six trusted Edge checks (13.10.B); additional final
live/integrity/content/hygiene checks. Fresh startup 56.523 s, post-request RAM
470.584-473.007 MiB, warm request medians 30.609-59.651 ms. Small local samples
are not capacity guarantees. Encrypted fresh-cluster recovery and same-engine
portability/image save-load passed; independent host loss remains unverified.

Final hygiene correction exposes only two public shell helpers formerly hidden
by `secrets/` ignoring. Other secret paths remain ignored; helper bytes/runtime
mounts did not change. README/deployment/renewal guidance now points to final
acceptance. Review package contains explicit documentation/metadata only;
deployable release assembly remains withheld.

**Blockers:** 21 High build-tool CVEs, five Medium findings, missing historical-
secret provenance, independent-host recovery, physical offline media, disk
encryption, operational schedules and remote CI. No risk was waived. Runtime
scan cleanliness is inherited point-in-time evidence; public production is not
accepted. No persistent backup/renewal task was activated. Leaf expires
**2026-12-13 12:35:47 Asia/Saigon**; follow the pre-expiry
[renewal procedure](../guides/PRODUCTION_DEPLOYMENT_GUIDE.md), never TLS bypasses.

See [final acceptance](../../backend/docs/TASK13_FINAL_ACCEPTANCE_REPORT.md),
[manifest](../../backend/docs/TASK13_RELEASE_MANIFEST.md),
[deployment](../guides/PRODUCTION_DEPLOYMENT_GUIDE.md), [plan](../guides/ZERO_COST_DEPLOYMENT_PLAN.md)
and [security findings](../security/SECURITY_HARDENING_REPORT.md). Resolve gates and obtain new
owner authorization before publication. Phase 13.11 ended; Task 14 is outside scope.
