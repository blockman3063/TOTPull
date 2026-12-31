package io.blockman.totpull.format;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Decrypts a password-protected 2FAS {@code .2fas} backup (schema v3/v4).
 *
 * <p>Encrypted fields use {@code base64(ciphertext||tag):base64(salt):base64(iv)}.
 * The key is PBKDF2-HMAC-SHA256 with 10,000 iterations and a 256-bit output;
 * the cipher is AES-256-GCM with a 128-bit tag.
 */
public final class TwoFasVault {

    public enum Reason {
        WRONG_PASSWORD,
        BAD_FORMAT
    }

    public static final class TwoFasException extends Exception {
        public final Reason reason;

        TwoFasException(Reason reason, String message, Throwable cause) {
            super(message, cause);
            this.reason = reason;
        }
    }

    private static final int ITERATIONS = 10_000;
    private static final int KEY_BITS = 256;
    private static final int TAG_BITS = 128;
    private static final int EXPORT_VERSION_CODE = 1;
    private static final String EXPORT_VERSION_NAME = "1.0";

    private TwoFasVault() {
    }

    /** Schema v4 plaintext {@code .2fas} JSON with a populated {@code services} array. */
    public static String exportPlain(List<TotpEntry> entries) throws TwoFasException {
        try {
            BuiltBackup built = buildServicesAndGroups(entries);
            JSONObject root = new JSONObject();
            putSchemaMetadata(root);
            root.put("groups", built.groups);
            root.put("services", built.services);
            return root.toString();
        } catch (Exception e) {
            throw new TwoFasException(Reason.BAD_FORMAT, "failed to build plaintext 2FAS export", e);
        }
    }

    /** Password-encrypted schema v4 {@code .2fas} using {@link #encrypt}. */
    public static String exportEncrypted(List<TotpEntry> entries, char[] password)
            throws TwoFasException {
        byte[] servicesBytes = null;
        byte[] groupsBytes = null;
        try {
            BuiltBackup built = buildServicesAndGroups(entries);
            String servicesJson = built.services.toString();
            String groupsJson = built.groups.length() > 0 ? built.groups.toString() : null;
            servicesBytes = servicesJson.getBytes(StandardCharsets.UTF_8);
            if (groupsJson != null) {
                groupsBytes = groupsJson.getBytes(StandardCharsets.UTF_8);
            }
            JSONObject root = new JSONObject(encrypt(servicesJson, groupsJson, password));
            putSchemaMetadata(root);
            return root.toString();
        } catch (TwoFasException e) {
            throw e;
        } catch (Exception e) {
            throw new TwoFasException(Reason.BAD_FORMAT, "failed to build encrypted 2FAS export", e);
        } finally {
            if (servicesBytes != null) {
                Arrays.fill(servicesBytes, (byte) 0);
            }
            if (groupsBytes != null) {
                Arrays.fill(groupsBytes, (byte) 0);
            }
        }
    }

