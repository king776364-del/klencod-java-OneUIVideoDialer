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

    private TextView tvSelectedVideo;
    private Switch switchAnnounceCaller;
    private EditText etPhoneNumber;
    private ListView lvContacts;

    private final List<String> contactDisplayList = new ArrayList<>();
    private final List<String> contactNumbersList = new ArrayList<>();
    private ArrayAdapter<String> contactsAdapter;

    private TextToSpeech tts;
    private boolean ttsReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvSelectedVideo = findViewById(R.id.tvSelectedVideo);
        switchAnnounceCaller = findViewById(R.id.switchAnnounceCaller);
        Button btnSetDefaultDialer = findViewById(R.id.btnSetDefaultDialer);
        Button btnPickVideo = findViewById(R.id.btnPickVideo);
        Button btnTestVoice = findViewById(R.id.btnTestVoice);

        etPhoneNumber = findViewById(R.id.etPhoneNumber);
        lvContacts = findViewById(R.id.lvContacts);
        Button btnLoadContacts = findViewById(R.id.btnLoadContacts);
        Button btnBackspace = findViewById(R.id.btnBackspace);
        Button btnMakeCall = findViewById(R.id.btnMakeCall);

        contactsAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, contactDisplayList);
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

        btnSetDefaultDialer.setOnClickListener(v -> requestDefaultDialer());

        btnPickVideo.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("video/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(intent, REQ_PICK_VIDEO);
        });

        btnTestVoice.setOnClickListener(v -> speakCallerName("متصل تجريبي"));

        setupKeypad();

        btnBackspace.setOnClickListener(v -> {
            String current = etPhoneNumber.getText().toString();
            if (!current.isEmpty()) {
                etPhoneNumber.setText(current.substring(0, current.length() - 1));
                etPhoneNumber.setSelection(etPhoneNumber.getText().length());
            }
        });

        btnMakeCall.setOnClickListener(v -> {
            String number = etPhoneNumber.getText().toString().trim();
            if (number.isEmpty()) {
                Toast.makeText(this, "أدخل رقماً أولاً", Toast.LENGTH_SHORT).show();
                return;
            }
            placePhoneCall(number);
        });

        btnLoadContacts.setOnClickListener(v -> loadContacts());

        lvContacts.setOnItemClickListener((parent, view, position, id) -> {
            if (position >= 0 && position < contactNumbersList.size()) {
                String number = contactNumbersList.get(position);
                etPhoneNumber.setText(number);
                etPhoneNumber.setSelection(number.length());
                placePhoneCall(number);
            }
        });

        loadContacts();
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
                    etPhoneNumber.append(digit);
                    etPhoneNumber.setSelection(etPhoneNumber.getText().length());
                });
            }
        }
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

        contactDisplayList.clear();
        contactNumbersList.clear();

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
                        contactDisplayList.add((name != null ? name : "بدون اسم") + "  •  " + num);
                        contactNumbersList.add(num.trim());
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

        contactsAdapter.notifyDataSetChanged();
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

    private void requestNeededPermissions() {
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                missing.add(perm);
            }
        }
        if (!missing.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(missing.toArray(new String[0]), REQ_PERMISSIONS);
        }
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