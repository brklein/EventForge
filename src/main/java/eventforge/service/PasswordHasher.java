package eventforge.service;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Hashes staff passwords with PBKDF2 from the JDK's javax.crypto (Design §8, OWASP 2024).
 * Algorithm PBKDF2WithHmacSHA256, 600,000 iterations, 256-bit key, 16-byte random salt; hash and salt are hex text.
 * Passwords are never stored or logged in plain text (NFR-5).
 */
public class PasswordHasher {
    public static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    public static final int ITERATIONS = 600_000;
    public static final int KEY_LENGTH_BITS = 256;
    public static final int SALT_BYTES = 16;

    private static final HexFormat HEX = HexFormat.of();          // lower-case hex, no separators
    private final SecureRandom random = new SecureRandom();

    /** Returns a new random salt from SecureRandom, hex encoded. */
    public String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        return HEX.formatHex(salt);
    }

    /** Returns the hex-encoded PBKDF2 hash of the password with the given hex salt. */
    public String hash(String password, String salt) {
        return HEX.formatHex(derive(password, HEX.parseHex(salt)));
    }

    /** True if the password hashes to expectedHash. Compares in constant time (MessageDigest.isEqual). */
    public boolean matches(String password, String salt, String expectedHash) {
        try {
            byte[] actual = derive(password, HEX.parseHex(salt));
            byte[] expected = HEX.parseHex(expectedHash);
            return MessageDigest.isEqual(actual, expected);
        } catch (IllegalArgumentException e) {     // stored salt or hash is not valid hex: treat as no match
            return false;
        }
    }

    /** Runs PBKDF2 and returns the raw key bytes. The password copy in the key spec is cleared afterwards. */
    private byte[] derive(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            // PBKDF2WithHmacSHA256 is built into every JDK, so this only happens if the runtime is broken.
            throw new IllegalStateException("Password hashing is not available: " + e.getMessage(), e);
        } finally {
            spec.clearPassword();
        }
    }
}
