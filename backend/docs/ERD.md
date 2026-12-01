# Sơ đồ quan hệ

## Tổng quan

```mermaid
flowchart LR
    AUTH[Danh tính] --> RECEIVING[Nhập]
    AUTH --> SYSTEM[Audit và tệp]
    CATALOG[Danh mục và đối tác] --> INVENTORY[Tồn kho]
    WAREHOUSE[Kho và vị trí] --> INVENTORY
    PURCHASING[Mua hàng] --> RECEIVING --> INVENTORY
    SALES[Bán hàng] --> ISSUING[Xuất] --> INVENTORY
    SALES --> INVENTORY
    TRANSFER[Điều chuyển] --> INVENTORY
    ADJUSTMENT[Kiểm kê] --> INVENTORY
    SYSTEM --> PURCHASING
    SYSTEM --> SALES
```

Mỗi sơ đồ miền hiển thị các khóa ngoại của bảng do miền đó sở hữu. Các đường FK ghép bổ sung ràng buộc giữa các chiều được liệt kê trong từ điển dữ liệu. Định danh đa hình của sổ kho, audit và tệp được xác minh khi ghi ở tầng service.

## Danh tính và phân quyền

```mermaid
erDiagram
    USERS |o--o{ USERS : created_by
    USERS |o--o{ USERS : updated_by
    USERS |o--o{ ROLES : created_by
    USERS |o--o{ ROLES : updated_by
    PERMISSIONS
    USERS ||--o{ USER_ROLES : user_id
    ROLES ||--o{ USER_ROLES : role_id
    ROLES ||--o{ ROLE_PERMISSIONS : role_id
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : permission_id
    USERS ||--o{ REFRESH_TOKENS : user_id
    USERS ||--o{ USER_WAREHOUSE_ACCESS : user_id
    USERS ||--o{ USER_WAREHOUSE_ACCESS : assigned_by
    WAREHOUSES ||--o{ USER_WAREHOUSE_ACCESS : warehouse_id
    USER_WAREHOUSE_ACCESS {
        bigint user_id PK, FK
        bigint warehouse_id PK, FK
        bigint assigned_by FK
        timestamptz assigned_at
    }
    USERS {
        integer failed_login_attempts
        timestamptz locked_until
        bigint security_version
    }
    REFRESH_TOKENS {
        uuid family_id
        timestamptz rotated_at
    }
```

Mọi lần xoay vòng trong cùng phiên dùng chung `family_id`. Index duy nhất một phần giới hạn mỗi họ còn một token chưa thu hồi.

## Danh mục, đơn vị và đối tác

```mermaid
erDiagram
    USERS |o--o{ CATEGORIES : created_by
    USERS |o--o{ CATEGORIES : updated_by
    CATEGORIES |o--o{ CATEGORIES : parent_id
    USERS |o--o{ UNITS : created_by
    USERS |o--o{ UNITS : updated_by
    USERS |o--o{ PRODUCTS : created_by
    USERS |o--o{ PRODUCTS : updated_by
    CATEGORIES |o--o{ PRODUCTS : category_id
    UNITS ||--o{ PRODUCTS : base_unit_id
    USERS |o--o{ UNIT_CONVERSIONS : created_by
    USERS |o--o{ UNIT_CONVERSIONS : updated_by
    PRODUCTS |o--o{ UNIT_CONVERSIONS : product_id
    UNITS ||--o{ UNIT_CONVERSIONS : from_unit_id
    UNITS ||--o{ UNIT_CONVERSIONS : to_unit_id
    USERS |o--o{ PRODUCT_BARCODES : created_by
    USERS |o--o{ PRODUCT_BARCODES : updated_by
    PRODUCTS ||--o{ PRODUCT_BARCODES : product_id
    USERS |o--o{ SUPPLIERS : created_by
    USERS |o--o{ SUPPLIERS : updated_by
    USERS |o--o{ CUSTOMERS : created_by
    USERS |o--o{ CUSTOMERS : updated_by
```

