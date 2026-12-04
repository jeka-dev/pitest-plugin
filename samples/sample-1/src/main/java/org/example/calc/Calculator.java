package org.example.calc;

public class Calculator {

    public int add(int a, int b) {
        return a + b;
    }

    public int max(int a, int b) {
        return a >= b ? a : b;
    }

    public boolean isPositive(int value) {
        return value > 0;
    }

}
