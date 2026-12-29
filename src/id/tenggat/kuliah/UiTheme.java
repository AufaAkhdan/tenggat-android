package id.tenggat.kuliah;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.ImageView;

final class UiTheme {
    static final String PREF_KEY = "themeMode";
    static final String MODE_SYSTEM = "system";
    static final String MODE_DARK = "dark";
    static final String MODE_LIGHT = "light";

    // Opsi B · Clean Academic — Mode Gelap
    static final UiTheme DARK = new UiTheme(
            true,
            0xFF10141D, 0xFF181F2D, 0xFF20293B, 0xFF2D3950,
            0xFFF1F5F9, 0xFF9BA9BF, 0xFF131823, 0xFF1F2838,
            0xFF1A2740, 0xFF243659, 0xFF354F7D, 0xFFF8FAFC, 0xFFCBD5E1,
            0xFF60A5FA, 0x33FBBF24, 0xFFFDE68A, 0x29FFFFFF,
            0xFF60A5FA, 0xFF08172E, 0x2960A5FA,
            0xFFFBBF24, 0x26FBBF24,
            0xFFF87171, 0x29F87171, 0x59F87171,
            0xFF34D399, 0x2634D399,
            0xFF34D399, 0x2634D399,
            0x2860A5FA, 0xFF0F172A, 0xFFF8FAFC, 0xFF34D399,
            android.R.style.Theme_Material_Dialog_Alert
    );

    // Opsi B · Clean Academic — Mode Biasa
    static final UiTheme LIGHT = new UiTheme(
            false,
            0xFFF8FAFC, 0xFFFFFFFF, 0xFFF1F5F9, 0xFFDCE4EE,
            0xFF0F172A, 0xFF475569, 0xFFFFFFFF, 0xFFEEF2F7,
            0xFFEBF3FF, 0xFFF5F9FF, 0xFFBFDBFE, 0xFF0F1B33, 0xFF3B5278,
            0xFF1D4ED8, 0xFFFEF3C7, 0xFFB45309, 0xFFCBD5E1,
            0xFF1D4ED8, 0xFFFFFFFF, 0xFFDBEAFE,
            0xFFB45309, 0xFFFEF3C7,
            0xFFB91C1C, 0xFFFEE2E2, 0xFFFCA5A5,
            0xFF047857, 0xFFD1FAE5,
            0xFF047857, 0xFFD1FAE5,
            0x221D4ED8, 0xFF0F172A, 0xFFF8FAFC, 0xFF34D399,
            android.R.style.Theme_Material_Light_Dialog_Alert
    );

    final boolean isDark;
    final int bg;
    final int surface;
    final int surfaceAlt;
    final int border;
    final int text;
    final int muted;
    final int navBg;
    final int chipBg;
    final int heroStart;
    final int heroEnd;
    final int heroBorder;
    final int heroText;
    final int heroMuted;
    final int heroAccent;
    final int heroBadgeBg;
    final int heroBadgeText;
    final int heroTrack;
    final int primary;
    final int onPrimary;
    final int primarySoft;
    final int urgent;
    final int urgentBg;
    final int overdue;
    final int overdueBg;
    final int overdueBorder;
    final int safe;
    final int safeBg;
    final int done;
    final int doneBg;
    final int ripple;
    final int snackbarBg;
    final int snackbarText;
    final int snackbarAction;
    final int dialogTheme;

