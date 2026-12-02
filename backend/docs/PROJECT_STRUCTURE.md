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
│   ├── API_AUTHENTICATION.md
│   ├── API_ROLE_MANAGEMENT.md
│   ├── API_USER_MANAGEMENT.md
│   ├── ARCHITECTURE.md
│   ├── AUTHENTICATION_FLOW.md
│   ├── AUTHORIZATION_MATRIX.md
│   ├── BUSINESS_RULES.md
│   ├── CODING_CONVENTIONS.md
│   ├── DATABASE_DESIGN.md
│   ├── DATA_DICTIONARY.md
│   ├── DEVELOPMENT_SETUP.md
│   ├── ENTITY_MAPPING.md
│   ├── ERD.md
│   ├── PROJECT_STRUCTURE.md
│   ├── SECURITY_ARCHITECTURE.md
│   ├── SECURITY_AUDIT_REPORT.md
│   ├── TASK3_FINAL_ACCEPTANCE_REPORT.md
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
    │   │                   │   ├── api/
    │   │                   │   │   ├── AuthenticationController.java
    │   │                   │   │   ├── RoleAdministrationController.java
    │   │                   │   │   └── UserAdministrationController.java
    │   │                   │   ├── application/
    │   │                   │   │   ├── AccountProtectionProperties.java
    │   │                   │   │   ├── AdminBootstrap.java
    │   │                   │   │   ├── AdminModels.java
    │   │                   │   │   ├── AdministrationPolicy.java
    │   │                   │   │   ├── AuthenticationRateLimiter.java
    │   │                   │   │   ├── AuthenticationRejected.java
    │   │                   │   │   ├── AuthenticationService.java
    │   │                   │   │   ├── AuthorizationGrants.java
    │   │                   │   │   ├── CurrentUserResponse.java
    │   │                   │   │   ├── DatabaseUserDetailsService.java
    │   │                   │   │   ├── DevelopmentAccountProvisioner.java
    │   │                   │   │   ├── LoginResponse.java
    │   │                   │   │   ├── PermissionResolver.java
    │   │                   │   │   ├── RefreshTokenService.java
    │   │                   │   │   ├── RoleAdministrationService.java
    │   │                   │   │   ├── SessionPrincipal.java
    │   │                   │   │   ├── UserAdministrationService.java
    │   │                   │   │   ├── WarehouseAccessService.java
    │   │                   │   │   ├── WarehouseAssignmentService.java
    │   │                   │   │   └── WarehouseScope.java
    │   │                   │   ├── domain/
    │   │                   │   │   ├── AccountStatus.java
    │   │                   │   │   ├── Permission.java
    │   │                   │   │   ├── RefreshToken.java
    │   │                   │   │   ├── Role.java
    │   │                   │   │   ├── User.java
    │   │                   │   │   ├── UserWarehouseAccess.java
    │   │                   │   │   └── UserWarehouseAccessId.java
    │   │                   │   └── infrastructure/
    │   │                   │       ├── AdminRepository.java
    │   │                   │       ├── RefreshTokenRepository.java
    │   │                   │       ├── UserRepository.java
    │   │                   │       ├── UserWarehouseAccessRepository.java
    │   │                   │       └── security/
    │   │                   │           ├── AccessTokenIssuer.java
    │   │                   │           ├── CheckedBCryptPasswordEncoder.java
    │   │                   │           ├── JwtConfiguration.java
    │   │                   │           ├── SecurityConfiguration.java
    │   │                   │           ├── SecurityProperties.java
    │   │                   │           └── SessionJwtAuthenticationConverter.java
    │   │                   ├── catalog/
    │   │                   │   ├── api/
    │   │                   │   │   ├── CategoryController.java
    │   │                   │   │   ├── ProductController.java
    │   │                   │   │   └── UnitController.java
    │   │                   │   ├── application/
    │   │                   │   │   ├── CategoryModels.java
    │   │                   │   │   ├── CategoryService.java
    │   │                   │   │   ├── ProductModels.java
    │   │                   │   │   ├── ProductService.java
    │   │                   │   │   ├── QuantityConversionService.java
    │   │                   │   │   ├── UnitCatalogSupport.java
    │   │                   │   │   ├── UnitConversionService.java
    │   │                   │   │   ├── UnitModels.java
    │   │                   │   │   └── UnitService.java
    │   │                   │   ├── domain/
    │   │                   │   │   ├── Category.java
    │   │                   │   │   ├── Customer.java
    │   │                   │   │   ├── Product.java
    │   │                   │   │   ├── ProductBarcode.java
    │   │                   │   │   ├── Supplier.java
    │   │                   │   │   ├── Unit.java
    │   │                   │   │   └── UnitConversion.java
    │   │                   │   └── infrastructure/
    │   │                   │       ├── CategoryRepository.java
    │   │                   │       ├── ProductBarcodeRepository.java
    │   │                   │       ├── ProductRepository.java
    │   │                   │       ├── UnitConversionRepository.java
    │   │                   │       └── UnitRepository.java
    │   │                   ├── inventory/
    │   │                   │   ├── api/
    │   │                   │   │   └── InventoryQueryController.java
    │   │                   │   ├── application/
    │   │                   │   │   ├── InventoryQueryModels.java
    │   │                   │   │   └── InventoryQueryService.java
    │   │                   │   ├── domain/
    │   │                   │   │   ├── Batch.java
    │   │                   │   │   ├── MovementType.java
    │   │                   │   │   ├── ReservationStatus.java
    │   │                   │   │   ├── StockBalance.java
    │   │                   │   │   ├── StockMovement.java
    │   │                   │   │   └── StockReservation.java
    │   │                   │   └── infrastructure/
    │   │                   │       ├── BatchRepository.java
    │   │                   │       ├── InventoryQueryRepository.java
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
    │   │                   │   ├── application/
    │   │                   │   │   └── SecurityAudit.java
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
    │               ├── V13__add_authentication_session_state.sql
    │               ├── V14__create_user_warehouse_access.sql
    │               ├── V15__seed_system_roles_and_permissions.sql
    │               ├── V16__seed_account_security_permissions.sql
    │               ├── V17__add_category_version.sql
    │               ├── V18__add_unit_and_conversion_lifecycle.sql
    │               ├── V19__add_product_version.sql
    │               ├── V20__seed_product_pricing_permissions.sql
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
                            ├── AdministrationIntegrationTests.java
                            ├── AuthenticationIntegrationTests.java
                            ├── AuthorizationIntegrationTests.java
                            ├── PersistenceIntegrationTests.java
                            ├── SecurityIntegrationTests.java
                            ├── StockFlowApplicationTests.java
                            ├── TestStockFlowApplication.java
                            ├── TestcontainersConfiguration.java
                            ├── WarehouseScopeTests.java
                            └── auth/application/AdminBootstrapTests.java
