# Thiết kế cơ sở dữ liệu

StockFlow dùng PostgreSQL 16 cho một công ty có nhiều kho. Persistence chia theo module nghiệp vụ. Flyway quản lý 35 bảng ứng dụng. Hibernate chạy `validate` sau Flyway với Open Session in View tắt. Bảng lịch sử Flyway thuộc hạ tầng.

## Thứ tự migration

- `V1__create_auth_tables.sql` — `users`, `roles`, `permissions`, `user_roles`, `role_permissions`, `refresh_tokens`.
- `V2__create_catalog_tables.sql` — `categories`, `units`, `products`, `unit_conversions`, `product_barcodes`, `suppliers`, `customers`.
- `V3__create_warehouse_tables.sql` — `warehouses`, `locations`.
- `V4__create_inventory_core_tables.sql` — `batches`, `stock_balances`, `stock_movements`.
- `V5__create_purchase_orders_tables.sql` — `purchase_orders`, `purchase_order_items`.
- `V6__create_goods_receipts_tables.sql` — `goods_receipts`, `goods_receipt_items`.
- `V7__create_sales_orders_tables.sql` — `sales_orders`, `sales_order_items`.
- `V8__create_goods_issues_tables.sql` — `goods_issues`, `goods_issue_items`.
- `V9__create_stock_transfers_tables.sql` — `stock_transfers`, `stock_transfer_items`.
- `V10__create_stock_adjustments_tables.sql` — `stock_adjustments`, `stock_adjustment_items`.
- `V11__create_system_tables.sql` — `document_sequences`, `audit_logs`, `attachments`.
- `V12__create_stock_reservations_tables.sql` — `stock_reservations`.
- `V13__add_authentication_session_state.sql` — thêm bộ đếm đăng nhập sai, thời hạn khóa và phiên bản bảo mật vào `users`. Thêm mã họ phiên và thời điểm xoay vòng vào `refresh_tokens`. Giữ các dòng refresh cũ dưới dạng lịch sử đã thu hồi.
- `V14__create_user_warehouse_access.sql` — tạo phân công người dùng theo kho, với khóa ghép và FK giữ liên kết đến người cấp quyền.
- `V15__seed_system_roles_and_permissions.sql` — thêm mã quyền còn thiếu và cấp quyền mặc định cho vai trò hệ thống mới. Giữ nguyên quyền của vai trò có sẵn.
- `V16__seed_account_security_permissions.sql` — thêm quyền đặt lại mật khẩu và mở khóa cho ADMIN. Không thay đổi số bảng.
- `V17__add_category_version.sql` — thêm `categories.version bigint NOT NULL DEFAULT 0` cho optimistic locking. Giữ nguyên các dòng, khóa ngoại và số bảng hiện có.
- `V18__add_unit_and_conversion_lifecycle.sql` — thêm optimistic locking cho đơn vị và hệ số quy đổi, trạng thái quy đổi, và index duy nhất theo cặp đơn vị không có thứ tự. Giữ nguyên số bảng và dữ liệu hiện có. Dừng migration nếu phát hiện hai dòng quy đổi ngược chiều trong cùng phạm vi.
- `V19__add_product_version.sql` — thêm `products.version bigint NOT NULL DEFAULT 0` để kiểm tra phiên bản khi cập nhật.
- `V20__seed_product_pricing_permissions.sql` — thêm ba quyền quản lý giá cho ADMIN. Giữ nguyên số bảng và các quyền đã cấp.

## Quy ước và index

