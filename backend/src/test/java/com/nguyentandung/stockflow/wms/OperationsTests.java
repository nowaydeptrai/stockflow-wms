package com.nguyentandung.stockflow.wms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import com.nguyentandung.stockflow.wms.operations.OperationsConfiguration;
import com.nguyentandung.stockflow.wms.operations.RequestObservationFilter;
import com.nguyentandung.stockflow.wms.operations.SafeJsonEncoder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class OperationsTests {
    @AfterEach void clear() { MDC.clear(); }
    @Test void encoderDropsMessagesArgumentsUnknownMdcAndExceptionMessages() {
        var event = new LoggingEvent();
        event.setTimeStamp(0); event.setLevel(Level.ERROR); event.setLoggerName("safe.logger");
        event.setMessage("private password cookie account amount private-key-value");
        event.setArgumentArray(new Object[] {"private-argument"});
        event.setMDCPropertyMap(Map.of("secret", "private-mdc", "ops.request_id", "bad\nprivate-value"));
        event.setThrowableProxy(new ThrowableProxy(new IllegalArgumentException("private-exception")));
        String json = new String(new SafeJsonEncoder().encode(event), StandardCharsets.UTF_8);
        assertThat(json).startsWith("{").endsWith("}\n").contains("java.lang.IllegalArgumentException")
                .doesNotContain("private", "password", "cookie", "account", "amount", "bad", "request_id");
    }
    @Test void onlyBoundedOperationalFieldsSerialize() {
        var event = new LoggingEvent();event.setTimeStamp(0);event.setLevel(Level.INFO);event.setLoggerName("ops");event.setMessage("request_completed");
        event.setMDCPropertyMap(Map.of("ops.request_id", "a".repeat(32),"ops.method","GET","ops.category","business","ops.status","401","ops.duration_ms","12"));
        assertThat(new String(new SafeJsonEncoder().encode(event),StandardCharsets.UTF_8))
                .contains("\"status\":\"401\"", "\"request_id\":\""+"a".repeat(32)+"\"", "\"duration_ms\":\"12\"");
    }
    @Test void validCorrelationPreservedWithoutReadingSensitiveInputs() throws Exception {
        var request = new MockHttpServletRequest("POST","/api/v1/auth/browser/login");request.setLocalPort(8080);
        request.addHeader("X-Request-ID","b".repeat(32));request.addHeader("Cookie","private-cookie");
        request.setQueryString("password=private-query");request.setContent("private-body".getBytes(StandardCharsets.UTF_8));
        var response=new MockHttpServletResponse();MDC.put("caller","previous");
        new RequestObservationFilter().doFilter(request,response,(req,res)->{
            assertThat(MDC.get("ops.request_id")).isEqualTo("b".repeat(32));response.setStatus(401);
        });
        assertThat(response.getHeader("X-Request-ID")).isEqualTo("b".repeat(32));
        assertThat(MDC.get("ops.request_id")).isNull();assertThat(MDC.get("caller")).isEqualTo("previous");
    }
    @Test void hostileCorrelationReplacedAndMdcClearedOnFailure() {
        var request=new MockHttpServletRequest("GET","/api/private-person");request.setLocalPort(8080);request.addHeader("X-Request-ID","private\ninvalid");
        var response=new MockHttpServletResponse();
        assertThatThrownBy(()->new RequestObservationFilter().doFilter(request,response,(req,res)->{throw new IllegalStateException("private-error");})).isInstanceOf(IllegalStateException.class);
        assertThat(response.getHeader("X-Request-ID")).matches("[a-f0-9]{32}");assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
    }
    @Test void managementPollDoesNotCreateAccessEvents() throws Exception {
        var request=new MockHttpServletRequest("GET","/actuator/metrics");request.setLocalPort(9090);var response=new MockHttpServletResponse();
        new RequestObservationFilter().doFilter(request,response,(req,res)->assertThat(MDC.get("ops.request_id")).isNull());
        assertThat(response.getHeader("X-Request-ID")).isNull();
    }
    @Test void metricsCardinalityAndSelfObservationAreBounded() {
        var registry=new SimpleMeterRegistry();var config=new OperationsConfiguration();
        registry.config().meterFilter(config.excludeManagementTraffic()).meterFilter(config.boundHttpUriTags());
        for(int i=0;i<110;i++) registry.timer("http.server.requests","uri","/test/"+i).record(java.time.Duration.ofMillis(1));
        registry.timer("http.server.requests","uri","/actuator/metrics/{name}").record(java.time.Duration.ofMillis(1));
        assertThat(registry.getMeters()).hasSize(100);registry.close();
    }
}
