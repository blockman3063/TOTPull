package io.blockman.totpull.backup;

/**
 * Thrown when the AndroidKeyStore key protecting the auto-backup passphrase is missing,
 * permanently invalidated, or fails authenticated decryption due to keystore loss.
 */
public class KeyInvalidatedException extends Exception {

    public KeyInvalidatedException(String message) {
        super(message);
    }

    public KeyInvalidatedException(String message, Throwable cause) {
        super(message, cause);
    }
}
