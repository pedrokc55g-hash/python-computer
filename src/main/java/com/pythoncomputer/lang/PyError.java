package com.pythoncomputer.lang;

public class PyError extends RuntimeException {
    private final String errorType;
    private final int line;

    public PyError(String errorType, String message, int line) {
        super(message);
        this.errorType = errorType;
        this.line = line;
    }

    public PyError(String errorType, String message) {
        this(errorType, message, -1);
    }

    public String getErrorType() {
        return errorType;
    }

    public int getLine() {
        return line;
    }

    public PyError withLineIfMissing(int fallbackLine) {
        if (this.line > 0 || fallbackLine <= 0) {
            return this;
        }
        return new PyError(this.errorType, getMessage(), fallbackLine);
    }

    public String format() {
        if (line > 0) {
            return errorType + " (linha " + line + "): " + getMessage();
        }
        return errorType + ": " + getMessage();
    }
}
