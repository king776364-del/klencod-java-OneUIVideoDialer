package com.example.oneuidialer;

import android.Manifest;
import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.speech.tts.TextToSpeech;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    public static final String PREFS_NAME = "OneUIDialerPrefs";
    public static final String KEY_VIDEO_URI = "video_uri";
    public static final String KEY_ANNOUNCE_CALLER = "announce_caller";

    private static final int REQ_PICK_VIDEO = 201;
    private static final int REQ_DEFAULT_DIALER = 202;
    private static final int REQ_PERMISSIONS = 101;

    private View layoutHomeScreen;
    private View layoutKeypadPanel;
    private View layoutSettingsScreen;
    private View layoutDrawerMenu;

    private Button btnNavKeypad;
    private Button btnNavHome;

    private TextView tvDialedDisplay;
    private TextView tvSelectedVideo;
    private TextView tvSectionTitle;
    private Switch switchAnnounceCaller;
    private EditText etSearch;
    private ListView lvContacts;

    private final List<String> allContactsDisplay = new ArrayList<>();
    private final List<String> allContactsNumbers = new ArrayList<>();
    private final List<String> filteredDisplay = new ArrayList<>();
    private final List<String> filteredNumbers = new ArrayList<>();
    private ArrayAdapter<String> contactsAdapter;

    private TextToSpeech tts;
    private boolean ttsReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        layoutHomeScreen = findViewById(R.id.layoutHomeScreen);
        layoutKeypadPanel = findViewById(R.id.layoutKeypadPanel);
        layoutSettingsScreen = findViewById(R.id.layoutSettingsScreen);
        layoutDrawerMenu = findViewById(R.id.layoutDrawerMenu);

        btnNavKeypad = findViewById(R.id.btnNavKeypad);
        btnNavHome = findViewById(R.id.btnNavHome);

        tvDialedDisplay = findViewById(R.id.tvDialedDisplay);
        tvSelectedVideo = findViewById(R.id.tvSelectedVideo);
        tvSectionTitle = findViewById(R.id.tvSectionTitle);
        switchAnnounceCaller = findViewById(R.id.switchAnnounceCaller);
        etSearch = findViewById(R.id.etSearch);
        lvContacts = findViewById(R.id.lvContacts);

        Button btnOpenDrawer = findViewById(R.id.btnOpenDrawer);
        Button btnCloseDrawer = findViewById(R.id.btnCloseDrawer);
        Button btnDrawerContacts = findViewById(R.id.btnDrawerContacts);
        Button btnDrawerSettings = findViewById(R.id.btnDrawerSettings);
        Button btnDrawerClearHistory = findViewById(R.id.btnDrawerClearHistory);
        Button btnBackFromSettings = findViewById(R.id.btnBackFromSettings);
        Button btnShowContacts = findViewById(R.id.btnShowContacts);

        Button btnSetDefaultDialer = findViewById(R.id.btnSetDefaultDialer);
        Button btnPickVideo = findViewById(R.id.btnPickVideo);
        Button btnTestVoice = findViewById(R.id.btnTestVoice);
        Button btnClearHistory = findViewById(R.id.btnClearHistory);

        Button btnBackspace = findViewById(R.id.btnBackspace);
        Button btnMakeCall = findViewById(R.id.btnMakeCall);

        contactsAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, filteredDisplay);
        lvContacts.setAdapter(contactsAdapter);

        requestNeededPermissions();
        initTts();

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String savedVideo = prefs.getString(KEY_VIDEO_URI, null);
        if (savedVideo != null) {
            tvSelectedVideo.setText("الفيديو المحدد:\n" + savedVideo);
        }

        boolean announceEnabled = prefs.getBoolean(KEY_ANNOUNCE_CALLER, true);
        switchAnnounceCaller.setChecked(announceEnabled);
        switchAnnounceCaller.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs.edit().putBoolean(KEY_ANNOUNCE_CALLER, isChecked).apply());

        btnNavHome.setOnClickListener(v -> showHomeView());
        btnNavKeypad.setOnClickListener(v -> toggleKeypadView());

        btnOpenDrawer.setOnClickListener(v ->
                layoutDrawerMenu.setVisibility(
                        layoutDrawerMenu.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        btnCloseDrawer.setOnClickListener(v -> layoutDrawerMenu.setVisibility(View.GONE));

        btnDrawerContacts.setOnClickListener(v -> {
            layoutDrawerMenu.setVisibility(View.GONE);
            showHomeView();
            loadContacts();
        });

        btnDrawerSettings.setOnClickListener(v -> {
            layoutDrawerMenu.setVisibility(View.GONE);
            showSettingsView();
        });

        btnDrawerClearHistory.setOnClickListener(v -> {
            layoutDrawerMenu.setVisibility(View.GONE);
            Toast.makeText(this, "تم تحديث السجل", Toast.LENGTH_SHORT).show();
        });

        btnBackFromSettings.setOnClickListener(v -> showHomeView());

        btnSetDefaultDialer.setOnClickListener(v -> requestDefaultDialer());

        btnPickVideo.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQ_PICK_VIDEO);
        });

        btnTestVoice.setOnClickListener(v -> speakCallerName("متصل تجريبي"));
        btnClearHistory.setOnClickListener(v ->
                Toast.makeText(this, "تم مسح السجل المعروض", Toast.LENGTH_SHORT).show());

        btnShowContacts.setOnClickListener(v -> loadContacts());

        setupFilters();
        setupKeypad();

        btnBackspace.setOnClickListener(v -> {
            String current = tvDialedDisplay.getText().toString();
            if (!current.isEmpty()) {
                tvDialedDisplay.setText(current.substring(0, current.length() - 1));
            }
        });

        btnMakeCall.setOnClickListener(v -> {
            String number = tvDialedDisplay.getText().toString().trim();
            if (number.isEmpty()) {
                Toast.makeText(this, "أدخل رقماً أولاً", Toast.LENGTH_SHORT).show();
                return;
            }
            placePhoneCall(number);
        });

        lvContacts.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < filteredNumbers.size()) {
                String number = filteredNumbers.get(position);
                tvDialedDisplay.setText(number);
                placePhoneCall(number);
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterContacts(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        showHomeView();
        loadContacts();
    }

    private void showHomeView() {
        layoutHomeScreen.setVisibility(View.VISIBLE);
        layoutKeypadPanel.setVisibility(View.GONE);
        layoutSettingsScreen.setVisibility(View.GONE);
        layoutDrawerMenu.setVisibility(View.GONE);
        btnNavHome.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF32473B));
        btnNavKeypad.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF1D2621));
    }

    private void toggleKeypadView() {
        layoutDrawerMenu.setVisibility(View.GONE);
        layoutSettingsScreen.setVisibility(View.GONE);
        if (layoutKeypadPanel.getVisibility() == View.VISIBLE) {
            showHomeView();
        } else {
            layoutHomeScreen.setVisibility(View.VISIBLE);
            layoutKeypadPanel.setVisibility(View.VISIBLE);
            btnNavKeypad.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF32473B));
            btnNavHome.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF1D2621));
        }
    }

    private void showSettingsView() {
        layoutHomeScreen.setVisibility(View.GONE);
        layoutKeypadPanel.setVisibility(View.GONE);
        layoutDrawerMenu.setVisibility(View.GONE);
        layoutSettingsScreen.setVisibility(View.VISIBLE);
    }

    private void setupFilters() {
        Button btnAll = findViewById(R.id.btnFilterAll);
        Button btnMissed = findViewById(R.id.btnFilterMissed);
        Button btnContacts = findViewById(R.id.btnFilterContacts);
        Button btnAllowed = findViewById(R.id.btnFilterAllowed);
        Button btnBlocked = findViewById(R.id.btnFilterBlocked);

        btnAll.setOnClickListener(v -> {
            tvSectionTitle.setText("جهات الاتصال والسجل");
            filterContacts(etSearch.getText().toString());
        });
        btnMissed.setOnClickListener(v -> {
            tvSectionTitle.setText("مكالمات فائتة");
            filterContacts(etSearch.getText().toString());
        });
        btnContacts.setOnClickListener(v -> {
            tvSectionTitle.setText("جهات الاتصال");
            loadContacts();
        });
        btnAllowed.setOnClickListener(v -> {
            tvSectionTitle.setText("مكالمات مرغوب فيها");
            filterContacts(etSearch.getText().toString());
        });
        btnBlocked.setOnClickListener(v -> {
            tvSectionTitle.setText("مكالمات غير مرغوب فيها");
            filterContacts(etSearch.getText().toString());
        });
    }

    private void setupKeypad() {
        int[] keyIds = {
                R.id.btnKey0, R.id.btnKey1, R.id.btnKey2, R.id.btnKey3,
                R.id.btnKey4, R.id.btnKey5, R.id.btnKey6, R.id.btnKey7,
                R.id.btnKey8, R.id.btnKey9, R.id.btnKeyStar, R.id.btnKeyHash
        };
        for (int id : keyIds) {
            Button keyBtn = findViewById(id);
            if (keyBtn != null) {
                String digit = keyBtn.getText().toString();
                keyBtn.setOnClickListener(v -> {
                    String updated = tvDialedDisplay.getText().toString() + digit;
                    tvDialedDisplay.setText(updated);
                    filterContacts(updated);
                });
            }
        }
    }

    private void filterContacts(String query) {
        filteredDisplay.clear();
        filteredNumbers.clear();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < allContactsDisplay.size(); i++) {
            String row = allContactsDisplay.get(i);
            String num = allContactsNumbers.get(i);
            if (q.isEmpty() || row.toLowerCase(Locale.ROOT).contains(q) || num.contains(q)) {
                filteredDisplay.add(row);
                filteredNumbers.add(num);
            }
        }
        contactsAdapter.notifyDataSetChanged();
    }

    private void placePhoneCall(String number) {
        Intent callIntent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number)));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQ_PERMISSIONS);
            Toast.makeText(this, "امنح صلاحية إجراء المكالمات ثم حاول مجدداً", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(callIntent);
        } catch (Exception e) {
            Toast.makeText(this, "تعذر بدء المكالمة", Toast.LENGTH_SHORT).show();
        }
    }

    private void loadContacts() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_PERMISSIONS);
            Toast.makeText(this, "يرجى منح صلاحية قراءة جهات الاتصال", Toast.LENGTH_SHORT).show();
            return;
        }

        allContactsDisplay.clear();
        allContactsNumbers.clear();

        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                    },
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            if (cursor != null) {
                int nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                int numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                while (cursor.moveToNext()) {
                    String name = nameIdx >= 0 ? cursor.getString(nameIdx) : "بدون اسم";
                    String num = numIdx >= 0 ? cursor.getString(numIdx) : "";
                    if (num != null && !num.trim().isEmpty()) {
                        allContactsDisplay.add((name != null ? name : "بدون اسم") + "  •  " + num);
                        allContactsNumbers.add(num.trim());
                    }
                }
            }
        } catch (Exception e) {
            Toast.makeText(this, "تعذر قراءة جهات الاتصال", Toast.LENGTH_SHORT).show();
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        filterContacts(etSearch.getText().toString());
    }

    private void requestNeededPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.READ_PHONE_STATE);
        permissions.add(Manifest.permission.CALL_PHONE);
        permissions.add(Manifest.permission.READ_CONTACTS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.READ_MEDIA_VIDEO);
        } else {
            permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }

        List<String> missing = new ArrayList<>();
        for (String perm : permissions) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                missing.add(perm);
            }
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), REQ_PERMISSIONS);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_VIDEO && resultCode == RESULT_OK && data != null) {
            Uri videoUri = data.getData();
            if (videoUri != null) {
                try {
                    getContentResolver().takePersistableUriPermission(
                            videoUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                        .edit()
                        .putString(KEY_VIDEO_URI, videoUri.toString())
                        .apply();
                tvSelectedVideo.setText("الفيديو المحدد:\n" + videoUri.toString());
            }
        } else if (requestCode == REQ_DEFAULT_DIALER) {
            if (isDefaultDialer()) {
                Toast.makeText(this, "تم تعيين التطبيق كاتصال افتراضي", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "يرجى الموافقة لتفعيل شاشة الاتصال", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            loadContacts();
        }
    }

    private void initTts() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                Locale arabic = new Locale("ar");
                int langResult = tts.setLanguage(arabic);
                if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                ttsReady = true;
            }
        });
    }

    private void speakCallerName(String callerName) {
        if (!ttsReady || tts == null) return;
        String phrase = "اتصال وارد من " + callerName;
        tts.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "CALLER_ID");
    }

    private boolean isDefaultDialer() {
        TelecomManager tm = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
        return tm != null && getPackageName().equals(tm.getDefaultDialerPackage());
    }

    private void requestDefaultDialer() {
        if (isDefaultDialer()) {
            Toast.makeText(this, "التطبيق معيّن بالفعل كاتصال افتراضي", Toast.LENGTH_SHORT).show();
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roleManager = (RoleManager) getSystemService(Context.ROLE_SERVICE);
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                Intent intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER);
                startActivityForResult(intent, REQ_DEFAULT_DIALER);
                return;
            }
        }
        Intent intent = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER);
        intent.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
        startActivityForResult(intent, REQ_DEFAULT_DIALER);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}