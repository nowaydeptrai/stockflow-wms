package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.shared.persistence.DocumentStatus;
import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.springframework.util.MultiValueMap;

public record OrderReportRequest(Family family, Group group, Long warehouse, Long partner, Long product,
                                 DocumentStatus status, DateBasis dateBasis, LocalDate from, LocalDate to,
                                 boolean financial, int limit, String cursor) {
    public enum Family { PURCHASING, SALES }
    public enum Group { ORDER, LINE, WAREHOUSE, SUPPLIER, CUSTOMER }
    public enum DateBasis { CREATED_AT, POSTED_AT }
    private static final ZoneId BUSINESS = ZoneId.of("Asia/Ho_Chi_Minh");

    public static OrderReportRequest parse(Family family, MultiValueMap<String,String> query) {
        String partnerKey = family == Family.PURCHASING ? "supplierId" : "customerId";
        var allowed = new HashSet<>(Set.of("warehouseId","productId","status","dateBasis","from","to",
                "groupBy","includeFinancial","limit","cursor"));
        allowed.add(partnerKey);
        var p = new ReadParameters(query,allowed);
        try {
            var group = p.text("groupBy")==null ? Group.ORDER : Group.valueOf(p.text("groupBy"));
            if ((family==Family.PURCHASING && group==Group.CUSTOMER) || (family==Family.SALES && group==Group.SUPPLIER)) {
                throw ReadParameters.invalid();
            }
            var basis = p.text("dateBasis")==null ? DateBasis.CREATED_AT : DateBasis.valueOf(p.text("dateBasis"));
            var from = p.date("from");
            var to = p.date("to");
            if ((from==null)!=(to==null) || (basis==DateBasis.POSTED_AT && from==null)
                    || (from!=null && (!from.isBefore(to) || ChronoUnit.DAYS.between(from,to)>366))) {
                throw ReadParameters.invalid();
            }
            return new OrderReportRequest(family,group,p.identifier("warehouseId"),p.identifier(partnerKey),
                    p.identifier("productId"),p.text("status")==null ? null : DocumentStatus.valueOf(p.text("status")),
                    basis,from,to,p.flag("includeFinancial"),p.limit(),p.text("cursor"));
        } catch (IllegalArgumentException ex) {
            throw ReadParameters.invalid();
        }
    }

    public OffsetDateTime start() { return from==null ? null : from.atStartOfDay(BUSINESS).toOffsetDateTime(); }
    public OffsetDateTime end() { return to==null ? null : to.atStartOfDay(BUSINESS).toOffsetDateTime(); }

    public ReportRequest.Key boundary() { return ReportRequest.boundary(cursor,signature()); }
    public String encode(ReportRequest.Key key) { return ReportRequest.encode(key,signature()); }

    private String signature() {
        return ReportRequest.fingerprint(Arrays.asList(family,group,warehouse,partner,product,status,dateBasis,from,to,financial).toString());
    }
}
