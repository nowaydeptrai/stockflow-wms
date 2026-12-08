package com.nguyentandung.stockflow.wms.reporting.application;

import com.nguyentandung.stockflow.wms.inventory.domain.MovementType;
import com.nguyentandung.stockflow.wms.shared.request.ReadParameters;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import org.springframework.util.MultiValueMap;

public record ReportRequest(Kind kind, Group group, Long warehouse, Long product, String sku, Long category,
                            Long location, Long batch, Availability availability, MovementType movementType,
                            Direction direction, OffsetDateTime from, OffsetDateTime before, boolean financial,
                            int limit, String cursor) {
    public enum Kind { QUANTITIES, VALUATIONS, MOVEMENTS }
    public enum Group { PRODUCT, WAREHOUSE, DETAIL }
    public enum Availability { AVAILABLE, UNAVAILABLE }
    public enum Direction { IN, OUT }

    public static ReportRequest parse(Kind kind, MultiValueMap<String, String> query) {
        var allowed = new HashSet<>(Set.of("warehouseId","productId","groupBy","limit","cursor"));
        switch (kind) {
            case QUANTITIES -> allowed.addAll(Set.of("sku","categoryId","locationId","batchId","availabilityStatus"));
            case VALUATIONS -> allowed.add("sku");
            case MOVEMENTS -> allowed.addAll(Set.of("locationId","batchId","movementType","direction",
                    "postedFrom","postedBefore","includeFinancial"));
        }
        var p = new ReadParameters(query, allowed);
        Long product = p.identifier("productId");
        String sku = p.text("sku");
        if (sku != null && (product != null || !sku.matches("[A-Za-z0-9._-]{1,80}"))) {
            throw ReadParameters.invalid();
        }
        Group group = option(Group.class, p.text("groupBy"));
        if (group == null) {
            group = kind == Kind.MOVEMENTS ? Group.DETAIL : Group.PRODUCT;
        }
        if (kind != Kind.MOVEMENTS && group == Group.DETAIL) {
            throw ReadParameters.invalid();
        }
        var from = p.timestamp("postedFrom");
        var before = p.timestamp("postedBefore");
        if (kind == Kind.MOVEMENTS && (from == null || before == null || !from.isBefore(before)
                || Duration.between(from, before).compareTo(Duration.ofDays(90)) > 0)) {
            throw ReadParameters.invalid();
        }
        return new ReportRequest(kind, group, p.identifier("warehouseId"), product, sku, p.identifier("categoryId"),
                p.identifier("locationId"), p.identifier("batchId"), option(Availability.class, p.text("availabilityStatus")),
                option(MovementType.class, p.text("movementType")), option(Direction.class, p.text("direction")),
                from, before, p.flag("includeFinancial"), p.limit(), p.text("cursor"));
    }

    private static <E extends Enum<E>> E option(Class<E> type, String value) {
        try {
            return value == null ? null : Enum.valueOf(type, value);
        } catch (IllegalArgumentException ex) {
            throw ReadParameters.invalid();
        }
    }

    public record Key(long first, long second, long third) {}

    public Key boundary() { return boundary(cursor, fingerprint()); }

    static Key boundary(String cursor, String fingerprint) {
        if (cursor == null) {
            return null;
        }
        if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+")) {
            throw ReadParameters.invalid();
        }
        try {
            var parts = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split(":", -1);
            if (parts.length == 4 && parts[0].equals(fingerprint)) {
                Key key = new Key(Long.parseLong(parts[1]), Long.parseLong(parts[2]), Long.parseLong(parts[3]));
                if (cursor.equals(encode(key, fingerprint))) {
                    return key;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Malformed boundaries share the same validation response.
        }
        throw ReadParameters.invalid();
    }

    public String encode(Key key) { return encode(key, fingerprint()); }

    static String encode(Key key, String fingerprint) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (fingerprint + ":" + key.first + ":" + key.second + ":" + key.third).getBytes(StandardCharsets.UTF_8));
    }

    private String fingerprint() {
        String skuSelector = sku == null ? null : "sku=" + sku.toLowerCase(java.util.Locale.ROOT);
        String filter = java.util.Arrays.asList(kind, group, warehouse, product, skuSelector, category, location, batch,
                availability, movementType, direction, from == null ? null : from.toInstant(),
                before == null ? null : before.toInstant(), financial).toString();
        return fingerprint(filter);
    }

    static String fingerprint(String filter) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(filter.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
