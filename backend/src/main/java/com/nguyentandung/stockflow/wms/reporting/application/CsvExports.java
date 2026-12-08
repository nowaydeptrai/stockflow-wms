package com.nguyentandung.stockflow.wms.reporting.application;

import static com.nguyentandung.stockflow.wms.reporting.application.ReportReadMode.EXPORT;

import com.nguyentandung.stockflow.wms.reporting.application.CsvTable.Column;
import com.nguyentandung.stockflow.wms.reporting.application.InventoryReportModels.*;
import com.nguyentandung.stockflow.wms.reporting.application.OperationsReportModels.*;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReports.Money;
import com.nguyentandung.stockflow.wms.reporting.application.OrderReports.Row;
import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionTimedOutException;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.MultiValueMap;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 20)
public class CsvExports {
    public record File(String filename, byte[] bytes) {}

    private final InventoryReports inventory;
    private final OrderReports orders;
    private final OperationsReports operations;

    public CsvExports(InventoryReports inventory, OrderReports orders, OperationsReports operations) {
        this.inventory = inventory;
        this.orders = orders;
        this.operations = operations;
    }

    public File read(String report, MultiValueMap<String, String> filters) {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        if (filters.containsKey("cursor") || filters.containsKey("limit")) throw ReadParameters.invalid();
        try {
            byte[] bytes = switch (report) {
                case "inventory-quantities" -> quantities(filters,deadline);
                case "inventory-valuations" -> valuations(filters,deadline);
                case "inventory-movements" -> movements(filters,deadline);
                case "purchasing" -> orderRows(OrderReportRequest.Family.PURCHASING,filters,deadline);
                case "sales" -> orderRows(OrderReportRequest.Family.SALES,filters,deadline);
                case "warehouses" -> warehouses(filters,deadline);
                case "batches" -> batches(filters,deadline);
                case "stocktaking" -> stocktaking(filters,deadline);
                default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND,"CSV report not found");
            };
            return new File(report + ".csv",bytes);
        } catch (TransactionTimedOutException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"CSV export timed out");
        }
    }

    private byte[] quantities(MultiValueMap<String,String> filters,long deadline) {
        var request = ReportRequest.parse(ReportRequest.Kind.QUANTITIES,filters);
        List<Quantity> rows = inventory.quantities(request, EXPORT).rows();
        List<Column<Quantity>> columns = request.group()==ReportRequest.Group.WAREHOUSE
                ? List.of(col("warehouseId",Quantity::warehouseId),col("stockedSkuCount",Quantity::stockedSkuCount),
                        col("evidence",Quantity::evidence))
                : List.of(col("warehouseId",Quantity::warehouseId),col("productId",Quantity::productId),
                        col("baseUnitId",Quantity::baseUnitId),col("physical",Quantity::physical),
                        col("reserved",Quantity::reserved),col("available",Quantity::available),col("evidence",Quantity::evidence));
        return CsvTable.encode(rows,columns,deadline);
    }

    private byte[] valuations(MultiValueMap<String,String> filters,long deadline) {
        var request = ReportRequest.parse(ReportRequest.Kind.VALUATIONS,filters);
        List<Valuation> rows = inventory.valuations(request, EXPORT).rows();
        var columns = new ArrayList<Column<Valuation>>();
        columns.add(col("warehouseId",Valuation::warehouseId));
        if (request.group()==ReportRequest.Group.PRODUCT) {
            columns.addAll(List.of(col("productId",Valuation::productId),col("physical",Valuation::physical),
                    col("averageCost",row -> decimal(row.averageCost()))));
        }
        columns.addAll(List.of(col("inventoryValue",row -> decimal(row.inventoryValue())),col("currency",Valuation::currency),
                col("missingPools",Valuation::missingPools),col("discrepancies",Valuation::discrepancies),
                col("evidence",Valuation::evidence)));
        return CsvTable.encode(rows,columns,deadline);
    }

    private byte[] movements(MultiValueMap<String,String> filters,long deadline) {
        var request = ReportRequest.parse(ReportRequest.Kind.MOVEMENTS,filters);
        List<Movement> rows = inventory.movements(request, EXPORT).rows();
        var columns = new ArrayList<Column<Movement>>();
        columns.add(col("warehouseId",Movement::warehouseId));
        if (request.group()!=ReportRequest.Group.WAREHOUSE) {
            columns.addAll(List.of(col("productId",Movement::productId),col("baseUnitId",Movement::baseUnitId),
                    col("signedQuantity",Movement::signedQuantity)));
        }
        if (request.group()==ReportRequest.Group.DETAIL) {
            columns.addAll(List.of(col("movementId",Movement::movementId),col("locationId",Movement::locationId),
                    col("batchId",Movement::batchId),col("movementType",Movement::movementType),col("postedAt",Movement::postedAt)));
            if (rows.stream().anyMatch(row -> row.sourceType()!=null)) {
                columns.addAll(List.of(col("sourceType",Movement::sourceType),col("sourceId",Movement::sourceId),
                        col("sourceLineId",Movement::sourceLineId)));
            }
        }
        columns.addAll(List.of(col("movementCount",Movement::movementCount),col("evidence",Movement::evidence)));
        if (rows.stream().anyMatch(row -> row.financialEvidence()!=null)) {
            columns.addAll(List.of(col("valueDelta",row -> decimal(row.valueDelta())),col("currency",Movement::currency),
                    col("financialEvidence",Movement::financialEvidence)));
        }
        return CsvTable.encode(rows,columns,deadline);
    }

    private byte[] orderRows(OrderReportRequest.Family family,MultiValueMap<String,String> filters,long deadline) {
        var request = OrderReportRequest.parse(family,filters);
        var rows = orders.list(request, EXPORT).rows();
        var columns = new ArrayList<Column<Row>>();
        columns.add(col("warehouseId",Row::warehouseId));
        switch (request.group()) {
            case SUPPLIER -> columns.add(col("supplierId",Row::supplierId));
            case CUSTOMER -> columns.add(col("customerId",Row::customerId));
            case ORDER -> columns.addAll(List.of(col("orderId",Row::orderId),col("status",Row::status)));
            case LINE -> {
                columns.addAll(List.of(col("orderId",Row::orderId),col("lineId",Row::lineId),col("productId",Row::productId),
                        col("baseUnitId",Row::baseUnitId),col("status",Row::status),col("ordered",Row::ordered),
                        col("posted",Row::posted),col("outstanding",Row::outstanding)));
                if (family==OrderReportRequest.Family.SALES) {
                    columns.addAll(List.of(col("reserved",Row::reserved),col("allocationCapacity",Row::allocationCapacity)));
                }
            }
            case WAREHOUSE -> { }
        }
        if (request.group()!=OrderReportRequest.Group.LINE) {
            columns.addAll(List.of(col("orders",Row::orders),col("openOrders",Row::openOrders),
                    col("partialOrders",Row::partialOrders),col("completedOrders",Row::completedOrders),
                    col("cancelledOrders",Row::cancelledOrders)));
        }
        columns.add(col("evidence",Row::evidence));
        addMoney(columns,rows,"commercial",Row::commercial);
        addMoney(columns,rows,"postingValue",Row::postingValue);
        return CsvTable.encode(rows,columns,deadline);
    }

    private static void addMoney(List<Column<Row>> columns,List<Row> rows,String prefix,Function<Row,Money> project) {
        if (rows.stream().map(project).noneMatch(java.util.Objects::nonNull)) return;
        columns.addAll(List.of(col(prefix+"Currency",row -> nullable(project.apply(row),Money::currency)),
                col(prefix+"Amount",row -> decimal(nullable(project.apply(row),Money::amount))),
                col(prefix+"Evidence",row -> nullable(project.apply(row),Money::evidence))));
    }

    private byte[] warehouses(MultiValueMap<String,String> filters,long deadline) {
        var request = OperationsReportRequest.parse(OperationsReportRequest.Kind.WAREHOUSE,filters);
        var rows = operations.warehouses(request, EXPORT).rows();
        var columns = new ArrayList<Column<Warehouse>>();
        columns.add(col("warehouseId",Warehouse::warehouseId));
        if (request.group()==OperationsReportRequest.Group.PRODUCT) {
            columns.addAll(List.of(col("productId",Warehouse::productId),col("baseUnitId",Warehouse::baseUnitId),
                    col("productStatus",Warehouse::productStatus),col("physical",Warehouse::physical),
                    col("reserved",Warehouse::reserved),col("available",Warehouse::available)));
        } else {
            columns.add(col("stockedSkuCount",Warehouse::stockedSkuCount));
            if (rows.stream().anyMatch(row -> row.locations()!=null)) {
                columns.addAll(List.of(col("locations",Warehouse::locations),col("inactiveLocations",Warehouse::inactiveLocations)));
            }
        }
        return CsvTable.encode(rows,columns,deadline);
    }

    private byte[] batches(MultiValueMap<String,String> filters,long deadline) {
        var request = OperationsReportRequest.parse(OperationsReportRequest.Kind.BATCH,filters);
        var rows = operations.batches(request, EXPORT).rows();
        return CsvTable.encode(rows,List.of(col("warehouseId",Batch::warehouseId),col("productId",Batch::productId),
                col("batchId",Batch::batchId),col("baseUnitId",Batch::baseUnitId),col("productStatus",Batch::productStatus),
                col("businessDate",Batch::businessDate),col("expiresOn",Batch::expiresOn),col("expiryStatus",Batch::expiryStatus),
                col("zeroStock",Batch::zeroStock),col("physical",Batch::physical),col("reserved",Batch::reserved),
                col("available",Batch::available)),deadline);
    }

    private byte[] stocktaking(MultiValueMap<String,String> filters,long deadline) {
        var request = OperationsReportRequest.parse(OperationsReportRequest.Kind.STOCKTAKING,filters);
        var rows = operations.stocktaking(request, EXPORT).rows();
        var columns = new ArrayList<Column<Count>>();
        columns.add(col("warehouseId",Count::warehouseId));
        if (request.group()!=OperationsReportRequest.Group.WAREHOUSE) {
            columns.addAll(List.of(col("sessionId",Count::sessionId),col("mode",Count::mode),col("status",Count::status)));
        }
        if (request.group()==OperationsReportRequest.Group.COORDINATE) {
            columns.addAll(List.of(col("coordinateId",Count::coordinateId),col("locationId",Count::locationId),
                    col("productId",Count::productId),col("baseUnitId",Count::baseUnitId),col("batchId",Count::batchId),
                    col("observationStatus",Count::observationStatus),col("observedQuantity",Count::observedQuantity)));
            if (request.variance()) {
                columns.addAll(List.of(col("previousCoordinateId",Count::previousCoordinateId),
                        col("expectedQuantity",Count::expectedQuantity),col("reviewedVariance",Count::reviewedVariance),
                        col("varianceStatus",Count::varianceStatus)));
            }
        } else {
            columns.addAll(List.of(col("sessions",row -> row.progress().sessions()),
                    col("openSessions",row -> row.progress().openSessions()),
                    col("completedSessions",row -> row.progress().completedSessions()),
                    col("cancelledSessions",row -> row.progress().cancelledSessions()),
                    col("coordinates",row -> row.progress().coordinates()),col("observed",row -> row.progress().observed()),
                    col("countedZero",row -> row.progress().countedZero()),col("uncounted",row -> row.progress().uncounted()),
                    col("expiredUnobserved",row -> row.progress().expiredUnobserved())));
            if (request.variance()) {
                columns.addAll(List.of(col("priorAttempts",row -> row.variance().priorAttempts()),
                        col("staleObservations",row -> row.variance().staleObservations()),
                        col("unreviewedObservations",row -> row.variance().unreviewedObservations()),
                        col("zeroVariance",row -> row.variance().zero()),col("nonzeroVariance",row -> row.variance().nonzero())));
            }
        }
        if (request.corrections()) {
            columns.addAll(List.of(col("pendingCorrections",row -> row.corrections().pending()),
                    col("completedCorrections",row -> row.corrections().completed()),
                    col("cancelledCorrections",row -> row.corrections().cancelled()),
                    col("replacedCorrections",row -> row.corrections().replaced()),
                    col("outstandingCorrections",row -> row.corrections().outstanding()),
                    col("unverifiedCorrections",row -> row.corrections().unverified())));
        }
        return CsvTable.encode(rows,columns,deadline);
    }

    private static <T> Column<T> col(String header,Function<T,?> value) {
        return new Column<>(header,value);
    }

    private static <T,R> R nullable(T value,Function<T,R> extract) {
        return value==null ? null : extract.apply(value);
    }

    private static BigDecimal decimal(String value) {
        return value==null ? null : new BigDecimal(value);
    }
}
