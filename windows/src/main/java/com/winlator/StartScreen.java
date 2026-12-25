package com.winlator;

import android.app.Activity;
import android.view.View;

/** What the app shows over a session until the game's first window is there. */
public interface StartScreen {
    View create(Activity activity, String name, Runnable onCancel);
}
