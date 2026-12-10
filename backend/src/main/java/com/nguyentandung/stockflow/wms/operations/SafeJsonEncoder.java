package com.nguyentandung.stockflow.wms.operations;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.encoder.EncoderBase;

/** Positive field allowlist: arbitrary messages, arguments, MDC and stack traces
 * cannot serialize customer data or credentials into production console logs. */
public final class SafeJsonEncoder extends EncoderBase<ILoggingEvent> {
    @Override public byte[] headerBytes() { return new byte[0]; }
    @Override public byte[] footerBytes() { return new byte[0]; }
    @Override public byte[] encode(ILoggingEvent event) {
        Map<String, String> mdc = event.getMDCPropertyMap();
        StringBuilder json = new StringBuilder("{\"time\":\"")
                .append(Instant.ofEpochMilli(event.getTimeStamp())).append("\",\"service\":\"backend\",\"level\":\"")
                .append(event.getLevel()).append("\",\"event\":\"")
                .append("request_completed".equals(event.getMessage()) ? "request_completed" : "application_event")
                .append('"');
        field(json, "logger", event.getLoggerName(), "[A-Za-z0-9_.$-]{1,160}");
        field(json, "request_id", mdc.get("ops.request_id"), "[a-f0-9]{32}");
        field(json, "method", mdc.get("ops.method"), "GET|HEAD|POST|PUT|PATCH|DELETE|OPTIONS|OTHER");
        field(json, "category", mdc.get("ops.category"), "browser_auth|authentication|business|other");
        field(json, "status", mdc.get("ops.status"), "[1-5][0-9]{2}");
        field(json, "duration_ms", mdc.get("ops.duration_ms"), "[0-9]{1,12}");
        if (event.getThrowableProxy() != null) {
            field(json, "exception", event.getThrowableProxy().getClassName(), "[A-Za-z0-9_.$]{1,160}");
        }
        return json.append("}\n").toString().getBytes(StandardCharsets.UTF_8);
    }
    private static void field(StringBuilder json, String name, String value, String pattern) {
        if (value != null && value.matches(pattern)) json.append(",\"").append(name).append("\":\"").append(value).append('"');
    }
}
