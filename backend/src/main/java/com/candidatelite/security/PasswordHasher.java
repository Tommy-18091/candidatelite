package com.candidatelite.security;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

import at.favre.lib.crypto.bcrypt.BCrypt;

/**
 * BCrypt password hashing (decision D-024). BCrypt only uses the first 72 bytes of input,
 * so longer passwords are rejected by validation rather than silently truncated.
 */
public final class PasswordHasher {

    public static final int MAX_PASSWORD_BYTES = 72;

    private final int cost;
    /** Hash of a random secret, verified against for unknown users so timing does not reveal them. */
    private final String dummyHash;

    public PasswordHasher(int cost) {
        this.cost = cost;
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        this.dummyHash = hash(Base64.getEncoder().encodeToString(random));
    }

    public String hash(String password) {
        requireHashable(password);
        return BCrypt.withDefaults().hashToString(cost, password.toCharArray());
    }

    public boolean verify(String password, String hash) {
        if (password == null || hash == null || !isHashable(password)) {
            return false;
        }
        return BCrypt.verifyer().verify(password.toCharArray(), hash.toCharArray()).verified;
    }

    /** Spends the same time as a real verification and always fails. */
    public void verifyAgainstDummy(String password) {
        verify(password == null || !isHashable(password) ? "x" : password, dummyHash);
    }

    public static boolean isHashable(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
    }

    private static void requireHashable(String password) {
        if (password == null || !isHashable(password)) {
            throw new IllegalArgumentException("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
    }
}
