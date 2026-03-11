package com.epam.rd.autotasks.springstatefulcalc;

import java.util.Map;

public class ExpressionParser {

    private String input;
    private int pos;
    private Map<String, Integer> vars;

    public static int evaluate(String expr, Map<String, Integer> vars) {
        ExpressionParser parser = new ExpressionParser(expr, vars);
        int result = parser.parseExpression();
        if (parser.hasNext()) {
            throw new IllegalArgumentException("Unexpected input at: " + parser.rest());
        }
        return result;
    }

    public static void parse(String expr) {
        // Used just for validation
        evaluate(expr, Map.of("a", 1, "b", 1, "c", 1)); // Dummy values
    }

    private ExpressionParser(String input, Map<String, Integer> vars) {
        this.input = input.replaceAll("\\s+", "");
        this.pos = 0;
        this.vars = vars;
    }

    private boolean hasNext() {
        return pos < input.length();
    }

    private char peek() {
        return input.charAt(pos);
    }

    private char consume() {
        return input.charAt(pos++);
    }

    private boolean match(char expected) {
        if (hasNext() && peek() == expected) {
            pos++;
            return true;
        }
        return false;
    }

    private int parseExpression() {
        int result = parseTerm();
        while (hasNext()) {
            if (match('+')) result += parseTerm();
            else if (match('-')) result -= parseTerm();
            else break;
        }
        return result;
    }

    private int parseTerm() {
        int result = parseFactor();
        while (hasNext()) {
            if (match('*')) result *= parseFactor();
            else if (match('/')) result /= parseFactor();
            else break;
        }
        return result;
    }

    private int parseFactor() {
        if (match('(')) {
            int val = parseExpression();
            if (!match(')')) throw new IllegalArgumentException("Missing closing parenthesis");
            return val;
        }

        if (Character.isDigit(peek()) || peek() == '-') {
            return parseNumber();
        }

        if (Character.isLetter(peek())) {
            return parseVariable();
        }

        throw new IllegalArgumentException("Unexpected character: " + peek());
    }

    private int parseNumber() {
        int start = pos;
        if (peek() == '-') pos++;
        while (hasNext() && Character.isDigit(peek())) pos++;
        return Integer.parseInt(input.substring(start, pos));
    }

    private int parseVariable() {
        int start = pos;
        while (hasNext() && Character.isLetterOrDigit(peek())) pos++;
        String name = input.substring(start, pos);
        if (!vars.containsKey(name)) throw new IllegalStateException("Missing variable: " + name);
        return vars.get(name);
    }

    private String rest() {
        return input.substring(pos);
    }
}