package com.nguyentandung.stockflow.wms.reporting.infrastructure;

import com.nguyentandung.stockflow.wms.reporting.application.ReportRequest.Key;
import java.util.Map;

final class ReportQueryPage {
    private ReportQueryPage() {}

    static String finish(StringBuilder sql, Map<String,Object> args, Key cursor, int limit, boolean descending) {
        String direction = descending ? " DESC" : " ASC";
        if (cursor != null) {
            sql.append(" WHERE (k1,k2,k3)").append(descending ? "<" : ">").append("(:k1,:k2,:k3)");
            args.put("k1",cursor.first());
            args.put("k2",cursor.second());
            args.put("k3",cursor.third());
        }
        args.put("limit",limit+1);
        return sql.append(" ORDER BY k1").append(direction).append(",k2").append(direction).append(",k3")
                .append(direction).append(" LIMIT :limit").toString();
    }
}
