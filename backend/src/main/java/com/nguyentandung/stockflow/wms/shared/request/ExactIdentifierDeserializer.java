package com.nguyentandung.stockflow.wms.shared.request;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

public final class ExactIdentifierDeserializer extends ValueDeserializer<Long> {
    @Override
    public Long deserialize(JsonParser parser, DeserializationContext context) {
        if (parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            return parser.getLongValue();
        }
        if (parser.hasToken(JsonToken.VALUE_STRING)) {
            try {
                return Long.valueOf(parser.getString().trim());
            } catch (NumberFormatException ignored) {
                return context.reportInputMismatch(Long.class, "Expected an exact integer identifier");
            }
        }
        return context.reportInputMismatch(Long.class, "Expected an exact integer identifier");
    }
}