- Bảng và cột dùng `snake_case`. ID `BIGINT IDENTITY` và FK `BIGINT`. Khóa và index có tiền tố `pk_`, `fk_`, `uq_`, `ck_` và `ix_`. FK mặc định `NO ACTION`, giữ liên kết lịch sử khi xóa.
- Timestamp sự kiện dùng `timestamptz`. Ngày lô và giao dự kiến dùng `date`. Số lượng và giá dùng `numeric(20,6)`, hệ số quy đổi dùng `numeric(24,12)`. CHECK loại trừ NaN.
- Index duy nhất cũng phục vụ lookup theo mã, SKU, barcode, token hash và tọa độ tồn. Khóa ngoại được hỗ trợ theo cột dẫn đầu khi chưa có index phù hợp. Các access path riêng gồm lịch sử sản phẩm/kho/thời điểm, audit theo thực thể và reservation theo trạng thái/hết hạn.
- Tồn theo warehouse/location/product/batch dùng [`UNIQUE NULLS NOT DISTINCT`](https://www.postgresql.org/docs/16/ddl-constraints.html), bảo toàn khóa duy nhất cho hàng không có lô. Các FK ghép bảo vệ quan hệ kho–vị trí và sản phẩm–lô.
- Phiếu nhập và xuất có thể tham chiếu đơn tương ứng. Khi dòng phiếu gắn dòng đơn, FK ghép kiểm tra dòng đó thuộc đúng đơn, phiếu và sản phẩm. Dòng điều chuyển đối chiếu hai kho với đầu phiếu và từ chối hai vị trí giống nhau. Giữ chỗ đối chiếu sản phẩm của balance với sản phẩm trên dòng đơn bán.
- Mã chứng từ duy nhất trong từng loại. Sổ kho và audit có trigger từ chối update, delete và truncate. Trigger chứng từ kiểm soát chuyển trạng thái và khóa dòng đã hoàn tất.
- Index một phần bảo đảm mỗi họ refresh chỉ có một token chưa bị thu hồi. Trigger người dùng tăng phiên bản bảo mật và thu hồi các phiên khi trạng thái, mật khẩu băm hoặc thời điểm xóa mềm thay đổi.
- Bổ sung bằng migration mới khi schema thay đổi. Trước khi chạy trên database cũ, kiểm tra lịch sử Flyway và xung đột tên. Phần kiểm thử sử dụng database PostgreSQL độc lập do Testcontainers tạo.

Xem [từ điển dữ liệu](DATA_DICTIONARY.md), [ánh xạ JPA](ENTITY_MAPPING.md), [ERD](ERD.md) và [quy tắc nghiệp vụ](BUSINESS_RULES.md).

V21 adds status and version to product_barcodes and checks canonical storage. Existing valid rows start ACTIVE at version 0. The global unique constraint and product foreign key index continue to serve lookup and administrative listing.

V22 adds version columns to suppliers and customers and a canonical code unique index per table. It preserves existing rows, document foreign keys and application table count.

V23 adds warehouse optimistic version (default 0) and uq_warehouses_canonical_code. The expression index reserves trimmed, uppercased codes while preserving legacy rows and the existing warehouse FKs.

V24 adds location optimistic version (default 0) and uq_locations_canonical_code per warehouse. It preserves the existing warehouse ownership and composite FK targets.

Phase 6.1 uses the existing balance identity and indexes. Availability is computed from exact physical and reserved quantities and grouped by product and warehouse. No available-quantity column or migration is needed. [Inventory API](API_INVENTORY_BALANCE.md)

V25 adds `batches_protect_metadata` to prevent changes to a batch's ID, product, exact batch number, manufacturing date and expiry date. It preserves existing rows and leaves table count, foreign keys, uniqueness and indexes intact. [Batch metadata API](API_BATCH_MANAGEMENT.md)

V26 adds the warehouse/product valuation pool, append-only movement-linked posting evidence and singleton currency setting. It preserves the V4 stock balance and movement keys. The migration leaves existing balances and history untouched. Positive opening stock without a reconciled value is blocked by the posting engine. [Valuation policy](INVENTORY_VALUATION_POLICY.md) · [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

V27 adds `stock_reservation_operations` with a UUID primary key, a unique reservation/action pair, actor and timestamp, and an optional unique FK to consumption movement evidence. Append-only protection preserves operation outcomes. Triggers protect reservation identity, terminal history and referenced sales-line ownership. Existing records are left in place. [Posting contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

V28 extends the existing purchase order tables with destination warehouse, currency, and historical line conversion fields. Scope and currency are paired. Complete snapshots have positive base quantities and prices, with identity or definition-backed conversion metadata. Legacy rows can retain absent facts and are excluded from ordinary purchasing queries until verified. V28 reuses the V11 numbering function, adds two financial permission codes, and keeps the application table count at 39. [Purchase order contract and migration evidence](TASK7_IMPLEMENTATION_REPORT.md#phase-71--purchase-order-management)

V29 adds purchase order header and line guards. Header terms freeze at the first transition out of draft. Line edits require draft status for both the old and new parent, locked by ID. The existing V12 state graph continues to validate transitions. V29 changes neither row shape nor business data. [Lifecycle and migration evidence](TASK7_IMPLEMENTATION_REPORT.md#phase-72--purchase-order-lifecycle-management)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).

V30 adds nullable receipt currency, original entered quantity and unit, base unit and conversion evidence to the existing V6 tables. A supported receipt's composite PO link enforces warehouse and currency, and V6 continues to enforce supplier, source line, product, location and batch ownership. The existing quantity and unit_cost remain canonical base quantity and acquisition cost. Receipt-specific triggers require supported line snapshots and protect submitted header and line terms. Legacy rows retain missing fields and ordinary API admission excludes them. V30 adds no table or permission and backfills no values. [Goods Receipt API](API_GOODS_RECEIPT.md)

V31 adds goods_receipt_posting_operations as one append-only row keyed to each successfully posted receipt. The operation UUID is globally unique. Checks enforce version progression and digest length. The original nonfinancial fulfillment result and movement references are persisted as JSONB. Immutable StockFlow movements and posting evidence remain authoritative for line quantities, costs and value. V31 creates no backfill and does not alter the Inventory ledger. [Canonical posting contract](GOODS_RECEIPT_POSTING_CONTRACT.md)
