package com.bloxa.models;

import java.time.Instant;
import java.util.UUID;

/** Auth contracts: shared/contracts/auth/*.schema.json */
public final class Auth {
    private Auth() {}

    public record SessionUser(UUID id, String email, String emailConfirmedAt) {}

    public record Session(String accessToken, String tokenType, long expiresIn, long expiresAt, String refreshToken,
                          SessionUser user) {
        /** True when the access token expires within {@code skewSeconds}. */
        public boolean expiresWithin(long skewSeconds) {
            return Instant.now().getEpochSecond() + skewSeconds >= effectiveExpiresAt();
        }

        public long effectiveExpiresAt() {
            return expiresAt > 0 ? expiresAt : Instant.now().getEpochSecond() + expiresIn;
        }
    }

    public record SignUpData(String username, String displayName) {}

    public record SignUpRequest(String email, String password, SignUpData data) {}

    public record SignInRequest(String email, String password) {}

    public record RefreshRequest(String refreshToken) {}
}