    private UiTheme(
            boolean isDark,
            int bg, int surface, int surfaceAlt, int border,
            int text, int muted, int navBg, int chipBg,
            int heroStart, int heroEnd, int heroBorder, int heroText, int heroMuted,
            int heroAccent, int heroBadgeBg, int heroBadgeText, int heroTrack,
            int primary, int onPrimary, int primarySoft,
            int urgent, int urgentBg,
            int overdue, int overdueBg, int overdueBorder,
            int safe, int safeBg,
            int done, int doneBg,
            int ripple, int snackbarBg, int snackbarText, int snackbarAction,
            int dialogTheme) {
        this.isDark = isDark;
        this.bg = bg;
        this.surface = surface;
        this.surfaceAlt = surfaceAlt;
        this.border = border;
        this.text = text;
        this.muted = muted;
        this.navBg = navBg;
        this.chipBg = chipBg;
        this.heroStart = heroStart;
        this.heroEnd = heroEnd;
        this.heroBorder = heroBorder;
        this.heroText = heroText;
        this.heroMuted = heroMuted;
        this.heroAccent = heroAccent;
        this.heroBadgeBg = heroBadgeBg;
        this.heroBadgeText = heroBadgeText;
        this.heroTrack = heroTrack;
        this.primary = primary;
        this.onPrimary = onPrimary;
        this.primarySoft = primarySoft;
        this.urgent = urgent;
        this.urgentBg = urgentBg;
        this.overdue = overdue;
        this.overdueBg = overdueBg;
        this.overdueBorder = overdueBorder;
        this.safe = safe;
        this.safeBg = safeBg;
        this.done = done;
        this.doneBg = doneBg;
        this.ripple = ripple;
        this.snackbarBg = snackbarBg;
        this.snackbarText = snackbarText;
        this.snackbarAction = snackbarAction;
        this.dialogTheme = dialogTheme;
    }

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("tenggat", Context.MODE_PRIVATE);
    }

    static String getPreference(Context context) {
        String value = preferences(context).getString(PREF_KEY, MODE_SYSTEM);
        if (MODE_DARK.equals(value) || MODE_LIGHT.equals(value) || MODE_SYSTEM.equals(value)) {
            return value;
        }
        return MODE_SYSTEM;
    }

    static void setPreference(Context context, String mode) {
        String safeMode = MODE_DARK.equals(mode) || MODE_LIGHT.equals(mode) ? mode : MODE_SYSTEM;
        preferences(context).edit().putString(PREF_KEY, safeMode).apply();
    }

    static UiTheme resolve(Context context) {
        String pref = getPreference(context);
        if (MODE_DARK.equals(pref)) return DARK;
        if (MODE_LIGHT.equals(pref)) return LIGHT;
        int nightMask = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightMask == Configuration.UI_MODE_NIGHT_YES ? DARK : LIGHT;
    }

    static UiTheme toggleQuickMode(Context context) {
        UiTheme next = resolve(context).isDark ? LIGHT : DARK;
        setPreference(context, next.isDark ? MODE_DARK : MODE_LIGHT);
        return next;
    }

    @SuppressWarnings("deprecation")
    static void applySystemBars(Activity activity, UiTheme theme) {
        Window window = activity.getWindow();
        window.setStatusBarColor(theme.bg);
        window.setNavigationBarColor(theme.navBg);
        View decor = window.getDecorView();
        decor.setBackgroundColor(theme.bg);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(theme.isDark ? 0 : mask, mask);
            }
        } else {
            int flags = decor.getSystemUiVisibility();
            int lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(theme.isDark ? (flags & ~lightFlags) : (flags | lightFlags));
        }
    }

    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(Context context, int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(context, radiusDp));
        if (strokeDp > 0) shape.setStroke(dp(context, strokeDp), strokeColor);
        return shape;
    }

    static RippleDrawable ripple(Context context, int fill, int radiusDp, int strokeColor, int rippleColor) {
        GradientDrawable base = rounded(context, fill, radiusDp, strokeColor, strokeColor == 0 ? 0 : 1);
        GradientDrawable mask = rounded(context, 0xFFFFFFFF, radiusDp, 0, 0);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), base, mask);
    }

    static GradientDrawable heroBackground(Context context, UiTheme theme) {
        GradientDrawable shape = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{theme.heroStart, theme.heroEnd}
        );
        shape.setCornerRadius(dp(context, 18));
        shape.setStroke(dp(context, 1), theme.heroBorder);
        return shape;
    }

    static GradientDrawable topRounded(Context context, int fill, int radiusDp, int strokeColor) {
        float r = dp(context, radiusDp);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        if (strokeColor != 0) shape.setStroke(dp(context, 1), strokeColor);
        return shape;
    }

    static ImageView iconView(Context context, int resId, int tint, int sizeDp) {
        ImageView view = new ImageView(context);
        view.setImageResource(resId);
        view.setImageTintList(ColorStateList.valueOf(tint));
        int size = dp(context, sizeDp);
        view.setLayoutParams(new android.widget.LinearLayout.LayoutParams(size, size));
        return view;
    }
}
