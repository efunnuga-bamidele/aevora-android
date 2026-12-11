package org.aevora.pocket.tools;

import java.math.BigDecimal;
import java.math.MathContext;

/**
 * Safe arithmetic: numbers, + - * / ^ % (remainder), the symbols × ÷ −, parentheses and sqrt().
 * A hand-written recursive-descent parser; nothing is ever compiled or executed.
 */
public final class Calculator {
    public static final int MAX_LENGTH = 200;
    private static final int MAX_DEPTH = 50;

    public static final class CalcException extends Exception {
        public CalcException(String message) { super(message); }
    }

    private final String s;
    private int pos;
    private int depth;

    private Calculator(String s) { this.s = s; }

    public static double evaluate(String expression) throws CalcException {
        if (expression == null || expression.trim().isEmpty()) throw new CalcException("The expression is empty");
        if (expression.length() > MAX_LENGTH) throw new CalcException("The expression is too long");
        String normal = expression.replace('×', '*').replace('÷', '/').replace('−', '-');
        Calculator c = new Calculator(normal);
        double value = c.sum();
        c.skip();
        if (c.pos < normal.length()) throw new CalcException("Unexpected '" + normal.charAt(c.pos) + "'");
        if (Double.isNaN(value) || Double.isInfinite(value)) throw new CalcException("The result is too large");
        return value;
    }

    /** Whole numbers without a decimal point; others to 12 significant figures. */
    public static String format(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) return Long.toString((long) value);
        return new BigDecimal(value).round(new MathContext(12)).stripTrailingZeros().toPlainString();
    }

    private void skip() { while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++; }

    private boolean eat(char c) {
        skip();
        if (pos < s.length() && s.charAt(pos) == c) { pos++; return true; }
        return false;
    }

    private double sum() throws CalcException {
        double v = product();
        while (true) {
            if (eat('+')) v += product();
            else if (eat('-')) v -= product();
            else return v;
        }
    }

    private double product() throws CalcException {
        double v = unary();
        while (true) {
            if (eat('*')) v *= unary();
            else if (eat('/')) { double d = unary(); if (d == 0) throw new CalcException("Division by zero"); v /= d; }
            else if (eat('%')) { double d = unary(); if (d == 0) throw new CalcException("Division by zero"); v %= d; }
            else return v;
        }
    }

    private double unary() throws CalcException {
        if (++depth > MAX_DEPTH) throw new CalcException("The expression is nested too deeply");
        try {
            if (eat('-')) return -unary();
            if (eat('+')) return unary();
            double base = primary();
            if (eat('^')) return Math.pow(base, unary());
            return base;
        } finally { depth--; }
    }

    private double primary() throws CalcException {
        skip();
        if (pos >= s.length()) throw new CalcException("The expression ends unexpectedly");
        if (eat('(')) {
            double v = sum();
            if (!eat(')')) throw new CalcException("A closing bracket is missing");
            return v;
        }
        if (s.startsWith("sqrt", pos)) {
            pos += 4;
            if (!eat('(')) throw new CalcException("sqrt needs brackets");
            double v = sum();
            if (!eat(')')) throw new CalcException("A closing bracket is missing");
            if (v < 0) throw new CalcException("Cannot take the square root of a negative number");
            return Math.sqrt(v);
        }
        int start = pos;
        while (pos < s.length()) {
            char digit = s.charAt(pos);
            if ((digit < '0' || digit > '9') && digit != '.') break;
            pos++;
        }
        String number = s.substring(start, pos);
        if (number.isEmpty()) throw new CalcException("Unexpected '" + s.charAt(pos) + "'");
        if (number.indexOf('.') != number.lastIndexOf('.') || number.equals(".")) throw new CalcException("Invalid number " + number);
        return Double.parseDouble(number);
    }
}
