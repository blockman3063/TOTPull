package io.blockman.totpull.ui;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;
import java.util.Set;

import io.blockman.totpull.TotpEntry;

/**
 * Drop-in Java facade for the import/export confirmation manager. Existing callers keep
 * invoking {@link #show}; the actual UI is the prism_ui {@code CodesSheet.TRANSFER} bottom
 * sheet hosted by Compose.
 *
 * <p>Search only shapes the view: the tick state lives in a per-entry map, so hiding rows
 * never silently changes what gets exported, and select-all/invert keep acting on every
 * selectable entry, visible or not. Rows are always alphabetical — vault order and
 * last-use are meaningless inside a pick list.
 */
public final class TransferManagerDialog {

    public interface Callback {
        void onConfirmed(List<TotpEntry> selected);
    }

    private TransferManagerDialog() {
    }

    /**
     * @param summary     static header line: entry count plus where they come from / go to
     * @param isExport    only decides the wording of the confirm button
     * @param unsupported entries that the chosen mode cannot carry (e.g. Steam in a Google
     *                    migration): rendered grey with a disabled checkbox and never
     *                    collected; may be empty when everything is selectable
     */
    public static void show(AppCompatActivity activity, String title, String summary,
                            List<TotpEntry> entries, boolean isExport,
                            java.util.Set<TotpEntry> unsupported, Callback callback) {
        show(activity, title, summary, entries, isExport, unsupported, null, null, callback);
    }

    /**
     * @param existingKeys optional set of {@link TotpEntry#key()} already present in the vault;
     *                     when provided on import, matching rows are badged as already in vault,
     *                     unticked by default, and a "New only" quick toggle is shown
     * @param warnings     optional import warnings to surface as a compact summary line
     */
    public static void show(AppCompatActivity activity, String title, String summary,
                            List<TotpEntry> entries, boolean isExport,
                            java.util.Set<TotpEntry> unsupported,
                            @Nullable java.util.Set<String> existingKeys,
                            @Nullable List<String> warnings,
                            Callback callback) {
        UiBridge.INSTANCE.requestTransferSheet(
                new TransferSheetRequest(
                        title,
                        summary,
                        entries,
                        isExport,
                        unsupported,
                        existingKeys,
                        warnings,
                        callback
                )
        );
    }
}
