package com.neuropilot.assistant;

import android.app.Activity;
import android.content.res.Configuration;
import com.neuropilot.core.DashboardPolicy;

/** Uses the original Home preference so an upgrade retains the owner's selection. */
final class AppAppearance {
    private AppAppearance() {}
    static boolean dark(Activity activity) {
        String value=activity.getSharedPreferences("MainActivity",Activity.MODE_PRIVATE).getString("home_theme","SYSTEM");
        boolean night=(activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        return DashboardPolicy.dark(DashboardPolicy.theme(value),night);
    }
    static void apply(Activity activity) {
        activity.setTheme(dark(activity)?R.style.PilotHomeDark:R.style.PilotHomeLight);
    }
    static int ink(Activity activity) { return dark(activity)?0xffedf8f5:0xff14332f; }
}
