package io.blockman.totpull.extract;

import android.content.Context;

import io.blockman.totpull.format.FreeOtpStore;

public final class FreeOtpPlusExtractor implements TargetExtractor {
    public static final FreeOtpPlusExtractor INSTANCE = new FreeOtpPlusExtractor();

    private FreeOtpPlusExtractor() {}

    public static final String PACKAGE = FreeOtpStore.PACKAGE_FREEOTP_PLUS;

    @Override
    public boolean handlesPackage(String pkg) {
        return PACKAGE.equals(pkg);
    }

    @Override
    public void handleProbe(Context context) {
        FreeOtpExtractor.INSTANCE.handleProbe(context);
    }
}