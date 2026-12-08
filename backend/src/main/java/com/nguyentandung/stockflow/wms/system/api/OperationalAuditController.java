package com.nguyentandung.stockflow.wms.system.api;

import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.system.application.OperationalAuditQuery;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/operational-audit")
class OperationalAuditController {
    private final OperationalAuditQuery query;

    OperationalAuditController(OperationalAuditQuery query) {
        this.query = query;
    }

    @GetMapping
    ApiResponse<OperationalAuditQuery.Page> list(@RequestParam MultiValueMap<String, String> queryParameters) {
        var parameters = new ReadParameters(queryParameters, Set.of(
                "actorId", "action", "entityType", "entityId", "warehouseId", "from", "to", "beforeId", "limit"));
        return ApiResponse.success("Success", query.list(OperationalAuditQuery.Filter.parse(parameters)));
    }
}
