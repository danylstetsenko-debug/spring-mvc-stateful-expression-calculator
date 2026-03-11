package com.epam.rd.autotasks.springstatefulcalc;

import javax.servlet.ServletException;
import javax.servlet.annotation.WebServlet;
import javax.servlet.http.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;

@WebServlet("/calc/*")
public class CalcServlet extends HttpServlet {

    private static final Pattern VARIABLE_NAME_PATTERN = Pattern.compile("^[a-zA-Z]+$");
    private static final int MAX_VARIABLE_VALUE = 10000;

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/")) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing path parameter.");
            return;
        }

        String name = pathInfo.substring(1);
        String value = readRequestBody(req);

        HttpSession session = req.getSession();
        Map<String, String> variables = getVariables(session);
        String expression = (String) session.getAttribute("expression");

        if ("expression".equals(name)) {
            if (!isValidExpression(value)) {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid expression.");
                return;
            }
            boolean isNew = (expression == null);
            session.setAttribute("expression", value);
            resp.setStatus(isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK);
        } else {
            if (!VARIABLE_NAME_PATTERN.matcher(name).matches()) {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid variable name.");
                return;
            }

            Integer intValue = parseValue(value, variables);
            if (intValue == null) {
                resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid variable value.");
                return;
            }

            if (Math.abs(intValue) > MAX_VARIABLE_VALUE) {
                resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Variable value out of allowed range.");
                return;
            }

            boolean isNew = !variables.containsKey(name);
            variables.put(name, value);
            session.setAttribute("variables", variables);
            resp.setStatus(isNew ? HttpServletResponse.SC_CREATED : HttpServletResponse.SC_OK);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || !pathInfo.equals("/result")) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        HttpSession session = req.getSession(false);
        if (session == null) {
            resp.sendError(HttpServletResponse.SC_CONFLICT, "Session not found.");
            return;
        }

        String expression = (String) session.getAttribute("expression");
        if (expression == null) {
            resp.sendError(HttpServletResponse.SC_CONFLICT, "Expression not set.");
            return;
        }

        Map<String, String> variables = getVariables(session);
        Map<String, Integer> resolvedVariables = new HashMap<>();

        for (String var : extractVariables(expression)) {
            Integer value = resolveVariable(var, variables, resolvedVariables, new HashSet<>());
            if (value == null) {
                resp.sendError(HttpServletResponse.SC_CONFLICT, "Variable '" + var + "' not set.");
                return;
            }
            resolvedVariables.put(var, value);
        }

        try {
            int result = evaluateExpression(expression, resolvedVariables);
            resp.setStatus(HttpServletResponse.SC_OK);
            resp.setContentType("text/plain");
            resp.getWriter().write(String.valueOf(result));
        } catch (Exception e) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Error evaluating expression.");
        }
    }

    @Override
    protected void doDelete(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        String pathInfo = req.getPathInfo();
        if (pathInfo == null || pathInfo.equals("/")) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing path parameter.");
            return;
        }

        String name = pathInfo.substring(1);
        HttpSession session = req.getSession(false);
        if (session == null) {
            resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return;
        }

        Map<String, String> variables = getVariables(session);
        variables.remove(name);
        session.setAttribute("variables", variables);
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private String readRequestBody(HttpServletRequest req) throws IOException {
        StringBuilder sb = new StringBuilder();
        BufferedReader reader = req.getReader();
        String line;
        while ((line = reader.readLine()) != null) {
            sb.append(line.trim());
        }
        return sb.toString();
    }

    private Map<String, String> getVariables(HttpSession session) {
        Map<String, String> variables = (Map<String, String>) session.getAttribute("variables");
        if (variables == null) {
            variables = new HashMap<>();
            session.setAttribute("variables", variables);
        }
        return variables;
    }

    private boolean isValidExpression(String expr) {
        return expr.matches("[a-zA-Z0-9+\\-*/() ]+");
    }

    private Set<String> extractVariables(String expr) {
        Set<String> vars = new HashSet<>();
        Matcher matcher = Pattern.compile("[a-zA-Z]+").matcher(expr);
        while (matcher.find()) {
            vars.add(matcher.group());
        }
        return vars;
    }

    private Integer parseValue(String value, Map<String, String> variables) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            if (variables.containsKey(value)) {
                return parseValue(variables.get(value), variables);
            }
            return null;
        }
    }

    private Integer resolveVariable(String var, Map<String, String> variables, Map<String, Integer> resolved, Set<String> visited) {
        if (resolved.containsKey(var)) {
            return resolved.get(var);
        }
        if (visited.contains(var)) {
            return null; // Circular reference
        }
        visited.add(var);
        String value = variables.get(var);
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return resolveVariable(value, variables, resolved, visited);
        }
    }

    private int evaluateExpression(String expr, Map<String, Integer> variables) {
        String replacedExpr = expr;
        for (Map.Entry<String, Integer> entry : variables.entrySet()) {
            replacedExpr = replacedExpr.replaceAll("\\b" + entry.getKey() + "\\b", entry.getValue().toString());
        }
        return evaluate(replacedExpr);
    }

    // Simple expression evaluator for +, -, *, / with integer division
    private int evaluate(String expr) {
        return new Object() {
            int pos = -1, ch;

            void nextChar() {
                ch = (++pos < expr.length()) ? expr.charAt(pos) : -1;
            }

            boolean eat(int charToEat) {
                while (ch == ' ') nextChar();
                if (ch == charToEat) {
                    nextChar();
                    return true;
                }
                return false;
            }

            int parse() {
                nextChar();
                int x = parseExpression();
                if (pos < expr.length()) throw new RuntimeException("Unexpected: " + (char) ch);
                return x;
            }

            int parseExpression() {
                int x = parseTerm();
                while (true) {
                    if      (eat('+')) x += parseTerm();
                    else if (eat('-')) x -= parseTerm();
                    else return x;
                }
            }

            int parseTerm() {
                int x = parseFactor();
                while (true) {
                    if      (eat('*')) x *= parseFactor();
                    else if (eat('/')) x /= parseFactor();
                    else return x;
                }
            }

            int parseFactor() {
                if (eat('+')) return parseFactor();
                if (eat('-')) return -parseFactor();

                int x;
                int startPos = this.pos;
                if (eat('(')) {
                    x = parseExpression();
                    eat(')');
                } else if ((ch >= '0' && ch <= '9')) {
                    while ((ch >= '0' && ch <= '9')) nextChar();
                    x = Integer.parseInt(expr.substring(startPos, this.pos));
                } else {
                    throw new RuntimeException("Unexpected: " + (char) ch);
                }

                return x;
            }
        }.parse();
    }
}
