package io.blockman.totpull.format;

import java.util.Locale;
import java.util.Map;

import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;

/** Converts one 2FAS Room {@code local_services} row into a {@link TotpEntry}. */
public final class TwoFasStore {
    public static final String PACKAGE = "com.twofasapp";
    public static final String DATABASE = "database-2fas";

    private TwoFasStore() {
    }

    public static TotpEntry fromRow(String secret, String name, String account, String issuer,
                                    int digits, int period, String algorithm, String type,
                                    long counter, String group) {
        String normalized = TotpGenerator.normalizeAnySecret(secret == null ? "" : secret);
        if (!TotpGenerator.isValidBase32(normalized)) {
            return null;
        }
        TotpEntry entry = new TotpEntry();
        entry.secret = normalized;
        entry.issuer = issuer == null || issuer.isEmpty() ? (name == null ? "" : name) : issuer;
        entry.name = account == null ? "" : account;
        entry.algorithm = OtpAuth.normalizeAlgo(algorithm);
        entry.digits = digits > 0 ? digits : 6;
        entry.period = period > 0 ? period : 30;
        entry.counter = counter;
        String tokenType = type == null ? "TOTP" : type.toUpperCase(Locale.ROOT);
        if (tokenType.contains("HOTP")) {
            entry.type = TotpEntry.TYPE_HOTP;
        } else if (tokenType.contains("STEAM")) {
            entry.type = TotpEntry.TYPE_STEAM;
            entry.digits = 5;
        }
        if (!entry.isSupported()) {
            return null;
        }
        entry.group = group == null ? "" : group;
        entry.sourceLabel = "2FAS";
        entry.sourcePackage = PACKAGE;
        if (entry.issuer.isEmpty()) {
            entry.issuer = entry.name;
        }
        return entry;
    }

    public static String groupName(Map<String, String> groups, String groupId) {
        if (groups == null || groupId == null || groupId.isEmpty()) {
            return "";
        }
        String name = groups.get(groupId);
        return name == null ? "" : name;
    }
}
