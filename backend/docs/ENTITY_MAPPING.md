# Ánh xạ JPA

Package gốc `com.nguyentandung.stockflow.wms`. Tên lớp dưới `entity`, theo miền. Khóa vật lý là `BIGINT IDENTITY` trừ hai bảng nối dùng khóa ghép. Liên kết điều hướng từ con sang cha tải lazy, không cascade xóa. Khóa ngoại ghép cho các cặp định danh được Flyway kiểm soát. Cột tính `has_batch` và `requires_batch` do PostgreSQL quản lý.

| Bảng | Ánh xạ | Lớp cơ sở |
| --- | --- | --- |
| `users` | `auth.User` | SoftDeletableEntity |
| `roles` | `auth.Role` | AuditableEntity |
| `permissions` | `auth.Permission` | BaseEntity |
| `user_roles` | `User.roles` | Khóa ghép |
| `role_permissions` | `Role.permissions` | Khóa ghép |
| `refresh_tokens` | `auth.RefreshToken` | CreatedEntity |
| `categories` | `catalog.Category` | SoftDeletableEntity |
| `units` | `catalog.Unit` | SoftDeletableEntity |
| `products` | `catalog.Product` | SoftDeletableEntity |
| `unit_conversions` | `catalog.UnitConversion` | AuditableEntity |
| `product_barcodes` | `catalog.ProductBarcode` | AuditableEntity |
| `suppliers` | `catalog.Supplier` | SoftDeletableEntity |
| `customers` | `catalog.Customer` | SoftDeletableEntity |
| `warehouses` | `warehouse.Warehouse` | SoftDeletableEntity |
| `locations` | `warehouse.Location` | SoftDeletableEntity |
| `batches` | `inventory.Batch` | AuditableEntity |
| `stock_balances` | `inventory.StockBalance` | AuditableEntity |
| `stock_movements` | `inventory.StockMovement` | CreatedEntity + @Immutable |
| `purchase_orders` | `purchasing.PurchaseOrder` | BusinessDocument |
| `purchase_order_items` | `purchasing.PurchaseOrderItem` | BaseEntity |
| `goods_receipts` | `receiving.GoodsReceipt` | BusinessDocument |
| `goods_receipt_items` | `receiving.GoodsReceiptItem` | BaseEntity |
| `sales_orders` | `sales.SalesOrder` | BusinessDocument |
| `sales_order_items` | `sales.SalesOrderItem` | BaseEntity |
| `goods_issues` | `issuing.GoodsIssue` | BusinessDocument |
| `goods_issue_items` | `issuing.GoodsIssueItem` | BaseEntity |
| `stock_transfers` | `transfer.StockTransfer` | BusinessDocument |
| `stock_transfer_items` | `transfer.StockTransferItem` | BaseEntity |
| `stock_adjustments` | `adjustment.StockAdjustment` | BusinessDocument |
| `stock_adjustment_items` | `adjustment.StockAdjustmentItem` | BaseEntity |
| `document_sequences` | `system.DocumentSequence` | BaseEntity |
| `audit_logs` | `system.AuditLog` | CreatedEntity + @Immutable |
| `attachments` | `system.Attachment` | CreatedEntity |
| `stock_reservations` | `inventory.StockReservation` | AuditableEntity |

Hai bảng nối không có metadata và dùng `@ManyToMany` một chiều. Dòng chứng từ tham chiếu đầu chứng từ bằng `@ManyToOne`; truy vấn danh sách dòng riêng khi cần. Liên kết audit và tệp theo định danh nghiệp vụ là đa hình. `BusinessDocument`, `StockBalance` và `StockReservation` dùng `@Version`. `StockMovement` và `AuditLog` bất biến và repository chỉ công khai thao tác đọc. `CreatedEntity` ghi thời điểm tạo. `AuditableEntity` bổ sung thời điểm cập nhật và actor do caller cung cấp. `SoftDeletableEntity` bổ sung `deletedAt`; truy vấn tra cứu master data loại bản ghi đã xóa theo điều kiện riêng. Enum lưu tên dạng chuỗi, dữ liệu audit dùng JSONB, timestamp dùng `Instant`, ngày dùng `LocalDate`.
