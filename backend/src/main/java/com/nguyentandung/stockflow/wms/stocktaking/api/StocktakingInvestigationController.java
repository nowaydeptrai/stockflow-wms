package com.nguyentandung.stockflow.wms.stocktaking.api;

import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import com.nguyentandung.stockflow.wms.shared.response.ApiResponse;
import com.nguyentandung.stockflow.wms.stocktaking.application.StocktakingInvestigation;
import java.util.Set;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(StocktakingController.PATH)
class StocktakingInvestigationController {
    private final StocktakingInvestigation investigation;

    StocktakingInvestigationController(StocktakingInvestigation investigation) {
        this.investigation = investigation;
    }

    @GetMapping("/{id}/investigation")
    ApiResponse<StocktakingInvestigation.Result> get(@PathVariable String id,
                                                     @RequestParam MultiValueMap<String, String> query) {
        var filters = new ReadParameters(query, Set.of("afterAttempt", "afterCorrection", "limit", "showExpected"));
        return ApiResponse.success("Success", investigation.get(ReadParameters.positiveIdentifier(id),
                filters.identifier("afterAttempt"), filters.identifier("afterCorrection"),
                filters.limit(), filters.flag("showExpected")));
    }
}
