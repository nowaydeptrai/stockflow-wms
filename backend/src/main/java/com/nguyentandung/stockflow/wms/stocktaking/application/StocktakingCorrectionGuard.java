package com.nguyentandung.stockflow.wms.stocktaking.application;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class StocktakingCorrectionGuard {
    private final JdbcClient jdbc;

    public StocktakingCorrectionGuard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void requireUnlinkedLines(long adjustmentId) {
        if (jdbc.sql("SELECT EXISTS (SELECT 1 FROM stocktaking_corrections WHERE adjustment_id=:id)")
                .param("id", adjustmentId).query(Boolean.class).single()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Linked count adjustment lines are immutable");
        }
    }

    /** Called under the existing warehouse and adjustment locks, before any economic write. */
    public void requireCurrentObservation(long adjustmentId) {
        boolean stale = jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM stocktaking_corrections k
                    WHERE k.adjustment_id=:id AND NOT stocktaking_observation_current(k.coordinate_id)
                )
                """).param("id", adjustmentId).query(Boolean.class).single();
        if (stale) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Count evidence is stale. Recount required");
        }
    }
}
