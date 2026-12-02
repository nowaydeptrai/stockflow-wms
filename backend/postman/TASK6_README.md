# Task 6 Inventory Postman

Import `StockFlow-Task6.postman_collection.json` and `StockFlow-Task6-Local.postman_environment.json`. Select the local environment. Set a local-only `admin_password`, an existing positive `product_id`, and an existing inactive `inactive_warehouse_id`. Keep locally supplied credentials out of exports. Run the collection in order. Login initializes the runtime bearer and the last two requests revoke and verify that session. If a run stops early after login, run logout with the same session.

The three detail requests deliberately check missing-resource handling in the empty development database. Populated detail coverage uses isolated PostgreSQL tests. The collection sends only Inventory GET requests and two session-management POST requests.

Static checks validated 17 requests, eight route shapes, expected status coverage, variable references and assertion JavaScript. Postman CLI and Newman were unavailable. The independent PowerShell verifier supplies the authenticated HTTP acceptance evidence.
