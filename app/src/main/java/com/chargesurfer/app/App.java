package com.chargesurfer.app;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Nothing needed; service is started by tile/boot/settings.
    }
}
