package com.bloxa.core;

import java.util.Set;

/**
 * The single error type UI code sees. Mirrors shared/contracts/common/error.schema.json:
 * {@code {"error":{"code":..., "message":...}}}. Produced only by {@link ErrorMapper}.
 */
public final class BloxaException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private static final Set<String> RETRYABLE = Set.of("NETWORK_ERROR", "SERVER_ERROR", "RATE_LIMITED");

    private final String code;

    public BloxaException(String code, String message) {
        super(message);
        this.code = code;
    }

    public BloxaException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String code() { return code; }

    public boolean isRetryable() { return RETRYABLE.contains(code); }

    public boolean isAuthFailure() { return "SESSION_EXPIRED".equals(code) || "UNAUTHORIZED".equals(code); }

    public boolean isOffline() { return "NETWORK_ERROR".equals(code); }

    /** Unwraps CompletionException / ExecutionException chains to the BloxaException, if any. */
    public static BloxaException from(Throwable t) {
        Throwable cur = t;
        while (cur != null) {
            if (cur instanceof BloxaException be) return be;
            cur = cur.getCause();
        }
        return new BloxaException("UNKNOWN", ErrorMapper.shared().defaultMessage("UNKNOWN"), t);
    }

    @Override
    public String toString() { return "BloxaException{" + code + ": " + getMessage() + "}"; }
}
