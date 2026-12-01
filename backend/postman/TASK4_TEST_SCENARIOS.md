# Task 4 verification scenarios

| Folder | Main checks |
| --- | --- |
| 00 Health Check | Local backend reports UP |
| 01 Administrator Authentication | Login, account ID 20, authenticated identity |
| 02 Category Management | Root and child creation, tree, parent filter, detail and rename |
| 03 Unit Management | Independent base and pack definitions, pagination and update |
| 04 Unit Conversion Management | Product fixture prerequisites, create and update pair, list/read, direct and reciprocal HALF_UP calculation |
| 05 Product Management | Detail, SKU, category filter and versioned mutation |
| 06 Barcode Management | Multiple definitions, encoded exact match, leading zeros, immutable identifier and price omission |
| 07 Supplier Management | Canonical code, optional contacts, local phone, detail, search and update |
| 08 Customer Management | Independent namespace, international phone, detail, search and update |
| 09 Cross-resource Integration | Protected category, unit and product dependencies, rejection of unapproved global pair |
| 10 Authorization and Pricing Security | Anonymous rejection, viewer pricing omission and write denial, price sort rejected |
| 11 Validation and Optimistic Locking | Category cycle, duplicates, stale unit edit, invalid tracking, barcode identity and ownership |
| 12 Lifecycle and Historical Protection | Conversion retirement, inactive product lookup, dependency checks, independent barcode reactivation, inactive partner reads |
| 13 Verification Cleanup | Deactivate and retire fixture data, revoke sessions and check health |

The scripted flow tests an unapproved global pair on dedicated development units. Approved global fallback, product-specific precedence and real document FK survival are tested in isolated PostgreSQL regression cases. The PowerShell run additionally verifies committed audit rows and inactive fixture state directly in PostgreSQL. [Runner instructions](TASK4_README.md)