```

Các module sở hữu package `domain` và `infrastructure` theo nhu cầu. Xem [kiến trúc](ARCHITECTURE.md) để biết hướng phụ thuộc.

The barcode API uses catalog/api/BarcodeController.java with BarcodeService and BarcodeModels in catalog/application. ProductBarcode and ProductBarcodeRepository remain under catalog/domain and catalog/infrastructure. Flyway V21 adds lifecycle and version columns to the existing barcode table.

SupplierController and CustomerController delegate to separate SupplierService and CustomerService components. PartnerModels and PartnerSupport share requests, mapping policy and audit fields. SupplierRepository and CustomerRepository use the existing catalog tables. V22 adds version and canonical identifier indexes.

WarehouseController delegates to WarehouseService and uses WarehouseModels DTOs. WarehouseRepository applies scoped queries and deactivation dependency checks. Task 3 assignment APIs remain in auth and share warehouse row coordination.

LocationController delegates to LocationService and uses LocationModels for requests and responses. LocationRepository contains scoped location queries and location-level inventory/document guards.

InventoryQueryController delegates the balance and availability routes to InventoryQueryService. InventoryQueryRepository uses JDBC quantity projections, with active warehouse scope resolved by the auth module. InventoryQueryIntegrationTests exercises the API with isolated PostgreSQL fixtures. [Inventory API](API_INVENTORY_BALANCE.md)

InventoryValuationController delegates the protected valuation list to InventoryValuationQueryService. InventoryValuationQueryRepository reads the authoritative pool and supports internal reconciliation against immutable movement evidence. The posting engine continues to own valuation writes. [Inventory valuation API](API_INVENTORY_VALUATION.md)

Batch metadata routes reuse the inventory query layer. BatchRegistrationService is an internal transaction participant and BatchRules contains product ownership and date rules. [Batch metadata API](API_BATCH_MANAGEMENT.md)

StockPostingService uses StockPostingRepository for ordered JDBC locking and persistence, and MovingAverage for BigDecimal valuation. Its internal receipt and issue entry points join the calling transaction. [Posting integration contract](INVENTORY_POSTING_INTEGRATION_CONTRACT.md)

StockMovementQueryController delegates historical reads to StockMovementQueryService and its JDBC projection repository. The same service offers internal quantity reconciliation. [Stock movement API](API_STOCK_MOVEMENT.md)

Phase 6.8 evidence and follow-up requirements are consolidated in the [Task 6 final acceptance report](TASK6_FINAL_ACCEPTANCE_REPORT.md).
