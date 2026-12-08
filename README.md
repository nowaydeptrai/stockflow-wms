# StockFlow WMS

![Version](https://img.shields.io/badge/version-v0.11.0-blue)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-Backend-brightgreen)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue)
![Tests](https://img.shields.io/badge/tests-437%20passed-brightgreen)
![Status](https://img.shields.io/badge/status-In%20Development-yellow)

## Overview

**StockFlow WMS** is a Warehouse Management System designed to streamline inventory control, warehouse operations, purchasing, and sales management.

The system follows a modular monolithic architecture, emphasizing scalability, transactional consistency, security, maintainability, and accurate inventory valuation.

## Key Features

### Authentication & Authorization

- JWT-based authentication using RS256.
- Secure refresh token rotation and session management.
- Role-based access control (RBAC).
- Fine-grained permission management.
- Warehouse-scoped authorization.
- Administrative user and role management.

### Master Data Management

- Product and category management.
- Units of measurement and unit conversions.
- Barcode management.
- Supplier and customer management.
- Historical data preservation.

### Warehouse Management

- Multiple warehouse support.
- Storage location management.
- Warehouse access assignments.
- Warehouse and location lifecycle management.

### Inventory Management

- Real-time inventory balance tracking.
- Physical, reserved, and available stock.
- Batch management.
- Immutable stock movement history.
- Moving Weighted Average (MWA) valuation.
- Stock reservation and release.
- Inventory reconciliation.

### Purchasing Management

- Purchase order management.
- Document approval workflows.
- Goods receipt management.
- Partial and complete order fulfillment.
- Atomic inventory posting.
- Purchase cost tracking.
- Idempotent transaction processing.

### Sales Management

- Sales order management.
- Sales order approval workflows.
- Stock allocation and reservation.
- Goods issue management.
- Partial and complete fulfillment.
- Inventory cost calculation.
- Sales fulfillment reconciliation.
- Secure reservation handoff.

### Stock Transfer & Adjustment

- Atomic cross-warehouse and same-warehouse transfers with paired stock movements and exact value conservation.
- Signed adjustments with approved base-unit cost for increases and moving weighted average valuation for decreases.
- Warehouse-scoped drafts, maker-checker approval and reservation protection during posting.
- Idempotent posting replay, immutable evidence and read-only reconciliation with permission-gated monetary details.

### Stocktaking and Operational Audit

- Full and targeted stocktaking with blind observations, movement invalidation, and traceable recounts.
- Independent variance review and idempotent correction drafts that use the existing Stock Adjustment lifecycle.
- Scoped count-to-adjustment investigation and paginated, metadata-only operational audit.

## Technology Stack

| Component | Technology |
|---|---|
| Programming Language | Java 21 |
| Backend Framework | Spring Boot |
| Security | Spring Security, JWT, OAuth2 |
| Database | PostgreSQL 16 |
| ORM | Spring Data JPA, Hibernate |
| Database Migration | Flyway |
| Build Tool | Maven |
| Containerization | Docker, Docker Compose |
| Testing | JUnit, MockMvc, Testcontainers |
| API Testing | Postman |
| Version Control | Git, GitHub |

## System Architecture

The backend uses a modular monolithic architecture with clearly defined business domains.

```mermaid
flowchart TD
    Client[Client Application]
    API[REST API Layer]
    Security[Authentication and Authorization]
    Catalog[Master Data]
    Warehouse[Warehouse Management]
    Purchasing[Purchasing]
    Sales[Sales]
    Transfer[Stock Transfer - In Development]
    Adjustment[Stock Adjustment - In Development]
    Inventory[Inventory Engine]
    Audit[Audit and Transaction Evidence]
    DB[(PostgreSQL)]

    Client --> API
    API --> Security
    Security --> Catalog
    Security --> Warehouse
    Security --> Purchasing
    Security --> Sales
    Security --> Transfer
    Security --> Adjustment

    Purchasing --> Inventory
    Sales --> Inventory
    Transfer --> Inventory
    Adjustment --> Inventory

    Catalog --> DB
    Warehouse --> DB
    Inventory --> DB
    Inventory --> Audit
    Audit --> DB
```

## Current release

**v0.11.0 — End Business Backend** completes Task 11 with 437 passing tests, 134 business endpoints, 154 v1 handlers, 42 Flyway migrations, 48 application tables, six roles and 76 permissions.

## Reporting and Dashboard

Task 11 adds scoped Inventory and valuation reporting, Purchasing and Sales fulfillment, warehouse and expiry summaries, blind and reviewer Stocktaking views, Dashboard trends, and eight bounded CSV exports. The release retains Flyway V42 and the existing permission registry. [Reporting API](backend/docs/REPORTING_API_DESIGN.md) · [Acceptance](backend/docs/TASK11_FINAL_ACCEPTANCE_REPORT.md) · [Performance](backend/docs/TASK11_PERFORMANCE_REPORT.md) · [Release manifest](backend/docs/TASK11_RELEASE_MANIFEST.md)

The complete Newman suite passed 24 requests and 24 assertions. Broad Dashboard measured 5.00 s median and 5.18 s P95 in the isolated benchmark. Narrow Purchasing increased from 23 to 26 ms. Production hardening and capacity validation remain roadmap work.

## Inventory Integrity

StockFlow WMS enforces the following principles:

- Physical stock cannot become negative.
- Reserved stock cannot exceed physical stock.
- Available stock equals physical stock minus reserved stock.
- Inventory valuation uses Moving Weighted Average.
- Stock movements and posting evidence are immutable.
- Inventory posting is atomic and transactional.
- Duplicate requests cannot produce duplicate economic effects.
- Financial information is protected by dedicated permissions.
- Historical document and conversion information is preserved.

## Project Structure

```text
stockflow-wms/
├── backend/
│   ├── src/
│   │   ├── main/
│   │   └── test/
│   ├── docs/
│   ├── postman/
│   ├── scripts/
│   ├── pom.xml
│   └── mvnw.cmd
├── frontend/
├── docker-compose.yml
├── .gitignore
└── README.md
```

## Getting Started

### Prerequisites

- Java Development Kit 21
- PostgreSQL 16
- Docker Desktop
- Git

### Clone the Repository

```bash
git clone https://github.com/nowaydeptrai/stockflow-wms.git
cd stockflow-wms
```

Repository access is required while the project remains private.

### Database Configuration

Configure the local PostgreSQL database and development environment before starting the backend.

Refer to the development documentation for database credentials, environment configuration, RSA keys, and administrator initialization.

Never commit actual credentials or private keys.

### Run the Backend

From the repository root using PowerShell:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\backend\run-dev.ps1
```

### Health Check

```text
http://localhost:8080/actuator/health
```

Expected response when the application is healthy:

```json
{
  "status": "UP"
}
```

## Testing

Run the complete automated regression suite:

```powershell
cd backend
.\mvnw.cmd clean verify
```

The test suite covers:

- Authentication and authorization.
- Database constraints.
- Business validation.
- Inventory quantity and valuation.
- Transaction rollback.
- Concurrent stock operations.
- Idempotency and replay protection.
- Warehouse access isolation.
- Purchasing and sales integration.

## API Documentation

The backend provides RESTful APIs under:

```text
/api/v1/
```

Technical documentation is available in:

- [Backend Documentation](backend/docs/)
- [Postman Collections](backend/postman/)
- [Development Setup](backend/docs/DEVELOPMENT_SETUP.md)
- [Authorization Matrix](backend/docs/AUTHORIZATION_MATRIX.md)
- [Task 8 Final Acceptance Report](backend/docs/TASK8_FINAL_ACCEPTANCE_REPORT.md)

## Security

Security is integrated into the application architecture through:

- RS256 JWT authentication.
- BCrypt password hashing.
- Refresh token rotation.
- Session revocation.
- Method-level authorization.
- Warehouse-level access control.
- Financial data confidentiality.
- Transactional audit logging.
- Strict request validation.

Public production deployment requires additional infrastructure and security hardening.

## Development Roadmap

- [x] Project Foundation
- [x] Database and Persistence
- [x] Authentication and Authorization
- [x] Master Data Management
- [x] Warehouse and Location Management
- [x] Inventory Core
- [x] Purchasing and Goods Receipt
- [x] Sales Order and Goods Issue
- [x] Stock Transfer and Adjustment
- [x] Operational Completion
- [x] Reporting and Dashboard

## Release History

| Version | Description | Status |
|---|---|---|
| v0.3.0 | Authentication and Authorization | Released |
| v0.4.0 | Master Data Management | Released |
| v0.5.0 | Warehouse and Location Management | Released |
| v0.6.0 | Inventory Core | Released |
| v0.7.0 | Purchasing and Goods Receipt | Released |
| v0.8.0 | Sales Order and Goods Issue | Released |
| v0.9.0 | Stock Transfer and Adjustment | Released |
| v0.10.0 | Operational Completion | Released |
| v0.11.0 | End Business Backend | Released |

v0.10.0 passed final Task 10 acceptance with 408 tests, 124 business endpoints, 144 v1 handlers, Flyway V42, 48 application tables, six roles, and 76 permissions. The complete 19-request Newman run and authenticated verification P104-F623EE63FC58 passed. [Final acceptance](backend/docs/TASK10_FINAL_ACCEPTANCE_REPORT.md) · [Performance](backend/docs/TASK10_PERFORMANCE_REPORT.md) · [Release manifest](backend/docs/TASK10_RELEASE_MANIFEST.md)

## Project Status

StockFlow WMS is under active development.

The backend is being developed and verified incrementally through structured implementation phases, automated regression testing, security audits, concurrency audits, and integration acceptance.

The frontend is not yet considered feature-complete.

## Author

**nowaydeptrai**

- GitHub: [@nowaydeptrai](https://github.com/nowaydeptrai)

---

**StockFlow WMS — Reliable Inventory. Efficient Warehouse Operations.**

## Replacement roadmap


The v1.0.0 launch requires an approved exception process for supplier returns, customer returns, and posted-document reversal, or separate implementation approval. See the [Task 10 implementation report](backend/docs/TASK10_IMPLEMENTATION_REPORT.md).
