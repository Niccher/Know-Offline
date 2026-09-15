package com.niccher.knowoffline;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import com.google.android.material.color.DynamicColors;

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
        DynamicColors.applyToActivityIfAvailable(activity);
    }
    
    public static int resolveColorAttr(Context context, int attrResId) {
        android.util.TypedValue typedValue = new android.util.TypedValue();
        context.getTheme().resolveAttribute(attrResId, typedValue, true);
        return typedValue.data;
    }
}