V18 giữ nguyên các quan hệ trên. UNITS và UNIT_CONVERSIONS có version. UNIT_CONVERSIONS có status và giữ duy nhất một cặp đơn vị không có thứ tự trong mỗi phạm vi sản phẩm hoặc phạm vi chung.

V19 bổ sung version cho PRODUCTS và giữ nguyên các khóa ngoại.

## Kho và vị trí

```mermaid
erDiagram
    USERS |o--o{ WAREHOUSES : created_by
    USERS |o--o{ WAREHOUSES : updated_by
    USERS |o--o{ LOCATIONS : created_by
    USERS |o--o{ LOCATIONS : updated_by
    WAREHOUSES ||--o{ LOCATIONS : warehouse_id
```

## Tồn kho, lô, sổ kho và giữ chỗ

```mermaid
erDiagram
    USERS |o--o{ BATCHES : created_by
    USERS |o--o{ BATCHES : updated_by
    PRODUCTS ||--o{ BATCHES : product_id
    USERS |o--o{ STOCK_BALANCES : created_by
    USERS |o--o{ STOCK_BALANCES : updated_by
    WAREHOUSES ||--o{ STOCK_BALANCES : warehouse_id
    LOCATIONS ||--o{ STOCK_BALANCES : location_id
    PRODUCTS ||--o{ STOCK_BALANCES : product_id
    BATCHES |o--o{ STOCK_BALANCES : batch_id
    PRODUCTS ||--o{ STOCK_MOVEMENTS : product_id
    WAREHOUSES ||--o{ STOCK_MOVEMENTS : warehouse_id
    LOCATIONS ||--o{ STOCK_MOVEMENTS : location_id
    BATCHES |o--o{ STOCK_MOVEMENTS : batch_id
    USERS ||--o{ STOCK_MOVEMENTS : created_by
    USERS |o--o{ STOCK_RESERVATIONS : created_by
    USERS |o--o{ STOCK_RESERVATIONS : updated_by
    STOCK_BALANCES ||--o{ STOCK_RESERVATIONS : stock_balance_id
    SALES_ORDER_ITEMS ||--o{ STOCK_RESERVATIONS : sales_order_item_id
    PRODUCTS ||--o{ STOCK_RESERVATIONS : product_id
```

## Đơn mua

```mermaid
erDiagram
    USERS |o--o{ PURCHASE_ORDERS : created_by
    USERS |o--o{ PURCHASE_ORDERS : updated_by
    SUPPLIERS ||--o{ PURCHASE_ORDERS : supplier_id
    PURCHASE_ORDERS ||--o{ PURCHASE_ORDER_ITEMS : purchase_order_id
    PRODUCTS ||--o{ PURCHASE_ORDER_ITEMS : product_id
```

## Phiếu nhập

```mermaid
erDiagram
    USERS |o--o{ GOODS_RECEIPTS : created_by
    USERS |o--o{ GOODS_RECEIPTS : updated_by
    WAREHOUSES ||--o{ GOODS_RECEIPTS : warehouse_id
    SUPPLIERS ||--o{ GOODS_RECEIPTS : supplier_id
    PURCHASE_ORDERS |o--o{ GOODS_RECEIPTS : purchase_order_id
    GOODS_RECEIPTS ||--o{ GOODS_RECEIPT_ITEMS : goods_receipt_id
    WAREHOUSES ||--o{ GOODS_RECEIPT_ITEMS : warehouse_id
    PRODUCTS ||--o{ GOODS_RECEIPT_ITEMS : product_id
    BATCHES |o--o{ GOODS_RECEIPT_ITEMS : batch_id
    LOCATIONS ||--o{ GOODS_RECEIPT_ITEMS : location_id
    PURCHASE_ORDERS |o--o{ GOODS_RECEIPT_ITEMS : purchase_order_id
    PURCHASE_ORDER_ITEMS |o--o{ GOODS_RECEIPT_ITEMS : purchase_order_item_id
```

## Đơn bán

