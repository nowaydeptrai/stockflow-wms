# Ánh xạ JPA

Trong Phase 3.2, `User` ánh xạ `failed_login_attempts`, `locked_until` và `security_version`. Trigger PostgreSQL quản lý `security_version`. `RefreshToken` ánh xạ `family_id` bất biến và `rotated_at`, dùng cột `revoked_at` để xác định token có còn hiệu lực hay không.

Package gốc `com.nguyentandung.stockflow.wms`. Entity nằm trong `<module>.domain`. Các lớp cơ sở nằm trong `shared.persistence`. Khóa vật lý là `BIGINT IDENTITY` trừ các bảng nối có khóa ghép. Liên kết điều hướng từ con sang cha tải lazy, không cascade xóa. Khóa ngoại ghép cho các cặp định danh được Flyway kiểm soát. Cột tính `has_batch` và `requires_batch` do PostgreSQL quản lý. `UserWarehouseAccess` dùng ID vô hướng cho người dùng, kho và người cấp quyền. PostgreSQL xác thực các FK.

| Bảng | Ánh xạ | Lớp cơ sở |
| --- | --- | --- |
| `users` | `auth.domain.User` | SoftDeletableEntity |
| `roles` | `auth.domain.Role` | AuditableEntity |
| `permissions` | `auth.domain.Permission` | BaseEntity |
| `user_roles` | `User.roles` | Khóa ghép |
| `role_permissions` | `Role.permissions` | Khóa ghép |
| `refresh_tokens` | `auth.domain.RefreshToken` | CreatedEntity |
| `user_warehouse_access` | `auth.domain.UserWarehouseAccess` | `@EmbeddedId` |
| `categories` | `catalog.domain.Category` | SoftDeletableEntity + `@Version` (V17) |
| `units` | `catalog.domain.Unit` | SoftDeletableEntity + `@Version` (V18) |
| `products` | `catalog.domain.Product` | SoftDeletableEntity + `@Version` (V19) |
| `unit_conversions` | `catalog.domain.UnitConversion` | AuditableEntity + lifecycle status and `@Version` (V18) |
| `product_barcodes` | `catalog.domain.ProductBarcode` | AuditableEntity, MasterStatus and @Version. Product and barcode columns are immutable in JPA. |
| `suppliers` | `catalog.domain.Supplier` | SoftDeletableEntity and @Version. Code is immutable in JPA. |
| `customers` | `catalog.domain.Customer` | SoftDeletableEntity and @Version. Code is immutable in JPA. |
| `warehouses` | `warehouse.domain.Warehouse` | SoftDeletableEntity, @Version and an immutable code |
| `locations` | `warehouse.domain.Location` | SoftDeletableEntity, @Version, immutable code and owner |
| `batches` | `inventory.domain.Batch` | AuditableEntity with non-updatable product, number and dates. V25 protects that metadata and the ID. |
| `stock_balances` | `inventory.domain.StockBalance` | AuditableEntity |
| `stock_movements` | `inventory.domain.StockMovement` | CreatedEntity + @Immutable |
| `inventory_valuation_currency` | JDBC through `StockPostingRepository` | Single pinned currency |
| `inventory_valuations` | JDBC through `StockPostingRepository` and `InventoryValuationQueryRepository` | Warehouse/product pool. Average derived from quantity and value. |
| `stock_posting_evidence` | JDBC through posting and inventory query repositories | Append-only movement evidence. Historical financial value is used only by protected reads. |
| `purchase_orders` | `purchasing.domain.PurchaseOrder` | BusinessDocument |
| `purchase_order_items` | `purchasing.domain.PurchaseOrderItem` | BaseEntity |
| `goods_receipts` | `receiving.domain.GoodsReceipt` | BusinessDocument |
| `goods_receipt_items` | `receiving.domain.GoodsReceiptItem` | BaseEntity |
| `sales_orders` | `sales.domain.SalesOrder` | BusinessDocument |
| `sales_order_items` | `sales.domain.SalesOrderItem` | BaseEntity |
| `goods_issues` | `issuing.domain.GoodsIssue` | BusinessDocument |
| `goods_issue_items` | `issuing.domain.GoodsIssueItem` | BaseEntity |
| `stock_transfers` | `transfer.domain.StockTransfer` | BusinessDocument |
| `stock_transfer_items` | `transfer.domain.StockTransferItem` | BaseEntity |
| `stock_adjustments` | `adjustment.domain.StockAdjustment` | BusinessDocument |
| `stock_adjustment_items` | `adjustment.domain.StockAdjustmentItem` | BaseEntity |
| `document_sequences` | `system.domain.DocumentSequence` | BaseEntity |
| `audit_logs` | `system.domain.AuditLog` | CreatedEntity + @Immutable |
| `attachments` | `system.domain.Attachment` | CreatedEntity |
| `stock_reservations` | `inventory.domain.StockReservation` | AuditableEntity |

Hai bảng nối không có metadata và dùng `@ManyToMany` một chiều. Dòng chứng từ tham chiếu đầu chứng từ bằng `@ManyToOne`; truy vấn danh sách dòng riêng khi cần. Liên kết audit và tệp theo định danh nghiệp vụ là đa hình. `BusinessDocument`, `StockBalance` và `StockReservation` dùng `@Version`. `StockMovement` và `AuditLog` bất biến và repository chỉ công khai thao tác đọc. `CreatedEntity` ghi thời điểm tạo. `AuditableEntity` bổ sung thời điểm cập nhật và actor do caller cung cấp. `SoftDeletableEntity` bổ sung `deletedAt`; truy vấn tra cứu master data loại bản ghi đã xóa theo điều kiện riêng. Enum lưu tên dạng chuỗi, dữ liệu audit dùng JSONB, timestamp dùng `Instant`, ngày dùng `LocalDate`.

Phase 7.3 retains the existing GoodsReceipt and GoodsReceiptItem entity mappings for existing callers. The scoped receipt workflow uses GoodsReceiptStore against the same tables and transaction manager. It persists V30 receipt currency and original unit-conversion evidence alongside the existing canonical quantity and cost columns. [Receipt schema and semantics](DATABASE_DESIGN.md)
