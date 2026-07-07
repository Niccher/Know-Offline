package com.niccher.knowoffline;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

public class ThemeHelper {
    public static void applyTheme(Activity activity) {
        SharedPreferences prefs = activity.getSharedPreferences("KnowOfflinePrefs", Context.MODE_PRIVATE);
        String theme = prefs.getString("appTheme", "Dark");
        
        if ("Ocean".equals(theme)) {
            activity.setTheme(R.style.Theme_KnowOffline_Ocean);
        } else if ("AMOLED".equals(theme)) {
            activity.setTheme(R.style.Theme_KnowOffline_AMOLED);
        } else {
            activity.setTheme(R.style.Theme_KnowOffline_Dark);
        }
    }
}
