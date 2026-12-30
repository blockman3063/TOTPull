package io.blockman.totpull.extract;

import android.content.Context;

public interface TargetExtractor {
    boolean handlesPackage(String packageName);

    void handleProbe(Context context);
}