package com.example.oneuidialer;

import android.content.Intent;
import android.telecom.Call;
import android.telecom.InCallService;

public class MyInCallService extends InCallService {

    public static Call currentCall;

    @Override
    public void onCallAdded(Call call) {
        super.onCallAdded(call);
        currentCall = call;

        Intent intent = new Intent(this, CallActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    @Override
    public void onCallRemoved(Call call) {
        super.onCallRemoved(call);
        if (currentCall == call) {
            currentCall = null;
        }
    }
}