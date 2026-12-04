package org.example.calc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CalculatorTest {

    private final Calculator calculator = new Calculator();

    @Test
    void add() {
        assertEquals(5, calculator.add(2, 3));
    }

    @Test
    void max() {
        assertEquals(3, calculator.max(2, 3));
        assertEquals(3, calculator.max(3, 2));
    }

    // Value 0 is not tested: PIT finds that changing '>' into '>=' goes unnoticed.
    @Test
    void isPositive() {
        assertTrue(calculator.isPositive(4));
        assertFalse(calculator.isPositive(-4));
    }

}
