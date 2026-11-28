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
│   ├── PROJECT_STRUCTURE.md
│   └── TASK3_IMPLEMENTATION_REPORT.md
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
    │   │                   ├── adjustment/
    │   │                   │   └── domain/
    │   │                   │       ├── StockAdjustment.java
    │   │                   │       └── StockAdjustmentItem.java
    │   │                   ├── auth/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── AccountStatus.java
    │   │                   │   │   ├── Permission.java
    │   │                   │   │   ├── RefreshToken.java
    │   │                   │   │   ├── Role.java
    │   │                   │   │   └── User.java
    │   │                   │   └── infrastructure/
    │   │                   │       └── RefreshTokenRepository.java
    │   │                   ├── catalog/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── Category.java
    │   │                   │   │   ├── Customer.java
    │   │                   │   │   ├── Product.java
    │   │                   │   │   ├── ProductBarcode.java
    │   │                   │   │   ├── Supplier.java
    │   │                   │   │   ├── Unit.java
    │   │                   │   │   └── UnitConversion.java
    │   │                   │   └── infrastructure/
    │   │                   │       ├── ProductBarcodeRepository.java
    │   │                   │       └── ProductRepository.java
    │   │                   ├── inventory/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── Batch.java
    │   │                   │   │   ├── MovementType.java
    │   │                   │   │   ├── ReservationStatus.java
    │   │                   │   │   ├── StockBalance.java
    │   │                   │   │   ├── StockMovement.java
    │   │                   │   │   └── StockReservation.java
    │   │                   │   └── infrastructure/
    │   │                   │       ├── BatchRepository.java
    │   │                   │       ├── StockBalanceRepository.java
    │   │                   │       ├── StockMovementRepository.java
    │   │                   │       └── StockReservationRepository.java
    │   │                   ├── issuing/
    │   │                   │   └── domain/
    │   │                   │       ├── GoodsIssue.java
    │   │                   │       └── GoodsIssueItem.java
    │   │                   ├── purchasing/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── PurchaseOrder.java
    │   │                   │   │   └── PurchaseOrderItem.java
    │   │                   │   └── infrastructure/
    │   │                   │       └── PurchaseOrderRepository.java
    │   │                   ├── receiving/
    │   │                   │   └── domain/
    │   │                   │       ├── GoodsReceipt.java
    │   │                   │       └── GoodsReceiptItem.java
    │   │                   ├── sales/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── SalesOrder.java
    │   │                   │   │   └── SalesOrderItem.java
    │   │                   │   └── infrastructure/
    │   │                   │       └── SalesOrderRepository.java
    │   │                   ├── shared/
    │   │                   │   ├── exception/
    │   │                   │   │   ├── BusinessException.java
    │   │                   │   │   ├── GlobalExceptionHandler.java
    │   │                   │   │   └── ResourceNotFoundException.java
    │   │                   │   ├── persistence/
    │   │                   │   │   ├── AuditableEntity.java
    │   │                   │   │   ├── BaseEntity.java
    │   │                   │   │   ├── BusinessDocument.java
    │   │                   │   │   ├── CreatedEntity.java
    │   │                   │   │   ├── DocumentStatus.java
    │   │                   │   │   ├── DocumentType.java
    │   │                   │   │   ├── MasterStatus.java
    │   │                   │   │   └── SoftDeletableEntity.java
    │   │                   │   └── response/
    │   │                   │       └── ApiResponse.java
    │   │                   ├── system/
    │   │                   │   ├── domain/
    │   │                   │   │   ├── Attachment.java
    │   │                   │   │   ├── AuditLog.java
    │   │                   │   │   └── DocumentSequence.java
    │   │                   │   └── infrastructure/
    │   │                   │       └── AuditLogRepository.java
    │   │                   ├── transfer/
    │   │                   │   └── domain/
    │   │                   │       ├── StockTransfer.java
    │   │                   │       └── StockTransferItem.java
    │   │                   └── warehouse/
    │   │                       ├── domain/
    │   │                       │   ├── Location.java
    │   │                       │   └── Warehouse.java
    │   │                       └── infrastructure/
    │   │                           ├── LocationRepository.java
    │   │                           └── WarehouseRepository.java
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

Các module sở hữu package `domain` và `infrastructure` theo nhu cầu. Xem [kiến trúc](ARCHITECTURE.md) để biết hướng phụ thuộc.
