package com.nguyentandung.stockflow.wms.transfer.domain;

import com.nguyentandung.stockflow.wms.shared.persistence.BusinessDocument;
import com.nguyentandung.stockflow.wms.warehouse.domain.Warehouse;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Entity
@Table(name = "stock_transfers")
public class StockTransfer extends BusinessDocument {

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_warehouse_id", nullable = false)
    private Warehouse sourceWarehouse;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destination_warehouse_id", nullable = false)
    private Warehouse destinationWarehouse;

    protected StockTransfer() {
    }

    public StockTransfer(String code, Warehouse sourceWarehouse, Warehouse destinationWarehouse) {
        setCode(code);
        this.sourceWarehouse = sourceWarehouse;
        this.destinationWarehouse = destinationWarehouse;
    }
}
