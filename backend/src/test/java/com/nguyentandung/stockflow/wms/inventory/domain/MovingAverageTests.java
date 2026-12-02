package com.nguyentandung.stockflow.wms.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nguyentandung.stockflow.wms.shared.exception.BusinessException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class MovingAverageTests {
    @Test
    void carriesResidualAndConsumesItExactlyAtFullDepletion() {
        var issue = MovingAverage.issue(new BigDecimal("3"), new BigDecimal("1"), BigDecimal.ONE);
        assertThat(issue.ledgerCost()).isEqualTo(new BigDecimal("0.333333"));
        assertThat(issue.delta()).isEqualTo(new BigDecimal("-0.333333333333"));
        assertThat(issue.value()).isEqualTo(new BigDecimal("0.666666666667"));
        var finalIssue = MovingAverage.issue(issue.quantity(), issue.value(), new BigDecimal("2"));
        assertThat(finalIssue.quantity()).isZero();
        assertThat(finalIssue.value()).isZero();
        assertThat(finalIssue.delta()).isEqualTo(new BigDecimal("-0.666666666667"));
        assertThat(MovingAverage.average(finalIssue.quantity(), finalIssue.value()))
                .isEqualTo(new BigDecimal("0.000000"));
    }

    @Test
    void receiptPreservesTwelveDecimalProductAndRejectsInvalidMoney() {
        var receipt = MovingAverage.receipt(BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("0.123456"),
                new BigDecimal("1.234567"));
        assertThat(receipt.value()).isEqualTo(new BigDecimal("0.152414703552"));
        assertThatThrownBy(() -> MovingAverage.receipt(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE, BigDecimal.ZERO))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> MovingAverage.receipt(BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ONE, new BigDecimal("100000000000000")))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void roundsSubQuantumIssueValueWithoutLosingResidualAndRejectsPoolOverflow() {
        var issue = MovingAverage.issue(new BigDecimal("1000000.000000"), new BigDecimal("0.000000000001"),
                new BigDecimal("0.000001"));
        assertThat(issue.delta()).isEqualTo(new BigDecimal("0.000000000000"));
        assertThat(issue.quantity()).isEqualTo(new BigDecimal("999999.999999"));
        assertThat(issue.value()).isEqualTo(new BigDecimal("0.000000000001"));
        assertThat(MovingAverage.issue(issue.quantity(), issue.value(), issue.quantity()).delta())
                .isEqualTo(new BigDecimal("-0.000000000001"));
        assertThatThrownBy(() -> MovingAverage.receipt(BigDecimal.ONE,
                new BigDecimal("9999999999999999999999999999.999999999999"), BigDecimal.ONE, BigDecimal.ONE))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> MovingAverage.receipt(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.ONE.negate())).isInstanceOf(BusinessException.class);
    }
}
