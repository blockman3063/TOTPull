package io.blockman.totpull;

/**
 * Structured waiting-vs-error classification for module probe failures.
 *
 * <p>Must not compare translated strings: on Android 11+ a hooked host often cannot query
 * {@code io.blockman.totpull}, so {@link ModuleStrings#get} returns empty and a string match
 * would mis-label an unlock prompt as a hard read failure.
 */
final class ProbeFailureKind {
    enum Kind {
        WAITING_ACTION,
        ERROR
    }

    private ProbeFailureKind() {
    }

    static Kind classify(String key) {
        if (key == null) {
            return Kind.ERROR;
        }
        switch (key) {
            case "hook_aegis_locked":
            case "hook_bitwarden_vault_locked":
            case "hook_andotp_encrypted":
            case "hook_twofas_no_accounts":
            case "hook_authy_no_accounts":
            case "hook_freeotp_no_accounts":
            case "hook_riot_no_storage":
            case "hook_riot_no_codes":
                return Kind.WAITING_ACTION;
            default:
                return Kind.ERROR;
        }
    }

    static boolean isWaiting(Kind kind) {
        return kind == Kind.WAITING_ACTION;
    }

    static String fallbackZh(String key) {
        if (key == null) {
            return "读取失败，请稍后重试。";
        }
        switch (key) {
            case "hook_aegis_locked":
                return "请先解锁 Aegis，解锁后会自动继续读取验证码。";
            case "hook_bitwarden_vault_locked":
                return "请先解锁 Bitwarden 保险库，加载完成后会自动继续读取。";
            case "hook_andotp_encrypted":
                return "请先解锁 andOTP，解锁后会自动继续读取验证码。";
            case "hook_twofas_no_accounts":
                return "请先解锁 2FAS 并进入验证码列表，加载后会自动继续读取。";
            case "hook_authy_no_accounts":
                return "请先解锁 Authy 并打开验证码列表，然后点击重试。";
            case "hook_freeotp_no_accounts":
                return "请先解锁 FreeOTP 或打开令牌页，捕获后会自动继续读取。";
            case "hook_riot_no_storage":
            case "hook_riot_no_codes":
                return "请在 Riot Mobile 中打开登录页或验证页，加载后会自动继续读取。";
            case "hook_aegis_wrap_failed":
                return "Aegis 条目封装失败。";
            case "hook_riot_bad_key":
                return "拿到的密钥格式无法识别。";
            case "hook_andotp_missing":
                return "没有找到 andOTP 的 otp.json。";
            case "hook_andotp_no_accounts":
                return "没能从 andOTP 读到验证码账号。";
            case "hook_stratum_encrypted":
                return "Stratum 数据库已加密。请在 Stratum 设置中移除数据库密码。";
            case "hook_bitwarden_auth_encrypted":
                return "无法读取 Bitwarden 验证器数据库。";
            case "hook_steam_no_secret":
                return "没读到 Steam Guard 密钥，确认这台机器上登录过 Steam 手机令牌。";
            case "hook_ga_no_accounts":
                return "没能从谷歌验证器读到验证码账号，确认它已经登录并显示过验证码。";
            case "hook_azure_no_accounts":
                return "没能从 Microsoft Authenticator 读到验证码账号，确认它已经登录并显示过验证码。";
            case "hook_stratum_no_accounts":
                return "没能从 Stratum 读到验证码账号，确认里面已有令牌。";
            case "hook_bitwarden_auth_no_accounts":
                return "没能从 Bitwarden 验证器读到令牌，请确认里面已有条目。";
            default:
                return "读取失败，请稍后重试。";
        }
    }

    static String fallbackEn(String key) {
        if (key == null) {
            return "Read failed. Try again in a moment.";
        }
        switch (key) {
            case "hook_aegis_locked":
                return "Unlock Aegis first; reading continues automatically once unlocked.";
            case "hook_bitwarden_vault_locked":
                return "Unlock Bitwarden vault first; reading continues automatically once decrypted.";
            case "hook_andotp_encrypted":
                return "Unlock andOTP first; reading continues automatically once decrypted.";
            case "hook_twofas_no_accounts":
                return "Unlock 2FAS and open your token list; reading continues automatically.";
            case "hook_authy_no_accounts":
                return "Unlock Authy so tokens are visible, then tap Retry.";
            case "hook_freeotp_no_accounts":
                return "Unlock FreeOTP or open your tokens to continue reading.";
            case "hook_riot_no_storage":
            case "hook_riot_no_codes":
                return "Open the login or authenticator screen in Riot Mobile to continue.";
            case "hook_aegis_wrap_failed":
                return "Failed to wrap the Aegis entries.";
            case "hook_riot_bad_key":
                return "The captured key format cannot be recognized.";
            case "hook_andotp_missing":
                return "andOTP otp.json was not found.";
            case "hook_andotp_no_accounts":
                return "Could not read accounts from andOTP.";
            case "hook_stratum_encrypted":
                return "Stratum database is encrypted. Remove the database password in Stratum settings.";
            case "hook_bitwarden_auth_encrypted":
                return "Bitwarden Authenticator database is not readable.";
            case "hook_steam_no_secret":
                return "Steam Guard secret not found. Make sure the Steam mobile token is logged in on this device.";
            case "hook_ga_no_accounts":
                return "Could not read accounts from Google Authenticator. Make sure it is logged in and has shown a code.";
            case "hook_azure_no_accounts":
                return "Could not read accounts from Microsoft Authenticator. Make sure it is logged in and has shown a code.";
            case "hook_stratum_no_accounts":
                return "Could not read accounts from Stratum. Make sure it has tokens.";
            case "hook_bitwarden_auth_no_accounts":
                return "Could not read tokens from Bitwarden Authenticator. Make sure it has entries.";
            default:
                return "Read failed. Try again in a moment.";
        }
    }
}
