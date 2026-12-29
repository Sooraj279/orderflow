package dev.orderflow;

import java.util.UUID;

// A full snapshot lets the view ignore a late event with a lower version.
public record OrderEvent(UUID eventId, UUID id, int version, String product,
                         int quantity, int cents, String status, long changed) {}
