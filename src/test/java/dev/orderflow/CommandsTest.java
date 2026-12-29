package dev.orderflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class CommandsTest {
    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 21, Integer.MAX_VALUE})
    void rejectsInvalidQuantities(int quantity) {
        assertThrows(ResponseStatusException.class, () -> new Commands.Place("Matcha", quantity).total());
    }

    @Test
    void calculatesCentsAtBoundaries() {
        assertEquals(280, new Commands.Place("Espresso", 1).total());
        assertEquals(9600, new Commands.Place("Matcha", 20).total());
    }

    @Test
    void requiresCatalogItem() {
        assertThrows(ResponseStatusException.class, () -> new Commands.Place("Tea", 1).total());
        assertThrows(ResponseStatusException.class, () -> new Commands.Place(null, 1).total());
    }
}
