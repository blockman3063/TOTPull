package io.blockman.totpull.extract;

import java.util.Arrays;
import java.util.List;

public final class ExtractDispatch {
    private ExtractDispatch() {}

    private static final List<TargetExtractor> ALL = Arrays.asList(
            SteamExtractor.INSTANCE,
            GoogleAuthExtractor.INSTANCE,
            AegisExtractor.INSTANCE,
            MicrosoftAuthExtractor.INSTANCE,
            FreeOtpPlusExtractor.INSTANCE,
            FreeOtpExtractor.INSTANCE,
            TwoFasExtractor.INSTANCE,
            AuthyExtractor.INSTANCE,
            AndOtpExtractor.INSTANCE,
            StratumExtractor.INSTANCE,
            BitwardenExtractor.INSTANCE,
            RiotExtractor.INSTANCE
    );

    public static TargetExtractor forPackage(String packageName) {
        if (packageName == null) {
            return null;
        }
        for (TargetExtractor extractor : ALL) {
            if (extractor.handlesPackage(packageName)) {
                return extractor;
            }
        }
        return null;
    }

    public static List<TargetExtractor> all() {
        return ALL;
    }
}
