package io.blockman.totpull.ui;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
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
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.blockman.totpull.R;
import io.blockman.totpull.TotpEntry;
import io.blockman.totpull.TotpGenerator;
import io.blockman.totpull.TotpStore;

/** Editor modelled on Aegis' entry dialog: same fields, same order. */
public class EditEntryActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(io.blockman.totpull.LocaleHelper.wrap(base));
    }

    public static final String EXTRA_ID = "entry_id";

    private static final String[] TYPES = {"TOTP", "HOTP", "Steam"};
    private static final String[] ALGORITHMS = {"SHA1", "SHA256", "SHA512"};

    private TotpStore _store;
    private List<TotpEntry> _entries;
    private TotpEntry _entry;
    private boolean _isNew;

    private TextView _previewCode;
    private TextView _previewCountdown;
    private TextInputEditText _name;
    private TextInputEditText _issuer;
    private MaterialAutoCompleteTextView _group;
    private TextInputEditText _note;
    private TextInputLayout _secretLayout;
    private TextInputEditText _secret;
    private View _copySecret;
    private MaterialAutoCompleteTextView _type;
    private MaterialAutoCompleteTextView _algorithm;
    private TextInputLayout _periodLayout;
    private TextInputEditText _period;
    private TextInputLayout _digitsLayout;
    private TextInputEditText _digits;
    private TextInputEditText _counter;
    private TextInputLayout _counterLayout;
    private TextInputEditText _source;
    private TextView _stats;
    private TextView _delete;

    private String _initialSnapshot = "";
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
    private final Handler _previewHandler = new Handler(Looper.getMainLooper());
    private final Runnable _previewTicker = new Runnable() {
        @Override
        public void run() {
            updateLivePreview();
            _previewHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit);
        SystemBars.applyTransparent(
                getWindow(),
                getResources().getBoolean(R.bool.light_system_bars));
        initializeViewTreeOwners();
        ViewTreeOnBackPressedDispatcherOwner.set(getWindow().getDecorView(), this);
        ViewTreeNavigationEventDispatcherOwner.set(getWindow().getDecorView(), this);
        PredictiveBackWindow.refreshProgressDispatch(getWindow());

        _store = new TotpStore(this);
        _entries = _store.load();

        bindViews();
        _secret.setTypeface(Typeface.MONOSPACE);

        String id = getIntent().getStringExtra(EXTRA_ID);
        _isNew = id == null;
        if (!_isNew) {
            for (TotpEntry candidate : _entries) {
                if (candidate.id.equals(id)) {
                    _entry = candidate;
                    break;
                }
            }
        }
        if (_entry == null) {
            _entry = new TotpEntry();
            _isNew = true;
            _entry.id = id == null ? _entry.id : id;
            _entry.type = TotpEntry.TYPE_TOTP;
        }

        TextView title = findViewById(R.id.title);
        title.setText(_isNew ? R.string.edit_title_new : R.string.edit_title);

        setupDropdown(_type, TYPES);
        setupDropdown(_algorithm, ALGORITHMS);
        setupGroupField();

        populate();
        _initialSnapshot = currentSnapshot();
        getOnBackPressedDispatcher().addCallback(this, _backCallback);
        installFieldWatchers();
        syncBackCallback();
        updateLivePreview();

        findViewById(R.id.btn_close).setOnClickListener(v -> handleExit());
        findViewById(R.id.btn_save).setOnClickListener(v -> save());
        _copySecret.setOnClickListener(v -> copySecret());

        _delete.setVisibility(_isNew ? View.GONE : View.VISIBLE);
        _delete.setOnClickListener(v -> confirmDelete());

        _type.setOnItemClickListener((parent, view, position, rowId) -> {
            onTypeChanged(TYPES[position]);
            updateLivePreview();
            syncBackCallback();
        });
        _algorithm.setOnItemClickListener((parent, view, position, rowId) -> {
            updateLivePreview();
            syncBackCallback();
        });
        _group.setOnItemClickListener((parent, view, position, rowId) -> syncBackCallback());
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        PredictiveBackWindow.refreshProgressDispatch(getWindow());
    }

    @Override
    protected void onResume() {
        super.onResume();
        _previewHandler.removeCallbacks(_previewTicker);
        _previewHandler.post(_previewTicker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        _previewHandler.removeCallbacks(_previewTicker);
    }

    private void bindViews() {
        _previewCode = findViewById(R.id.preview_code);
        _previewCountdown = findViewById(R.id.preview_countdown);
        _name = findViewById(R.id.input_name);
        _issuer = findViewById(R.id.input_issuer);
        _group = findViewById(R.id.input_group);
        _note = findViewById(R.id.input_note);
        _secretLayout = findViewById(R.id.layout_secret);
        _secret = findViewById(R.id.input_secret);
        _copySecret = findViewById(R.id.btn_copy_secret);
        _type = findViewById(R.id.input_type);
        _algorithm = findViewById(R.id.input_algorithm);
        _periodLayout = findViewById(R.id.layout_period);
        _period = findViewById(R.id.input_period);
        _digitsLayout = findViewById(R.id.layout_digits);
        _digits = findViewById(R.id.input_digits);
        _counter = findViewById(R.id.input_counter);
        _counterLayout = findViewById(R.id.layout_counter);
        _source = findViewById(R.id.input_source);
        _stats = findViewById(R.id.text_stats);
        _delete = findViewById(R.id.btn_delete);

        _period.setInputType(InputType.TYPE_CLASS_NUMBER);
        _digits.setInputType(InputType.TYPE_CLASS_NUMBER);
        _counter.setInputType(InputType.TYPE_CLASS_NUMBER);
    }

    private void installFieldWatchers() {
        TextWatcher dirtyWatcher = new TextWatcher() {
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
        };
        _name.addTextChangedListener(dirtyWatcher);
        _issuer.addTextChangedListener(dirtyWatcher);
        _group.addTextChangedListener(dirtyWatcher);
        _note.addTextChangedListener(dirtyWatcher);
        _type.addTextChangedListener(dirtyWatcher);
        _algorithm.addTextChangedListener(dirtyWatcher);

        TextWatcher previewWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                _secretLayout.setError(null);
                _periodLayout.setError(null);
                _digitsLayout.setError(null);
                updateLivePreview();
                syncBackCallback();
            }
        };
        _secret.addTextChangedListener(previewWatcher);
        _period.addTextChangedListener(previewWatcher);
        _digits.addTextChangedListener(previewWatcher);
        _counter.addTextChangedListener(previewWatcher);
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

    private void updateLivePreview() {
        String secret = TotpGenerator.normalizeSecret(text(_secret));
        if (secret.isEmpty() || !TotpGenerator.isValidBase32(secret)) {
            _previewCode.setText("— —");
            _previewCountdown.setText("");
            return;
        }

        String type = normalizeType(text(_type));
        TotpEntry temp = new TotpEntry();
        temp.secret = secret;
        temp.type = type;
        temp.algorithm = text(_algorithm).isEmpty() ? "SHA1" : text(_algorithm);

        int period = parseInt(text(_period), 30);
        int digits = parseInt(text(_digits), TotpEntry.TYPE_STEAM.equals(type) ? 5 : 6);
        if (TotpEntry.TYPE_STEAM.equals(type)) {
            period = 30;
            digits = 5;
        } else {
            if (period < 10 || period > 300 || digits < 5 || digits > 8) {
                _previewCode.setText("— —");
                _previewCountdown.setText("");
                return;
            }
        }
        temp.period = period;
        temp.digits = digits;
        temp.counter = parseLong(text(_counter), 0);

        String code = TotpGenerator.generate(temp);
        if (code == null || code.isEmpty()) {
            _previewCode.setText("— —");
            _previewCountdown.setText("");
            return;
        }

        _previewCode.setText(formatPreviewCode(code, type));
        if (TotpEntry.TYPE_HOTP.equals(type)) {
            _previewCountdown.setText("HOTP #" + temp.counter);
        } else {
            long remaining = period - ((System.currentTimeMillis() / 1000L) % period);
            _previewCountdown.setText(remaining + "s");
        }
    }

    private static String formatPreviewCode(String code, String type) {
        if (TotpEntry.TYPE_STEAM.equals(type)) {
            return code;
        }
        int len = code.length();
        if (len == 6) {
            return code.substring(0, 3) + " " + code.substring(3);
        }
        if (len == 8) {
            return code.substring(0, 4) + " " + code.substring(4);
        }
        return code;
    }

    private void copySecret() {
        String secret = TotpGenerator.normalizeSecret(text(_secret));
        if (secret.isEmpty()) {
            _secretLayout.setError(getString(R.string.secret_required));
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText("secret", secret);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            toast(getString(R.string.edit_secret_copied));
        }
    }

    private String currentSnapshot() {
        return text(_name) + "\u0000"
                + text(_issuer) + "\u0000"
                + text(_group) + "\u0000"
                + text(_note) + "\u0000"
                + text(_secret) + "\u0000"
                + text(_type) + "\u0000"
                + text(_algorithm) + "\u0000"
                + text(_period) + "\u0000"
                + text(_digits) + "\u0000"
                + text(_counter);
    }

    private boolean hasUnsavedChanges() {
        return !_initialSnapshot.equals(currentSnapshot());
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

    private void setupDropdown(MaterialAutoCompleteTextView view, String[] items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, items);
        view.setAdapter(adapter);
    }

    /** Suggests folders already used in the vault. A name that is not in the list is kept. */
    private void setupGroupField() {
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        for (TotpEntry entry : _entries) {
            if (entry.group == null) {
                continue;
            }
            String name = entry.group.trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        java.util.List<String> items = new java.util.ArrayList<>(names);
        items.sort(String.CASE_INSENSITIVE_ORDER);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, items);
        _group.setAdapter(adapter);
        _group.setThreshold(0);
        View.OnFocusChangeListener previous = _group.getOnFocusChangeListener();
        _group.setOnFocusChangeListener((v, hasFocus) -> {
            if (previous != null) {
                previous.onFocusChange(v, hasFocus);
            }
            if (hasFocus) {
                showGroupSuggestions();
            }
        });
        _group.setOnClickListener(v -> showGroupSuggestions());
    }

    private void showGroupSuggestions() {
        if (_group.getAdapter() != null && _group.getAdapter().getCount() > 0) {
            _group.showDropDown();
        }
    }

    private void populate() {
        _name.setText(_entry.name);
        _issuer.setText(_entry.issuer);
        _group.setText(_entry.group == null ? "" : _entry.group, false);
        _note.setText(_entry.note);
        _secret.setText(_entry.secret);
        _type.setText(typeLabel(_entry.type), false);
        _algorithm.setText(_entry.getAlgorithmForMac(), false);
        _period.setText(String.valueOf(_entry.period));
        _digits.setText(String.valueOf(_entry.digits));
        _counter.setText(String.valueOf(_entry.counter));

        if (_entry.sourcePackage != null && _entry.sourcePackage.length() > 0) {
            String displaySource = _entry.displaySource();
            String label = displaySource.isEmpty() || displaySource.equals(_entry.sourcePackage)
                    ? _entry.sourcePackage
                    : displaySource + "\n" + _entry.sourcePackage;
            _source.setText(label);
        } else {
            _source.setText(getString(R.string.local_source));
        }

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        String lastUsed = _entry.lastUsedAt > 0 ? fmt.format(new Date(_entry.lastUsedAt))
                : getString(R.string.never);
        _stats.setText(getString(R.string.field_usage) + ": " + _entry.usageCount
                + "\n" + getString(R.string.field_last_used) + ": " + lastUsed);

        onTypeChanged(_entry.type);
    }

    private String typeLabel(String type) {
        if (TotpEntry.TYPE_HOTP.equals(type)) {
            return "HOTP";
        }
        if (TotpEntry.TYPE_STEAM.equals(type)) {
            return "Steam";
        }
        return "TOTP";
    }

    private String normalizeType(String label) {
        if ("HOTP".equals(label)) {
            return TotpEntry.TYPE_HOTP;
        }
        if ("Steam".equals(label)) {
            return TotpEntry.TYPE_STEAM;
        }
        return TotpEntry.TYPE_TOTP;
    }

    private void onTypeChanged(String label) {
        applyTypeUi(normalizeType(label));
    }

    private void applyTypeUi(String type) {
        boolean hotp = TotpEntry.TYPE_HOTP.equals(type);
        boolean steam = TotpEntry.TYPE_STEAM.equals(type);

        _counterLayout.setVisibility(hotp ? View.VISIBLE : View.GONE);
        _period.setEnabled(!hotp && !steam);
        _digits.setEnabled(!hotp && !steam);
        _algorithm.setEnabled(!steam);
        if (steam) {
            _algorithm.setText("SHA1", false);
            _period.setText("30");
            _digits.setText("5");
        }
        _periodLayout.setError(null);
        _digitsLayout.setError(null);
    }

    private void save() {
        _secretLayout.setError(null);
        _periodLayout.setError(null);
        _digitsLayout.setError(null);

        String secret = TotpGenerator.normalizeSecret(text(_secret));
        if (secret.isEmpty()) {
            _secretLayout.setError(getString(R.string.secret_required));
            _secret.requestFocus();
            return;
        }
        if (!TotpGenerator.isValidBase32(secret)) {
            _secretLayout.setError(getString(R.string.manual_invalid));
            _secret.requestFocus();
            return;
        }

        String type = normalizeType(text(_type));

        int period = 30;
        int digits = TotpEntry.TYPE_STEAM.equals(type) ? 5 : 6;
        if (_period.isEnabled()) {
            Integer parsedPeriod = parseStrictInt(text(_period));
            if (parsedPeriod == null || parsedPeriod < 10 || parsedPeriod > 300) {
                _periodLayout.setError(getString(R.string.edit_invalid_period));
                _period.requestFocus();
                return;
            }
            period = parsedPeriod;
        }
        if (_digits.isEnabled()) {
            Integer parsedDigits = parseStrictInt(text(_digits));
            if (parsedDigits == null || parsedDigits < 5 || parsedDigits > 8) {
                _digitsLayout.setError(getString(R.string.edit_invalid_digits));
                _digits.requestFocus();
                return;
            }
            digits = parsedDigits;
        }

        _entry.secret = secret;
        _entry.type = type;
        _entry.name = text(_name);
        _entry.issuer = text(_issuer);
        _entry.group = text(_group);
        _entry.note = text(_note);
        _entry.algorithm = text(_algorithm).isEmpty() ? "SHA1" : text(_algorithm);
        _entry.period = period;
        _entry.digits = digits;
        _entry.counter = parseLong(text(_counter), 0);

        if (_entry.issuer.isEmpty()) {
            _entry.issuer = _entry.name;
        }

        boolean replaced = false;
        for (int i = 0; i < _entries.size(); i++) {
            if (_entries.get(i).id.equals(_entry.id)) {
                _entries.set(i, _entry);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            _entries.add(_entry);
        }
        _store.save(_entries);
        finish();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete_title)
                .setMessage(getString(R.string.delete_message, _entry.displayName()))
                .setPositiveButton(R.string.delete, (d, w) -> {
                    for (int i = _entries.size() - 1; i >= 0; i--) {
                        if (_entries.get(i).id.equals(_entry.id)) {
                            _entries.remove(i);
                        }
                    }
                    _store.save(_entries);
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String text(TextView view) {
        CharSequence value = view.getText();
        return value == null ? "" : value.toString().trim();
    }

    @Nullable
    private static Integer parseStrictInt(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
