package io.blockman.totpull.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.ViewTreeOnBackPressedDispatcherOwner;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.navigationevent.ViewTreeNavigationEventDispatcherOwner;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import java.util.LinkedHashMap;
import java.util.List;

import io.blockman.totpull.R;
import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpStore;

/**
 * Group-level editor: rename the whole source group, read its facts (source app, package,
 * counts, type breakdown) and reach export / re-import / delete. Opened by long-pressing a
 * group header - no intermediate menu, mirroring how an entry long-press opens its editor.
 */
public class EditGroupActivity extends AppCompatActivity {
@Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(io.blockman.totpull.LocaleHelper.wrap(base));
    }

    public static final String EXTRA_PACKAGE = "group_package";
    public static final String EXTRA_EXPORT_GROUP = "export_group";

    private TotpStore _store;
    private List<TotpEntry> _entries;
    private String _pkg = "";
    private String _currentTitle = "";
    private String _initialTitle = "";

    private TextInputEditText _name;

    private final OnBackPressedCallback _backCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackProgressed(@NonNull BackEventCompat backEvent) {
            View root = findViewById(android.R.id.content);
            if (root == null) {
                return;
            }
            float progress = Math.max(0f, Math.min(1f, backEvent.getProgress()));
            float scale = 1f - 0.04f * progress;
            float dir = backEvent.getSwipeEdge() == BackEventCompat.EDGE_LEFT ? 1f : -1f;
            float shiftPx = 18f * getResources().getDisplayMetrics().density * progress * dir;
            root.animate().cancel();
            root.setScaleX(scale);
            root.setScaleY(scale);
            root.setTranslationX(shiftPx);
        }

        @Override
        public void handleOnBackCancelled() {
            resetPredictiveBackVisual();
        }

        @Override
        public void handleOnBackPressed() {
            resetPredictiveBackVisual();
            handleExit();
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit_group);
        SystemBars.applyTransparent(
                getWindow(),
                getResources().getBoolean(R.bool.light_system_bars));
        initializeViewTreeOwners();
        ViewTreeOnBackPressedDispatcherOwner.set(getWindow().getDecorView(), this);
        ViewTreeNavigationEventDispatcherOwner.set(getWindow().getDecorView(), this);
        PredictiveBackWindow.refreshProgressDispatch(getWindow());

        _store = new TotpStore(this);
        _entries = _store.load();

        String pkg = getIntent().getStringExtra(EXTRA_PACKAGE);
        _pkg = pkg == null ? "" : pkg;

        _name = findViewById(R.id.input_group_name);
        TextView stats = findViewById(R.id.text_group_stats);
        View sync = findViewById(R.id.btn_sync);

        populate(stats);
        _initialTitle = _currentTitle.trim();
        getOnBackPressedDispatcher().addCallback(this, _backCallback);
        _name.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                syncBackCallback();
            }
        });
        syncBackCallback();

        findViewById(R.id.btn_close).setOnClickListener(v -> handleExit());
        findViewById(R.id.btn_save).setOnClickListener(v -> save());
        findViewById(R.id.btn_export).setOnClickListener(v -> exportGroup());
        findViewById(R.id.btn_delete).setOnClickListener(v -> confirmDeleteGroup());

        // Only real extract sources can be re-imported; local entries have nothing to probe.
        boolean syncable = MainActivity.findTarget(_pkg) != null;
        sync.setVisibility(syncable ? View.VISIBLE : View.GONE);
        if (syncable) {
            sync.setOnClickListener(v -> {
                // The probe flow (wake dialogs, retries) lives in MainActivity; hand the
                // package back and let it drive.
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_PACKAGE, _pkg));
                finish();
            });
        }
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        PredictiveBackWindow.refreshProgressDispatch(getWindow());
    }

    private void populate(TextView stats) {
        int count = 0;
        LinkedHashMap<String, Integer> typeCounts = new LinkedHashMap<>();
        for (TotpEntry e : _entries) {
            String rowKey = e.sourcePackage == null ? "" : e.sourcePackage;
            if (!rowKey.equals(_pkg)) {
                continue;
            }
            count++;
            if (_currentTitle.isEmpty()) {
                _currentTitle = e.displaySource();
            }
            String type = e.isSteam() ? "Steam"
                    : e.isSupported() ? e.type : getString(R.string.settings_type_other);
            Integer seen = typeCounts.get(type);
            typeCounts.put(type, seen == null ? 1 : seen + 1);
        }
        if (_currentTitle.isEmpty()) {
            _currentTitle = _pkg.isEmpty()
                    ? getString(R.string.local_source) : _pkg;
        }
        _name.setText(_currentTitle);
        _name.setSelection(_name.getText().length());

        StringBuilder types = new StringBuilder();
        for (LinkedHashMap.Entry<String, Integer> row : typeCounts.entrySet()) {
            if (types.length() > 0) {
                types.append("  ·  ");
            }
            types.append(row.getKey()).append(" × ").append(row.getValue());
        }
        if (types.length() == 0) {
            types.append("-");
        }

        MainActivity.ExtractTarget target = MainActivity.findTarget(_pkg);
        String source;
        if (target != null) {
            source = target.label(this); // The app's real name, even if the group was renamed.
        } else if (_pkg.isEmpty()) {
            source = getString(R.string.local_source);
        } else {
            source = getString(R.string.settings_unknown_source);
        }

        stats.setText(getString(R.string.settings_label_source) + ": " + source
                + "\n" + getString(R.string.settings_label_package) + ": "
                + (_pkg.isEmpty() ? getString(R.string.settings_no_package) : _pkg)
                + "\n" + getString(R.string.settings_label_count) + ": "
                + getString(R.string.entry_count, count)
                + "\n" + getString(R.string.settings_label_types) + ": " + types);
    }

    private String currentName() {
        return _name.getText() == null ? "" : _name.getText().toString().trim();
    }

    private boolean hasUnsavedChanges() {
        return !_initialTitle.equals(currentName());
    }

    private void syncBackCallback() {
        _backCallback.setEnabled(hasUnsavedChanges());
    }

    private void resetPredictiveBackVisual() {
        View root = findViewById(android.R.id.content);
        if (root == null) {
            return;
        }
        root.animate()
                .scaleX(1f)
                .scaleY(1f)
                .translationX(0f)
                .setDuration(180L)
                .start();
    }

    private void handleExit() {
        if (!hasUnsavedChanges()) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.edit_discard_title)
                .setMessage(R.string.edit_discard_message)
                .setPositiveButton(R.string.edit_discard, (d, w) -> finish())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Renames the label shown for the whole group by stamping sourceLabel on every row. */
    private void save() {
        String name = _name.getText() == null ? "" : _name.getText().toString().trim();
        if (name.isEmpty()) {
            toast(getString(R.string.group_rename_blank));
            return;
        }
        for (TotpEntry e : _entries) {
            String rowKey = e.sourcePackage == null ? "" : e.sourcePackage;
            if (rowKey.equals(_pkg)) {
                e.sourceLabel = name;
            }
        }
        _store.save(_entries);
        finish();
    }

    /** Routes group export back through MainActivity's unified export format picker. */
    private void exportGroup() {
        boolean hasAny = false;
        for (TotpEntry e : _entries) {
            String rowKey = e.sourcePackage == null ? "" : e.sourcePackage;
            if (rowKey.equals(_pkg)) {
                hasAny = true;
                break;
            }
        }
        if (!hasAny) {
            toast(getString(R.string.group_export_empty));
            return;
        }
        setResult(RESULT_OK, new Intent()
                .putExtra(EXTRA_PACKAGE, _pkg)
                .putExtra(EXTRA_EXPORT_GROUP, true));
        finish();
    }

    private void confirmDeleteGroup() {
        int count = 0;
        for (TotpEntry e : _entries) {
            String rowKey = e.sourcePackage == null ? "" : e.sourcePackage;
            if (rowKey.equals(_pkg)) {
                count++;
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_group_title)
                .setMessage(getString(R.string.delete_group_message, _currentTitle, count))
                .setPositiveButton(R.string.delete, (d, w) -> {
                    for (int i = _entries.size() - 1; i >= 0; i--) {
                        String rowKey = _entries.get(i).sourcePackage == null
                                ? "" : _entries.get(i).sourcePackage;
                        if (rowKey.equals(_pkg)) {
                            _entries.remove(i);
                        }
                    }
                    _store.save(_entries);
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
