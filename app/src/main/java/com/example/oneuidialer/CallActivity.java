package com.example.oneuidialer;

import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.speech.tts.TextToSpeech;
import android.telecom.Call;
import android.telecom.VideoProfile;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.VideoView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

public class CallActivity extends AppCompatActivity {

    private VideoView videoView;
    private TextView tvCallerName, tvCallerNumber;
    private Button btnAnswer, btnReject;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private final Handler repeatHandler = new Handler(Looper.getMainLooper());
    private String callerLabelForSpeech = "رقم غير معروف";

    private final Runnable announceRunnable = new Runnable() {
        @Override
        public void run() {
            SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE);
            boolean enabled = prefs.getBoolean(MainActivity.KEY_ANNOUNCE_CALLER, true);
            if (enabled && ttsReady && MyInCallService.currentCall != null) {
                int state = MyInCallService.currentCall.getState();
                if (state == Call.STATE_RINGING) {
                    tts.speak("اتصال وارد من " + callerLabelForSpeech,
                            TextToSpeech.QUEUE_FLUSH, null, "RING_ANNOUNCE");
                    repeatHandler.postDelayed(this, 4500);
                }
            }
        }
    };

    private final Call.Callback callCallback = new Call.Callback() {
        @Override
        public void onStateChanged(Call call, int newState) {
            if (newState == Call.STATE_DISCONNECTED) {
                stopAnnouncements();
                finish();
            } else if (newState == Call.STATE_ACTIVE) {
                stopAnnouncements();
                btnAnswer.setVisibility(View.GONE);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_call);

        videoView = findViewById(R.id.videoCallBg);
        tvCallerName = findViewById(R.id.tvCallerName);
        tvCallerNumber = findViewById(R.id.tvCallerNumber);
        btnAnswer = findViewById(R.id.btnAnswer);
        btnReject = findViewById(R.id.btnReject);

        setupCallerInfo();
        setupVideoBackground();
        initTtsAndAnnounce();

        Call call = MyInCallService.currentCall;
        if (call != null) {
            call.registerCallback(callCallback);
            if (call.getState() != Call.STATE_RINGING) {
                btnAnswer.setVisibility(View.GONE);
            }
        }

        btnAnswer.setOnClickListener(v -> {
            stopAnnouncements();
            if (MyInCallService.currentCall != null) {
                MyInCallService.currentCall.answer(VideoProfile.STATE_AUDIO_ONLY);
            }
        });

        btnReject.setOnClickListener(v -> {
            stopAnnouncements();
            if (MyInCallService.currentCall != null) {
                MyInCallService.currentCall.disconnect();
            }
            finish();
        });
    }

    private void setupCallerInfo() {
        String number = "غير معروف";
        if (MyInCallService.currentCall != null && MyInCallService.currentCall.getDetails() != null) {
            Uri handle = MyInCallService.currentCall.getDetails().getHandle();
            if (handle != null && handle.getSchemeSpecificPart() != null) {
                number = handle.getSchemeSpecificPart();
            }
        }
        tvCallerNumber.setText(number);
        String contactName = lookupContactName(number);
        if (contactName != null && !contactName.isEmpty()) {
            tvCallerName.setText(contactName);
            callerLabelForSpeech = contactName;
        } else {
            tvCallerName.setText(number);
            callerLabelForSpeech = number;
        }
    }

    private String lookupContactName(String phoneNumber) {
        try {
            Uri uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(phoneNumber));
            Cursor cursor = getContentResolver().query(
                    uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cursor != null) {
                if (cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    cursor.close();
                    return name;
                }
                cursor.close();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void setupVideoBackground() {
        String uriStr = getSharedPreferences(MainActivity.PREFS_NAME, MODE_PRIVATE)
                .getString(MainActivity.KEY_VIDEO_URI, null);
        if (uriStr != null) {
            try {
                videoView.setVideoURI(Uri.parse(uriStr));
                videoView.setOnPreparedListener(mp -> {
                    mp.setLooping(true);
                    mp.setVolume(0f, 0f);
                    videoView.start();
                });
            } catch (Exception ignored) {
            }
        }
    }

    private void initTtsAndAnnounce() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                Locale arabic = new Locale("ar");
                int res = tts.setLanguage(arabic);
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts.setLanguage(Locale.getDefault());
                }
                ttsReady = true;
                repeatHandler.post(announceRunnable);
            }
        });
    }

    private void stopAnnouncements() {
        repeatHandler.removeCallbacks(announceRunnable);
        if (tts != null) {
            tts.stop();
        }
    }

    @Override
    protected void onDestroy() {
        stopAnnouncements();
        if (MyInCallService.currentCall != null) {
            MyInCallService.currentCall.unregisterCallback(callCallback);
        }
        if (tts != null) {
            tts.shutdown();
        }
        super.onDestroy();
    }
}