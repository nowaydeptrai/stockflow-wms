package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;

import com.nguyentandung.stockflow.wms.shared.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class StockFlowApplicationTests {

	private final ApplicationContext applicationContext;
	private final JdbcTemplate jdbcTemplate;

	@Autowired
	StockFlowApplicationTests(ApplicationContext applicationContext, JdbcTemplate jdbcTemplate) {
		this.applicationContext = applicationContext;
		this.jdbcTemplate = jdbcTemplate;
	}

	@Test
	void scansExceptionAdviceAndConnectsToPostgres() {
		assertThat(applicationContext.getBeansOfType(GlobalExceptionHandler.class)).hasSize(1);
		assertThat(jdbcTemplate.queryForObject("SELECT current_database()", String.class)).isNotBlank();
	}

}
