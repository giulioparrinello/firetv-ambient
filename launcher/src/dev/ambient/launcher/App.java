package dev.ambient.launcher;

import android.app.Application;

/** Loads the language before any screen, service or receiver. */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        L.load(this);
    }
}
