# Cấu trúc dự án

Mã chính và kiểm thử dùng package gốc `com.nguyentandung.stockflow.wms`. Cây dưới đây liệt kê các file nguồn, tài liệu và cấu hình. Maven tạo `target/` khi build.

```text
backend/
├── .dockerignore
├── .env.example
├── .gitattributes
├── .gitignore
├── .mvn/
│   └── wrapper/
│       └── maven-wrapper.properties
├── Dockerfile
├── README.md
├── docs/
│   ├── API_STANDARDS.md
│   ├── ARCHITECTURE.md
│   ├── BUSINESS_RULES.md
│   ├── CODING_CONVENTIONS.md
│   ├── DATABASE_DESIGN.md
│   ├── DATA_DICTIONARY.md
│   ├── ENTITY_MAPPING.md
│   ├── ERD.md
│   └── PROJECT_STRUCTURE.md
├── mvnw
├── mvnw.cmd
├── pom.xml
└── src/
    ├── main/
    │   ├── java/
    │   │   └── com/
    │   │       └── nguyentandung/
    │   │           └── stockflow/
    │   │               └── wms/
    │   │                   ├── StockFlowApplication.java
    │   │                   ├── config/
    │   │                   │   └── package-info.java
    │   │                   ├── constant/
    │   │                   │   └── package-info.java
    │   │                   ├── controller/
    │   │                   │   └── package-info.java
    │   │                   ├── dto/
    │   │                   │   ├── request/
    │   │                   │   │   └── package-info.java
    │   │                   │   └── response/
    │   │                   │       └── ApiResponse.java
    │   │                   ├── entity/
    │   │                   │   ├── adjustment/
    │   │                   │   │   ├── StockAdjustment.java
    │   │                   │   │   └── StockAdjustmentItem.java
    │   │                   │   ├── auth/
    │   │                   │   │   ├── Permission.java
    │   │                   │   │   ├── RefreshToken.java
    │   │                   │   │   ├── Role.java
    │   │                   │   │   └── User.java
    │   │                   │   ├── catalog/
    │   │                   │   │   ├── Category.java
    │   │                   │   │   ├── Customer.java
    │   │                   │   │   ├── Product.java
    │   │                   │   │   ├── ProductBarcode.java
    │   │                   │   │   ├── Supplier.java
    │   │                   │   │   ├── Unit.java
    │   │                   │   │   └── UnitConversion.java
    │   │                   │   ├── inventory/
    │   │                   │   │   ├── Batch.java
    │   │                   │   │   ├── StockBalance.java
    │   │                   │   │   ├── StockMovement.java
    │   │                   │   │   └── StockReservation.java
    │   │                   │   ├── issuing/
    │   │                   │   │   ├── GoodsIssue.java
    │   │                   │   │   └── GoodsIssueItem.java
    │   │                   │   ├── package-info.java
    │   │                   │   ├── purchasing/
    │   │                   │   │   ├── PurchaseOrder.java
    │   │                   │   │   └── PurchaseOrderItem.java
    │   │                   │   ├── receiving/
    │   │                   │   │   ├── GoodsReceipt.java
    │   │                   │   │   └── GoodsReceiptItem.java
    │   │                   │   ├── sales/
    │   │                   │   │   ├── SalesOrder.java
    │   │                   │   │   └── SalesOrderItem.java
    │   │                   │   ├── shared/
    │   │                   │   │   ├── AuditableEntity.java
    │   │                   │   │   ├── BaseEntity.java
    │   │                   │   │   ├── BusinessDocument.java
    │   │                   │   │   ├── CreatedEntity.java
    │   │                   │   │   └── SoftDeletableEntity.java
    │   │                   │   ├── system/
    │   │                   │   │   ├── Attachment.java
    │   │                   │   │   ├── AuditLog.java
    │   │                   │   │   └── DocumentSequence.java
    │   │                   │   ├── transfer/
    │   │                   │   │   ├── StockTransfer.java
    │   │                   │   │   └── StockTransferItem.java
    │   │                   │   └── warehouse/
    │   │                   │       ├── Location.java
    │   │                   │       └── Warehouse.java
    │   │                   ├── enums/
    │   │                   │   ├── auth/
    │   │                   │   │   └── AccountStatus.java
    │   │                   │   ├── catalog/
    │   │                   │   │   └── MasterStatus.java
    │   │                   │   ├── document/
    │   │                   │   │   ├── DocumentStatus.java
    │   │                   │   │   └── DocumentType.java
    │   │                   │   ├── inventory/
    │   │                   │   │   ├── MovementType.java
    │   │                   │   │   └── ReservationStatus.java
    │   │                   │   └── package-info.java
    │   │                   ├── exception/
    │   │                   │   ├── BusinessException.java
    │   │                   │   ├── GlobalExceptionHandler.java
    │   │                   │   └── ResourceNotFoundException.java
    │   │                   ├── mapper/
    │   │                   │   └── package-info.java
    │   │                   ├── repository/
    │   │                   │   ├── auth/
    │   │                   │   │   └── RefreshTokenRepository.java
    │   │                   │   ├── catalog/
    │   │                   │   │   ├── ProductBarcodeRepository.java
    │   │                   │   │   └── ProductRepository.java
    │   │                   │   ├── inventory/
    │   │                   │   │   ├── BatchRepository.java
    │   │                   │   │   ├── StockBalanceRepository.java
    │   │                   │   │   ├── StockMovementRepository.java
    │   │                   │   │   └── StockReservationRepository.java
    │   │                   │   ├── package-info.java
    │   │                   │   ├── purchasing/
    │   │                   │   │   └── PurchaseOrderRepository.java
    │   │                   │   ├── sales/
    │   │                   │   │   └── SalesOrderRepository.java
    │   │                   │   ├── system/
    │   │                   │   │   └── AuditLogRepository.java
    │   │                   │   └── warehouse/
    │   │                   │       ├── LocationRepository.java
    │   │                   │       └── WarehouseRepository.java
    │   │                   ├── security/
    │   │                   │   └── package-info.java
    │   │                   ├── service/
    │   │                   │   ├── impl/
    │   │                   │   │   └── package-info.java
    │   │                   │   └── package-info.java
    │   │                   └── util/
    │   │                       └── package-info.java
    │   └── resources/
    │       ├── application-dev.yml
    │       ├── application-prod.yml
    │       ├── application.yml
    │       └── db/
    │           └── migration/
    │               ├── V10__create_stock_adjustments_tables.sql
    │               ├── V11__create_system_tables.sql
    │               ├── V12__create_stock_reservations_tables.sql
    │               ├── V1__create_auth_tables.sql
    │               ├── V2__create_catalog_tables.sql
    │               ├── V3__create_warehouse_tables.sql
    │               ├── V4__create_inventory_core_tables.sql
    │               ├── V5__create_purchase_orders_tables.sql
    │               ├── V6__create_goods_receipts_tables.sql
    │               ├── V7__create_sales_orders_tables.sql
    │               ├── V8__create_goods_issues_tables.sql
    │               └── V9__create_stock_transfers_tables.sql
    └── test/
        └── java/
            └── com/
                └── nguyentandung/
                    └── stockflow/
                        └── wms/
                            ├── PersistenceIntegrationTests.java
                            ├── StockFlowApplicationTests.java
                            ├── TestStockFlowApplication.java
                            └── TestcontainersConfiguration.java
```

Các package `entity`, `repository` và `enums` dùng package con theo miền. Xem [kiến trúc](ARCHITECTURE.md) để biết hướng phụ thuộc và [thiết kế database](DATABASE_DESIGN.md) để biết thứ tự migration.
