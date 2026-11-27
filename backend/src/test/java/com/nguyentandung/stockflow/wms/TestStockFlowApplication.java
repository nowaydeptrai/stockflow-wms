package com.nguyentandung.stockflow.wms;

import org.springframework.boot.SpringApplication;

public class TestStockFlowApplication {

	public static void main(String[] args) {
		SpringApplication.from(StockFlowApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
