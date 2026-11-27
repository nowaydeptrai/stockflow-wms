package com.nguyentandung.stockflow.wms.repository.inventory;

import com.nguyentandung.stockflow.wms.entity.inventory.StockReservation;
import com.nguyentandung.stockflow.wms.enums.inventory.ReservationStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {

    List<StockReservation> findByStockBalance_IdAndStatus(long stockBalanceId, ReservationStatus status);

    default List<StockReservation> findActiveByStockBalanceId(long stockBalanceId) {
        return findByStockBalance_IdAndStatus(stockBalanceId, ReservationStatus.ACTIVE);
    }
}
