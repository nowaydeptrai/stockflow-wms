# Ánh xạ JPA

Package gốc `com.nguyentandung.stockflow.wms`. Entity nằm trong `<module>.domain`. Các lớp cơ sở nằm trong `shared.persistence`. Khóa vật lý là `BIGINT IDENTITY` trừ hai bảng nối dùng khóa ghép. Liên kết điều hướng từ con sang cha tải lazy, không cascade xóa. Khóa ngoại ghép cho các cặp định danh được Flyway kiểm soát. Cột tính `has_batch` và `requires_batch` do PostgreSQL quản lý.

| Bảng | Ánh xạ | Lớp cơ sở |
| --- | --- | --- |
| `users` | `auth.domain.User` | SoftDeletableEntity |
| `roles` | `auth.domain.Role` | AuditableEntity |
| `permissions` | `auth.domain.Permission` | BaseEntity |
| `user_roles` | `User.roles` | Khóa ghép |
| `role_permissions` | `Role.permissions` | Khóa ghép |
| `refresh_tokens` | `auth.domain.RefreshToken` | CreatedEntity |
| `categories` | `catalog.domain.Category` | SoftDeletableEntity |
| `units` | `catalog.domain.Unit` | SoftDeletableEntity |
| `products` | `catalog.domain.Product` | SoftDeletableEntity |
| `unit_conversions` | `catalog.domain.UnitConversion` | AuditableEntity |
| `product_barcodes` | `catalog.domain.ProductBarcode` | AuditableEntity |
| `suppliers` | `catalog.domain.Supplier` | SoftDeletableEntity |
| `customers` | `catalog.domain.Customer` | SoftDeletableEntity |
| `warehouses` | `warehouse.domain.Warehouse` | SoftDeletableEntity |
| `locations` | `warehouse.domain.Location` | SoftDeletableEntity |
| `batches` | `inventory.domain.Batch` | AuditableEntity |
| `stock_balances` | `inventory.domain.StockBalance` | AuditableEntity |
| `stock_movements` | `inventory.domain.StockMovement` | CreatedEntity + @Immutable |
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