```mermaid
erDiagram
    USERS |o--o{ SALES_ORDERS : created_by
    USERS |o--o{ SALES_ORDERS : updated_by
    CUSTOMERS ||--o{ SALES_ORDERS : customer_id
    SALES_ORDERS ||--o{ SALES_ORDER_ITEMS : sales_order_id
    PRODUCTS ||--o{ SALES_ORDER_ITEMS : product_id
```

## Phiếu xuất

```mermaid
erDiagram
    USERS |o--o{ GOODS_ISSUES : created_by
    USERS |o--o{ GOODS_ISSUES : updated_by
    WAREHOUSES ||--o{ GOODS_ISSUES : warehouse_id
    CUSTOMERS |o--o{ GOODS_ISSUES : customer_id
    SALES_ORDERS |o--o{ GOODS_ISSUES : sales_order_id
    GOODS_ISSUES ||--o{ GOODS_ISSUE_ITEMS : goods_issue_id
    WAREHOUSES ||--o{ GOODS_ISSUE_ITEMS : warehouse_id
    PRODUCTS ||--o{ GOODS_ISSUE_ITEMS : product_id
    BATCHES |o--o{ GOODS_ISSUE_ITEMS : batch_id
    LOCATIONS ||--o{ GOODS_ISSUE_ITEMS : location_id
    SALES_ORDERS |o--o{ GOODS_ISSUE_ITEMS : sales_order_id
    SALES_ORDER_ITEMS |o--o{ GOODS_ISSUE_ITEMS : sales_order_item_id
```

## Điều chuyển

```mermaid
erDiagram
    USERS |o--o{ STOCK_TRANSFERS : created_by
    USERS |o--o{ STOCK_TRANSFERS : updated_by
    WAREHOUSES ||--o{ STOCK_TRANSFERS : source_warehouse_id
    WAREHOUSES ||--o{ STOCK_TRANSFERS : destination_warehouse_id
    STOCK_TRANSFERS ||--o{ STOCK_TRANSFER_ITEMS : stock_transfer_id
    WAREHOUSES ||--o{ STOCK_TRANSFER_ITEMS : source_warehouse_id
    WAREHOUSES ||--o{ STOCK_TRANSFER_ITEMS : destination_warehouse_id
    LOCATIONS ||--o{ STOCK_TRANSFER_ITEMS : source_location_id
    LOCATIONS ||--o{ STOCK_TRANSFER_ITEMS : destination_location_id
    PRODUCTS ||--o{ STOCK_TRANSFER_ITEMS : product_id
    BATCHES |o--o{ STOCK_TRANSFER_ITEMS : batch_id
```

## Điều chỉnh

```mermaid
erDiagram
    USERS |o--o{ STOCK_ADJUSTMENTS : created_by
    USERS |o--o{ STOCK_ADJUSTMENTS : updated_by
    WAREHOUSES ||--o{ STOCK_ADJUSTMENTS : warehouse_id
    USERS |o--o{ STOCK_ADJUSTMENTS : approved_by
    STOCK_ADJUSTMENTS ||--o{ STOCK_ADJUSTMENT_ITEMS : stock_adjustment_id
    WAREHOUSES ||--o{ STOCK_ADJUSTMENT_ITEMS : warehouse_id
    LOCATIONS ||--o{ STOCK_ADJUSTMENT_ITEMS : location_id
    PRODUCTS ||--o{ STOCK_ADJUSTMENT_ITEMS : product_id
    BATCHES |o--o{ STOCK_ADJUSTMENT_ITEMS : batch_id
```

## Đánh số, audit và tệp

```mermaid
erDiagram
    DOCUMENT_SEQUENCES
    USERS |o--o{ AUDIT_LOGS : actor_id
    USERS ||--o{ ATTACHMENTS : uploaded_by
```

V21 adds lifecycle status and optimistic version to PRODUCT_BARCODES.

V22 adds optimistic version columns to SUPPLIERS and CUSTOMERS. Purchase orders and goods receipts retain supplier references. Sales orders and goods issues retain customer references.

V23 adds the warehouses optimistic version and canonical code unique index. Warehouse relationships and composite location ownership keys remain in place.

V24 versions locations and indexes canonical location codes by warehouse. Warehouse ownership and composite references are preserved.