    public static boolean isEncrypted(String text) {
        if (text == null) {
            return false;
        }
        try {
            JSONObject root = new JSONObject(text.trim());
            String encrypted = root.optString("servicesEncrypted", "");
            return encrypted.contains(":") && encrypted.split(":").length >= 3;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * @return a plaintext 2FAS backup JSON document with {@code services} (and
     *         {@code groups} when present) filled in.
     */
    public static String decrypt(String text, char[] password) throws TwoFasException {
        if (text == null || password == null) {
            throw new TwoFasException(Reason.BAD_FORMAT, "missing backup or password", null);
        }
        try {
            JSONObject root = new JSONObject(text.trim());
            String servicesEncrypted = root.optString("servicesEncrypted", "");
            if (servicesEncrypted.isEmpty()) {
                throw new TwoFasException(Reason.BAD_FORMAT, "missing servicesEncrypted", null);
            }
            String servicesJson = decryptField(servicesEncrypted, password);
            JSONArray services = new JSONArray(servicesJson);
            root.put("services", services);
            root.remove("servicesEncrypted");

            String groupsEncrypted = root.optString("groupsEncrypted", "");
            if (!groupsEncrypted.isEmpty() && groupsEncrypted.contains(":")) {
                String groupsJson = decryptField(groupsEncrypted, password);
                root.put("groups", new JSONArray(groupsJson));
                root.remove("groupsEncrypted");
            }
            return root.toString();
        } catch (TwoFasException e) {
            throw e;
        } catch (AEADBadTagException e) {
            throw new TwoFasException(Reason.WRONG_PASSWORD, "wrong password", e);
        } catch (Exception e) {
            throw new TwoFasException(Reason.BAD_FORMAT, "not a valid encrypted 2FAS backup", e);
        }
    }

    /** Builds an encrypted backup for unit tests. */
    public static String encrypt(String servicesJson, String groupsJson, char[] password)
            throws TwoFasException {
        try {
            SecureRandom rng = new SecureRandom();
            byte[] salt = new byte[32];
            byte[] servicesIv = new byte[12];
            rng.nextBytes(salt);
            rng.nextBytes(servicesIv);
            byte[] key = derive(password, salt);
            try {
                String servicesEncrypted = encryptField(key, salt, servicesIv,
                        servicesJson.getBytes(StandardCharsets.UTF_8));
                JSONObject root = new JSONObject();
                root.put("schemaVersion", 4);
                root.put("services", new JSONArray());
                root.put("servicesEncrypted", servicesEncrypted);
                if (groupsJson != null) {
                    byte[] groupsIv = new byte[12];
                    rng.nextBytes(groupsIv);
                    root.put("groupsEncrypted", encryptField(key, salt, groupsIv,
                            groupsJson.getBytes(StandardCharsets.UTF_8)));
                    root.put("groups", new JSONArray());
                } else {
                    root.put("groups", new JSONArray());
                }
                return root.toString();
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } catch (Exception e) {
            throw new TwoFasException(Reason.BAD_FORMAT, "failed to encrypt 2FAS backup", e);
        }
    }

    private static String decryptField(String field, char[] password) throws Exception {
        String[] parts = field.split(":");
        if (parts.length < 3) {
            throw new TwoFasException(Reason.BAD_FORMAT, "malformed encrypted field", null);
        }
        byte[] cipherAndTag = decode(parts[0]);
        byte[] salt = decode(parts[1]);
        byte[] iv = decode(parts[2]);
        byte[] key = derive(password, salt);
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] plain = cipher.doFinal(cipherAndTag);
            return new String(plain, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static String encryptField(byte[] key, byte[] salt, byte[] iv, byte[] plain)
            throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
                new GCMParameterSpec(TAG_BITS, iv));
        byte[] cipherAndTag = cipher.doFinal(plain);
        return encode(cipherAndTag) + ":" + encode(salt) + ":" + encode(iv);
    }

    private static byte[] derive(char[] password, byte[] salt) throws Exception {
        SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        KeySpec spec = new PBEKeySpec(password, salt, ITERATIONS, KEY_BITS);
        return factory.generateSecret(spec).getEncoded();
    }

    private static byte[] decode(String value) {
        return Base64.getDecoder().decode(value);
    }

    private static String encode(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }

    private static void putSchemaMetadata(JSONObject root) throws Exception {
        root.put("schemaVersion", 4);
        root.put("appVersionCode", EXPORT_VERSION_CODE);
        root.put("appVersionName", EXPORT_VERSION_NAME);
        root.put("appOrigin", "android");
    }

    private static final class BuiltBackup {
        final JSONArray services;
        final JSONArray groups;

        BuiltBackup(JSONArray services, JSONArray groups) {
            this.services = services;
            this.groups = groups;
        }
    }

    private static BuiltBackup buildServicesAndGroups(List<TotpEntry> entries) throws Exception {
        Map<String, String> groupIds = new LinkedHashMap<>();
        for (TotpEntry entry : entries) {
            if (entry == null || !entry.isSupported()) {
                continue;
            }
            String group = entry.group == null ? "" : entry.group;
            if (!group.isEmpty() && !groupIds.containsKey(group)) {
                groupIds.put(group, UUID.nameUUIDFromBytes(
                        ("2fas-group:" + group).getBytes(StandardCharsets.UTF_8)).toString());
            }
        }

        JSONArray groups = new JSONArray();
        for (Map.Entry<String, String> row : groupIds.entrySet()) {
            groups.put(new JSONObject()
                    .put("id", row.getValue())
                    .put("name", row.getKey())
                    .put("isExpanded", true));
        }

        JSONArray services = new JSONArray();
        for (TotpEntry entry : entries) {
            if (entry == null || !entry.isSupported()) {
                continue;
            }
            JSONObject otp = new JSONObject();
            otp.put("account", entry.name == null ? "" : entry.name);
            otp.put("issuer", entry.issuer == null ? "" : entry.issuer);
            otp.put("digits", entry.digits);
            otp.put("period", entry.period);
            otp.put("algorithm", entry.getAlgorithmForMac());
            otp.put("tokenType", tokenType(entry));
            otp.put("source", "Link");
            if (entry.isHotp()) {
                otp.put("counter", entry.counter);
            }

            JSONObject service = new JSONObject();
            service.put("name", entry.displayName());
            service.put("secret", TotpGenerator.canonicalSecret(entry.secret));
            service.put("otp", otp);

            String group = entry.group == null ? "" : entry.group;
            if (!group.isEmpty()) {
                service.put("groupId", groupIds.get(group));
            }
            services.put(service);
        }
        return new BuiltBackup(services, groups);
    }

    private static String tokenType(TotpEntry entry) {
        if (entry.isSteam()) {
            return "STEAM";
        }
        if (entry.isHotp()) {
            return "HOTP";
        }
        return "TOTP";
    }
}
