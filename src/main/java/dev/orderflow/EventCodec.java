package dev.orderflow;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
record EventCodec(ObjectMapper mapper) {
    String encode(OrderEvent event) {
        try {
            return mapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize order", e);
        }
    }

    OrderEvent decode(String json) {
        try {
            return mapper.readValue(json, OrderEvent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid order event", e);
        }
    }
}
