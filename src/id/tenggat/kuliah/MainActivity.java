package id.tenggat.kuliah;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.UnaryOperator;

public final class MainActivity extends Activity {
    private static final int REQUEST_NOTIFICATIONS = 1;
    private static final int REQUEST_PROFILE_PHOTO = 2;
    private static final int REQUEST_EXPORT = 3;
    private static final int REQUEST_IMPORT = 4;
    private static final int REQUEST_INSTALL_SOURCE = 5;
    private static final ExecutorService BACKUP_IO = Executors.newSingleThreadExecutor();
    private static final ExecutorService UPDATE_IO = Executors.newSingleThreadExecutor();
    private static final String UPDATE_CHECK_DAY = "updateCheckDay";
    private static boolean downloadingUpdate;

    private static final int TAB_TASKS = 0;
    private static final int TAB_CALENDAR = 1;
    private static final int TAB_SETTINGS = 2;

    private static final int ALL = 0;
    private static final int OPEN = 1;
    private static final int DONE = 2;

    private static final String PROFILE_NAME = "profileName";
    private static final String PROFILE_NIM = "profileNim";
    private static final String PROFILE_PROGRAM = "profileProgram";
    private static final String PROFILE_PHOTO_REVISION = "profilePhotoRevision";
    private static final long SNACKBAR_DURATION = 4_000L;

    private static final ExecutorService PROFILE_PHOTO_IO = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter TODAY =
            DateTimeFormatter.ofPattern("EEEE, d MMMM", Reminders.INDONESIAN);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<TextView, Task> statusLabels = new LinkedHashMap<>();
    private final Map<TextView, Task> courseLabels = new LinkedHashMap<>();
    private final Set<String> animatingDeletes = new HashSet<>();

    private final Runnable hideSnackbar = this::dismissSnackbar;
    private final Runnable profilePhotoUpdate = this::refreshProfilePhoto;
    private final Runnable courseUpdate = () -> {
        if (this.activeTab == TAB_TASKS) {
            if (this.searchQuery.trim().isEmpty()) updateLiveTimes();
            else renderTaskListOnly();
        }
        if (this.activeTab == TAB_CALENDAR) renderCurrentTab();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener courseNamesListener =
            (preferences, key) -> {
                handler.removeCallbacks(courseUpdate);
                handler.post(courseUpdate);
            };
    private final Runnable calendarUpdate = () -> {
        loadTasks();
        renderCurrentTab();
        CourseNames.resolve(this, this.tasks);
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener =
            (preferences, key) -> {
                if (CalendarSync.LINK.equals(key) || CalendarSync.STATUS.equals(key)
                        || CalendarSync.LAST_SYNC.equals(key)) {
                    handler.removeCallbacks(calendarUpdate);
                    handler.post(calendarUpdate);
                } else if (PROFILE_PHOTO_REVISION.equals(key)) {
                    handler.post(profilePhotoUpdate);
                } else if (UpdateApk.BUILD.equals(key)) {
                    handler.post(() -> {
                        if (this.foreground && this.activeTab == TAB_SETTINGS) renderCurrentTab();
                    });
                }
            };
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            if (activeTab == TAB_TASKS) updateLiveTimes();
            handler.postDelayed(this, 15_000);
        }
    };

    private TaskStore store;
    private UiTheme theme;
    private List<Task> tasks = new ArrayList<>();
    private boolean storageReadable = true;

    private int activeTab = TAB_TASKS;
    private int filter = ALL;
    private boolean showGroups;
    private boolean searchOpen;
    private String searchQuery = "";
    private YearMonth calendarMonth = YearMonth.now();
    private LocalDate selectedCalendarDate = LocalDate.now();

    private int insetTop;
    private int insetBottom;
    private int insetLeft;
    private int insetRight;

    // Layout references rebuilt on theme change
    private LinearLayout contentContainer;
    private ScrollView mainScroll;
    private LinearLayout bottomNav;
    private LinearLayout fab;
    private LinearLayout snackbar;
    private TextView snackbarText;
    private TextView snackbarAction;
    private Runnable pendingUndo;

    // Dynamic task tab references
    private TextView dateLabel;
    private TextView heroTitle;
    private TextView heroMeta;
    private TextView heroPill;
    private TextView heroKicker;
    private View heroProgressFill;
    private LinearLayout rowsContainer;
    private TextView countPersonalView;
    private TextView countGroupView;
    private TextView doneFilterChip;
    private LinearLayout selesaiBar;
    private TextView selesaiBarTitle;
    private ImageView headerAvatarImage;
    private TextView headerAvatarInitials;
    private ImageView profileSheetAvatar;
    private TextView profileSheetInitials;
    private TextView profileSheetChoose;
    private TextView profileSheetRemove;
    private boolean profilePhotoBusy;
    private Bitmap currentPhoto;
    private Dialog activeSheet;

    private String pendingDeepLinkTaskId;
    private boolean pendingWidgetAdd;
    private boolean foreground;
    private boolean checkingUpdate;
    private boolean manualUpdateRequested;
    private UpdateCheck pendingUpdate;
    private UpdateCheck lastFoundUpdate;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            activeTab = state.getInt("activeTab", TAB_TASKS);
            filter = state.getInt("filter", ALL);
            showGroups = state.getBoolean("showGroups", false);
            searchOpen = state.getBoolean("searchOpen", false);
            searchQuery = state.getString("searchQuery", "");
            calendarMonth = YearMonth.parse(state.getString("calendarMonth", calendarMonth.toString()));
            selectedCalendarDate = LocalDate.parse(
                    state.getString("selectedCalendarDate", selectedCalendarDate.toString()));
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        store = new TaskStore(this);
        theme = UiTheme.resolve(this);
        currentPhoto = ProfilePhoto.peekCached();

        captureDeepLink(getIntent());
        buildShell();
        loadTasks();
        loadPhotoAsync();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureDeepLink(intent);
        handlePendingDeepLink();
    }

    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        UiTheme resolved = UiTheme.resolve(this);
        if (resolved.isDark != theme.isDark) {
            theme = resolved;
            buildShell();
        } else {
            UiTheme.applySystemBars(this, theme);
        }
        preferences().registerOnSharedPreferenceChangeListener(prefsListener);
        CourseNames.preferences(this).registerOnSharedPreferenceChangeListener(courseNamesListener);
        CalendarSync.ensureJob(this);
        DailySummary.ensure(this);
        refreshReminders();
        CourseNames.resolve(this, this.tasks);
        loadPhotoAsync();
        renderCurrentTab();
        handlePendingDeepLink();
        handler.removeCallbacks(clock);
        handler.post(clock);
        checkForUpdate(false);
        presentUpdate();
    }

    @Override protected void onPause() {
        foreground = false;
        handler.removeCallbacks(clock);
        preferences().unregisterOnSharedPreferenceChangeListener(prefsListener);
        CourseNames.preferences(this).unregisterOnSharedPreferenceChangeListener(courseNamesListener);
        handler.removeCallbacks(calendarUpdate);
        handler.removeCallbacks(courseUpdate);
        handler.removeCallbacks(profilePhotoUpdate);
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(hideSnackbar);
        dismissActiveSheet();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("activeTab", activeTab);
        state.putInt("filter", filter);
        state.putBoolean("showGroups", showGroups);
        state.putBoolean("searchOpen", searchOpen);
        state.putString("searchQuery", searchQuery);
        state.putString("calendarMonth", calendarMonth.toString());
        state.putString("selectedCalendarDate", selectedCalendarDate.toString());
        super.onSaveInstanceState(state);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == REQUEST_NOTIFICATIONS) {
            preferences().edit().putBoolean("askedNotifications", true).apply();
            refreshReminders();
            renderCurrentTab();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQUEST_INSTALL_SOURCE) {
            if (getPackageManager().canRequestPackageInstalls()) restartToUpdate();
            else showSnackbar("Izin memasang update untuk DueKu belum diaktifkan.", null, null);
            return;
        }
        if (request == REQUEST_EXPORT || request == REQUEST_IMPORT) {
            if (result == RESULT_OK && data != null && data.getData() != null) {
                Uri file = data.getData();
                if ("content".equals(file.getScheme())) handleBackupFile(request, file);
                else showSnackbar("Pilih file melalui pemilih dokumen Android.", null, null);
            }
            return;
        }
        if (request != REQUEST_PROFILE_PHOTO || result != RESULT_OK) return;
        Uri photo = data == null ? null : data.getData();
        if (photo == null || !"content".equals(photo.getScheme())) {
            showSnackbar("Foto tidak dapat dibuka. Pilih foto lain.", null, null);
            return;
        }
        changeProfilePhoto(photo);
    }

    private SharedPreferences preferences() {
        return getSharedPreferences("tenggat", MODE_PRIVATE);
    }

    private void captureDeepLink(Intent intent) {
        if (intent == null) return;
        if (DeadlineWidget.ADD_TASK.equals(intent.getAction())) {
            pendingWidgetAdd = true;
            intent.setAction(null);
        }
        String taskId = intent.getStringExtra(Reminders.EXTRA_TASK_ID);
        if (taskId != null && !taskId.isEmpty()) {
            pendingDeepLinkTaskId = taskId;
            intent.removeExtra(Reminders.EXTRA_TASK_ID);
        }
    }

    private void handlePendingDeepLink() {
        if (!pendingWidgetAdd && pendingDeepLinkTaskId == null) return;
        // onNewIntent can precede onResume after a background sync.
        dismissActiveSheet();
        loadTasks();
        boolean add = pendingWidgetAdd;
        Task target = add || !storageReadable ? null : taskById(pendingDeepLinkTaskId);
        pendingWidgetAdd = false;
        pendingDeepLinkTaskId = null;

        activeTab = TAB_TASKS;
        showGroups = target != null && target.group;
        searchOpen = false;
        searchQuery = "";
        filter = ALL;
        renderCurrentTab();
        if (!storageReadable) return;
        if (add) openTaskEditorSheet(null);
        else if (target != null) openTaskDetailSheet(target);
        else showSnackbar("Tugas sudah tidak tersedia.", null, null);
    }

    private void loadTasks() {
        try {
            tasks = store.read();
            storageReadable = true;
        } catch (IllegalStateException error) {
            storageReadable = false;
        }
    }

    private void refreshReminders() {
        try {
            Reminders.refresh(this);
            loadTasks();
        } catch (IllegalStateException error) {
            storageReadable = false;
        }
    }

    private void loadPhotoAsync() {
        ProfilePhoto.loadAsync(this, bitmap -> {
            if (isDestroyed()) return;
            currentPhoto = bitmap;
            applyPhotoToViews();
        });
    }

    private void refreshProfilePhoto() {
        ProfilePhoto.read(this);
        loadPhotoAsync();
    }

    private void applyThemeChange(UiTheme next, String snackbarMessage) {
        DeadlineWidget.refresh(this);
        theme = next;
        dismissActiveSheet();
        buildShell();
        renderCurrentTab();
        if (snackbarMessage != null) {
            showSnackbar(snackbarMessage, null, null);
        }
    }

    @SuppressWarnings("deprecation")
    private void buildShell() {
        UiTheme.applySystemBars(this, theme);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(theme.bg);

        LinearLayout shell = column();
        shell.setBackgroundColor(theme.bg);

        mainScroll = new ScrollView(this);
        mainScroll.setFillViewport(true);
        mainScroll.setBackgroundColor(theme.bg);
        mainScroll.setVerticalScrollBarEnabled(false);

        contentContainer = column();
        mainScroll.addView(contentContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        shell.addView(mainScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bottomNav = buildBottomNav();
        shell.addView(bottomNav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(shell, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Extended FAB (+ Tugas)
        fab = new LinearLayout(this);
        fab.setOrientation(LinearLayout.HORIZONTAL);
        fab.setGravity(Gravity.CENTER_VERTICAL);
        fab.setMinimumHeight(dp(48));
        fab.setPadding(dp(16), dp(12), dp(18), dp(12));
        fab.setBackground(UiTheme.ripple(this, theme.primary, 16, 0, 0x33FFFFFF));
        fab.setElevation(dp(6));
        fab.setClickable(true);
        fab.setFocusable(true);
        fab.setContentDescription("Tambah tugas baru");
        fab.addView(UiTheme.iconView(this, R.drawable.ic_plus, theme.onPrimary, 18));
        TextView fabLabel = label("Tugas", 14, theme.onPrimary, true);
        LinearLayout.LayoutParams fabLabelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fabLabelParams.setMarginStart(dp(6));
        fab.addView(fabLabel, fabLabelParams);
        fab.setOnClickListener(view -> openTaskEditorSheet(null));
        root.addView(fab, fabLayoutParams());

        // Floating Undo Snackbar
        snackbar = new LinearLayout(this);
        snackbar.setOrientation(LinearLayout.HORIZONTAL);
        snackbar.setGravity(Gravity.CENTER_VERTICAL);
        snackbar.setMinimumHeight(dp(48));
        snackbar.setPadding(dp(16), dp(10), dp(12), dp(10));
        snackbar.setBackground(UiTheme.rounded(this, theme.snackbarBg, 14, 0xFF334155, 1));
        snackbar.setElevation(dp(8));
        snackbar.setVisibility(View.GONE);
        snackbarText = label("", 13, theme.snackbarText, true);
        snackbarText.setMaxLines(2);
        snackbarText.setEllipsize(TextUtils.TruncateAt.END);
        snackbar.addView(snackbarText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        snackbarAction = label("Urungkan", 13, theme.snackbarAction, true);
        snackbarAction.setPadding(dp(12), dp(8), dp(8), dp(8));
        snackbarAction.setMinHeight(dp(40));
        snackbarAction.setGravity(Gravity.CENTER);
        snackbarAction.setOnClickListener(view -> {
            Runnable action = pendingUndo;
            dismissSnackbar();
            if (action != null) action.run();
        });
        snackbar.addView(snackbarAction, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(snackbar, snackbarLayoutParams());

        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                insetTop = bars.top;
                insetBottom = bars.bottom;
                insetLeft = bars.left;
                insetRight = bars.right;
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottom = insets.getSystemWindowInsetBottom();
                insetLeft = insets.getSystemWindowInsetLeft();
                insetRight = insets.getSystemWindowInsetRight();
            }
            applyShellInsets();
            return insets;
        });

        setContentView(root);
        applyShellInsets();
        root.requestApplyInsets();
    }

    private FrameLayout.LayoutParams fabLayoutParams() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        params.rightMargin = dp(16) + insetRight;
        params.bottomMargin = dp(74) + insetBottom;
        return params;
    }

    private FrameLayout.LayoutParams snackbarLayoutParams() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        params.leftMargin = dp(14) + insetLeft;
        params.rightMargin = dp(14) + insetRight;
        params.bottomMargin = dp(74) + insetBottom;
        return params;
    }

    private void applyShellInsets() {
        if (contentContainer != null) {
            int extraBottom = activeTab == TAB_TASKS ? dp(84) : dp(20);
            contentContainer.setPadding(
                    dp(16) + insetLeft,
                    dp(16) + insetTop,
                    dp(16) + insetRight,
                    extraBottom);
        }
        if (bottomNav != null) {
            bottomNav.setPadding(
                    dp(8) + insetLeft,
                    dp(6),
                    dp(8) + insetRight,
                    dp(6) + insetBottom);
        }
        if (fab != null) fab.setLayoutParams(fabLayoutParams());
        if (snackbar != null) snackbar.setLayoutParams(snackbarLayoutParams());
    }

    private LinearLayout buildBottomNav() {
        LinearLayout bar = column();
        bar.setBackgroundColor(theme.navBg);

        View topLine = new View(this);
        topLine.setBackgroundColor(theme.border);
        bar.addView(topLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        LinearLayout items = row();
        items.setGravity(Gravity.CENTER_VERTICAL);
        items.setMinimumHeight(dp(58));
        items.addView(navItem(TAB_TASKS, "Tugas", R.drawable.ic_tasks),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        items.addView(navItem(TAB_CALENDAR, "Kalender", R.drawable.ic_calendar),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        items.addView(navItem(TAB_SETTINGS, "Pengingat", R.drawable.ic_sliders),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(items, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    private LinearLayout navItem(int tabIndex, String title, int iconResId) {
        boolean active = activeTab == tabIndex;
        LinearLayout item = column();
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(48));
        item.setPadding(dp(4), dp(4), dp(4), dp(2));
        item.setClickable(true);
        item.setFocusable(true);
        item.setSelected(active);
        item.setBackground(UiTheme.ripple(this, 0x00000000, 12, 0, theme.ripple));
        item.setOnClickListener(view -> {
            if (activeTab == tabIndex) return;
            activeTab = tabIndex;
            renderCurrentTab();
            mainScroll.scrollTo(0, 0);
        });

        LinearLayout pill = row();
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(16), dp(4), dp(16), dp(4));
        if (active) {
            pill.setBackground(UiTheme.rounded(this, theme.primarySoft, 99, 0, 0));
        }
        int tint = active ? theme.primary : theme.muted;
        pill.addView(UiTheme.iconView(this, iconResId, tint, 20));
        item.addView(pill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = label(title, 12, tint, active);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(2);
        item.addView(label, labelParams);
        return item;
    }

    private void rebuildBottomNavSelection() {
        LinearLayout parent = (LinearLayout) bottomNav.getParent();
        int idx = parent.indexOfChild(bottomNav);
        parent.removeViewAt(idx);
        bottomNav = buildBottomNav();
        parent.addView(bottomNav, idx, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void renderCurrentTab() {
        if (contentContainer == null) return;
        statusLabels.clear();
        courseLabels.clear();
        contentContainer.removeAllViews();
        rebuildBottomNavSelection();
        applyShellInsets();

        fab.setVisibility(activeTab == TAB_TASKS && storageReadable ? View.VISIBLE : View.GONE);

        if (activeTab == TAB_TASKS) {
            renderTasksTab();
        } else if (activeTab == TAB_CALENDAR) {
            renderCalendarTab();
        } else {
            renderSettingsTab();
        }
    }

    // ==================== TAB 0: TUGAS ====================

    private void renderTasksTab() {
        String name = preferences().getString(PROFILE_NAME, "").trim();
        String greeting = name.isEmpty() ? getString(R.string.app_name) : "Halo, " + name;
        LinearLayout header = buildTopHeader(TODAY.format(ZonedDateTime.now()), greeting, true);
        dateLabel = (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(0);
        contentContainer.addView(header);

        // Conditional permission alert banner (only when notifications or exact alarms off)
        boolean notifOk = Reminders.notificationsAllowed(this);
        boolean exactOk = Reminders.exactAlarmsAllowed(this);
        if (!notifOk || !exactOk) {
            LinearLayout banner = row();
            banner.setGravity(Gravity.CENTER_VERTICAL);
            banner.setPadding(dp(12), dp(10), dp(10), dp(10));
            banner.setBackground(UiTheme.rounded(this, theme.urgentBg, 14, theme.urgent, 1));
            banner.addView(UiTheme.iconView(this, R.drawable.ic_alert, theme.urgent, 18));

            String msg = !notifOk ? "Notifikasi belum diizinkan"
                    : "Izin alarm tepat waktu belum aktif";
            TextView msgView = label(msg, 12, theme.text, true);
            LinearLayout.LayoutParams msgParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            msgParams.setMarginStart(dp(8));
            msgParams.setMarginEnd(dp(8));
            banner.addView(msgView, msgParams);

            TextView cta = label("Aktifkan", 12, theme.isDark ? 0xFF1A1205 : 0xFFFFFFFF, true);
            cta.setGravity(Gravity.CENTER);
            cta.setMinimumHeight(dp(36));
            cta.setPadding(dp(12), dp(6), dp(12), dp(6));
            cta.setBackground(UiTheme.ripple(this, theme.urgent, 10, 0, 0x22000000));
            cta.setClickable(true);
            cta.setFocusable(true);
            cta.setOnClickListener(view -> {
                if (!notifOk) requestNotifications();
                else openExactAlarmSettings();
            });
            banner.addView(cta);
            addWithTopMargin(contentContainer, banner, 12);
        }

        // Hero Card (Tenggat terdekat)
        LinearLayout hero = column();
        hero.setPadding(dp(16), dp(15), dp(16), dp(15));
        hero.setBackground(UiTheme.heroBackground(this, theme));
        hero.setClickable(true);
        hero.setFocusable(true);
        hero.setOnClickListener(view -> {
            Task next = findNextUpcomingTask(System.currentTimeMillis());
            if (next != null) openTaskDetailSheet(next);
            else openTaskEditorSheet(null);
        });

        LinearLayout heroTop = row();
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroTop.addView(UiTheme.iconView(this, R.drawable.ic_clock, theme.heroAccent, 14));
        heroKicker = label("", 12, theme.heroAccent, true);
        LinearLayout.LayoutParams kickerParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        kickerParams.setMarginStart(dp(6));
        heroTop.addView(heroKicker, kickerParams);

        heroPill = label("", 12, theme.heroBadgeText, true);
        heroPill.setPadding(dp(9), dp(3), dp(9), dp(3));
        heroPill.setBackground(UiTheme.rounded(this, theme.heroBadgeBg, 99, 0, 0));
        heroTop.addView(heroPill);
        hero.addView(heroTop);

        heroTitle = label("", 18, theme.heroText, true);
        addWithTopMargin(hero, heroTitle, 8);
        heroMeta = label("", 13, theme.heroMuted, false);
        addWithTopMargin(hero, heroMeta, 3);

        LinearLayout progressRow = row();
        progressRow.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout track = new FrameLayout(this);
        track.setBackground(UiTheme.rounded(this, theme.heroTrack, 99, 0, 0));
        heroProgressFill = new View(this);
        heroProgressFill.setBackground(UiTheme.rounded(this, theme.heroAccent, 99, 0, 0));
        track.addView(heroProgressFill, new FrameLayout.LayoutParams(dp(40), dp(6)));
        progressRow.addView(track, new LinearLayout.LayoutParams(0, dp(6), 1f));

        String scheduleTag = Reminders.scheduleLabel(Reminders.getSchedule(this));
        TextView scheduleBadge = label("Alarm " + scheduleTag, 12, theme.heroMuted, true);
        LinearLayout.LayoutParams sbParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbParams.setMarginStart(dp(10));
        progressRow.addView(scheduleBadge, sbParams);
        addWithTopMargin(hero, progressRow, 12);

        addWithTopMargin(contentContainer, hero, 14);

        // Segmented control: Pribadi | Kelompok
        LinearLayout segmented = row();
        segmented.setPadding(dp(4), dp(4), dp(4), dp(4));
        segmented.setBackground(UiTheme.rounded(this, theme.surface, 16, theme.border, 1));
        View personalSeg = segmentItem("Pribadi", !showGroups, () -> {
            if (!showGroups) return;
            showGroups = false;
            renderCurrentTab();
        }, true);
        View groupSeg = segmentItem("Kelompok", showGroups, () -> {
            if (showGroups) return;
            showGroups = true;
            renderCurrentTab();
        }, false);
        segmented.addView(personalSeg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams groupParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        groupParams.setMarginStart(dp(4));
        segmented.addView(groupSeg, groupParams);
        addWithTopMargin(contentContainer, segmented, 14);

        // Filter row: Semua | Aktif | Selesai (N) + Search toggle
        LinearLayout filterRow = row();
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout chips = row();
        chips.addView(filterChip("Semua", filter == ALL, () -> {
            if (filter == ALL) return;
            filter = ALL;
            renderTaskListOnly();
        }));
        LinearLayout.LayoutParams openChipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        openChipParams.setMarginStart(dp(6));
        chips.addView(filterChip("Aktif", filter == OPEN, () -> {
            if (filter == OPEN) return;
            filter = OPEN;
            renderTaskListOnly();
        }), openChipParams);
        doneFilterChip = filterChip("Selesai", filter == DONE, () -> {
            if (filter == DONE) return;
            filter = DONE;
            renderTaskListOnly();
        });
        LinearLayout.LayoutParams doneChipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        doneChipParams.setMarginStart(dp(6));
        chips.addView(doneFilterChip, doneChipParams);
        filterRow.addView(chips, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View searchToggle = iconSquareButton(
                searchOpen ? R.drawable.ic_close : R.drawable.ic_search,
                searchOpen ? theme.primary : theme.surface,
                searchOpen ? theme.onPrimary : theme.muted,
                searchOpen ? 0 : theme.border,
                searchOpen ? "Tutup pencarian" : "Cari tugas",
                () -> {
                    searchOpen = !searchOpen;
                    if (!searchOpen) searchQuery = "";
                    renderCurrentTab();
                });
        filterRow.addView(searchToggle);
        addWithTopMargin(contentContainer, filterRow, 12);

        // Expandable live search bar
        if (searchOpen) {
            LinearLayout searchBox = row();
            searchBox.setGravity(Gravity.CENTER_VERTICAL);
            searchBox.setPadding(dp(12), dp(2), dp(6), dp(2));
            searchBox.setMinimumHeight(dp(48));
            searchBox.setBackground(UiTheme.rounded(this, theme.surface, 14, theme.primary, 1));
            searchBox.addView(UiTheme.iconView(this, R.drawable.ic_search, theme.muted, 18));

            EditText searchInput = new EditText(this);
            searchInput.setSingleLine(true);
            searchInput.setBackground(null);
            searchInput.setTextSize(14);
            searchInput.setTextColor(theme.text);
            searchInput.setHintTextColor(theme.muted);
            searchInput.setHint("Cari tugas atau mata kuliah…");
            searchInput.setText(searchQuery);
            searchInput.setSelection(searchQuery.length());
            LinearLayout.LayoutParams siParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            siParams.setMarginStart(dp(8));
            searchBox.addView(searchInput, siParams);

            View clearBtn = iconSquareButton(R.drawable.ic_close, 0x00000000, theme.muted, 0,
                    "Bersihkan pencarian", () -> {
                        searchQuery = "";
                        searchInput.setText("");
                        renderTaskListOnly();
                    });
            clearBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
            searchBox.addView(clearBtn);

            searchInput.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    searchQuery = s.toString();
                    clearBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    renderTaskListOnly();
                }
            });
            addWithTopMargin(contentContainer, searchBox, 10);
        }

        // Completed bulk action bar (strictly shown on filter == DONE when tasks exist)
        selesaiBar = row();
        selesaiBar.setGravity(Gravity.CENTER_VERTICAL);
        selesaiBar.setPadding(dp(14), dp(10), dp(10), dp(10));
        selesaiBar.setBackground(UiTheme.rounded(this, theme.surface, 14, theme.border, 1));
        LinearLayout barText = column();
        selesaiBarTitle = label("", 14, theme.text, true);
        barText.addView(selesaiBarTitle);
        barText.addView(label("Ketuk ikon sampah untuk hapus", 12, theme.muted, false));
        selesaiBar.addView(barText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout deleteAllBtn = row();
        deleteAllBtn.setGravity(Gravity.CENTER_VERTICAL);
        deleteAllBtn.setMinimumHeight(dp(40));
        deleteAllBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        deleteAllBtn.setBackground(UiTheme.ripple(this, theme.overdueBg, 10, theme.overdueBorder, theme.ripple));
        deleteAllBtn.setClickable(true);
        deleteAllBtn.setFocusable(true);
        deleteAllBtn.setContentDescription("Hapus semua tugas selesai");
        deleteAllBtn.addView(UiTheme.iconView(this, R.drawable.ic_trash, theme.overdue, 16));
        TextView delAllLabel = label("Hapus semua", 12, theme.overdue, true);
        LinearLayout.LayoutParams delParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        delParams.setMarginStart(dp(6));
        deleteAllBtn.addView(delAllLabel, delParams);
        deleteAllBtn.setOnClickListener(view -> deleteAllCompletedInSection());
        selesaiBar.addView(deleteAllBtn);
        selesaiBar.setVisibility(View.GONE);
        addWithTopMargin(contentContainer, selesaiBar, 12);

        rowsContainer = column();
        addWithTopMargin(contentContainer, rowsContainer, 10);

        renderTaskListOnly();
    }

    private LinearLayout segmentItem(String title, boolean active, Runnable action, boolean isPersonal) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(44));
        item.setPadding(dp(8), dp(8), dp(8), dp(8));
        item.setClickable(true);
        item.setFocusable(true);
        item.setSelected(active);
        item.setBackground(UiTheme.ripple(this, active ? theme.primary : 0x00000000, 12, 0, theme.ripple));
        item.setOnClickListener(view -> action.run());

        TextView text = label(title, 13, active ? theme.onPrimary : theme.muted, true);
        item.addView(text);

        TextView count = label("0", 12, active ? theme.onPrimary : theme.muted, true);
        count.setPadding(dp(7), dp(2), dp(7), dp(2));
        count.setBackground(UiTheme.rounded(this,
                active ? (theme.isDark ? 0x26000000 : 0x33FFFFFF) : theme.chipBg, 99, 0, 0));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMarginStart(dp(6));
        item.addView(count, cp);

        if (isPersonal) countPersonalView = count;
        else countGroupView = count;
        return item;
    }

    private TextView filterChip(String title, boolean active, Runnable action) {
        TextView chip = label(title, 12, active ? theme.text : theme.muted, true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinimumHeight(dp(38));
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setSelected(active);
        styleFilterChip(chip, active);
        chip.setOnClickListener(view -> action.run());
        return chip;
    }

    private void styleFilterChip(TextView chip, boolean active) {
        chip.setTextColor(active ? theme.text : theme.muted);
        chip.setBackground(UiTheme.ripple(this,
                active ? theme.surfaceAlt : 0x00000000, 12,
                active ? theme.primary : theme.border, theme.ripple));
    }

    private void renderTaskListOnly() {
        if (rowsContainer == null) return;
        // Refresh counts
        int personalActive = 0;
        int groupActive = 0;
        int sectionDone = 0;
        for (Task task : tasks) {
            if (!task.done) {
                if (task.group) groupActive++;
                else personalActive++;
            } else if (task.group == showGroups) {
                sectionDone++;
            }
        }
        if (countPersonalView != null) countPersonalView.setText(String.valueOf(personalActive));
        if (countGroupView != null) countGroupView.setText(String.valueOf(groupActive));
        if (doneFilterChip != null) {
            doneFilterChip.setText("Selesai (" + sectionDone + ")");
            styleFilterChip(doneFilterChip, filter == DONE);
        }

        // Update filter chip highlight when called from inside filter click
        View filterParent = doneFilterChip == null ? null : (View) doneFilterChip.getParent();
        if (filterParent instanceof LinearLayout) {
            LinearLayout chips = (LinearLayout) filterParent;
            if (chips.getChildCount() >= 3) {
                styleFilterChip((TextView) chips.getChildAt(0), filter == ALL);
                styleFilterChip((TextView) chips.getChildAt(1), filter == OPEN);
                styleFilterChip((TextView) chips.getChildAt(2), filter == DONE);
            }
        }

        statusLabels.clear();
        courseLabels.clear();
        rowsContainer.removeAllViews();

        if (!storageReadable) {
            selesaiBar.setVisibility(View.GONE);
            LinearLayout errorCard = card(theme.surface, theme.overdueBorder);
            errorCard.addView(label("Data tugas tidak dapat dibaca. Coba buka ulang aplikasi.",
                    14, theme.overdue, true));
            rowsContainer.addView(errorCard);
            updateLiveTimes();
            return;
        }

        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<Task> visible = new ArrayList<>();
        for (Task task : tasks) {
            if (task.group != showGroups) continue;
            if (filter == OPEN && task.done) continue;
            if (filter == DONE && !task.done) continue;
            if (!query.isEmpty()) {
                String courseDisplay = CourseNames.get(this, task).toLowerCase(Locale.ROOT);
                String titleLower = task.title.toLowerCase(Locale.ROOT);
                if (!titleLower.contains(query) && !courseDisplay.contains(query)) continue;
            }
            visible.add(task);
        }
        visible.sort(Comparator.comparing((Task task) -> task.done)
                .thenComparingLong(task -> task.deadline));

        if (filter == DONE && !visible.isEmpty()) {
            selesaiBar.setVisibility(View.VISIBLE);
            selesaiBarTitle.setText(visible.size() + " tugas selesai");
        } else {
            selesaiBar.setVisibility(View.GONE);
        }

        if (visible.isEmpty()) {
            LinearLayout emptyCard = card(theme.surface, theme.border);
            emptyCard.setGravity(Gravity.CENTER);
            emptyCard.setPadding(dp(20), dp(28), dp(20), dp(28));
            String heading;
            String sub;
            if (!query.isEmpty()) {
                heading = "Tidak ditemukan";
                sub = "Coba kata kunci tugas atau mata kuliah lain.";
            } else if (filter == DONE) {
                heading = "Semua tugas selesai sudah bersih";
                sub = "Tugas yang ditandai selesai akan tampil di sini dan siap dihapus 1-ketuk.";
            } else if (filter == OPEN) {
                heading = showGroups ? "Belum ada tugas kelompok aktif" : "Belum ada tugas pribadi aktif";
                sub = "Ketuk tombol + Tugas di kanan bawah untuk mencatat tenggat baru.";
            } else {
                heading = showGroups ? "Belum ada tugas kelompok" : "Belum ada tugas pribadi";
                sub = "Ketuk tombol + Tugas di kanan bawah atau sambungkan Kalender UMBY.";
            }
            TextView h = label(heading, 15, theme.text, true);
            h.setGravity(Gravity.CENTER);
            emptyCard.addView(h);
            TextView s = label(sub, 13, theme.muted, false);
            s.setGravity(Gravity.CENTER);
            addWithTopMargin(emptyCard, s, 6);
            rowsContainer.addView(emptyCard);
        } else {
            for (int i = 0; i < visible.size(); i++) {
                View cardView = buildTaskCard(visible.get(i));
                addWithTopMargin(rowsContainer, cardView, i == 0 ? 0 : 10);
            }
        }
        updateLiveTimes();
    }

    private View buildTaskCard(Task task) {
        long now = System.currentTimeMillis();
        long timeLeft = task.deadline - now;
        int stripeColor = urgencyColor(task, timeLeft);
        int badgeBg = urgencyBg(task, timeLeft);

        LinearLayout outer = row();
        outer.setBackground(UiTheme.rounded(this, theme.surface, 16, theme.border, 1));
        outer.setClipToOutline(true);

        // 4dp left urgency stripe
        View stripe = new View(this);
        stripe.setBackgroundColor(stripeColor);
        outer.addView(stripe, new LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout body = row();
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(dp(4), dp(8), dp(6), dp(8));

        // 48dp hit target around 24dp circular checkbox
        FrameLayout checkHit = new FrameLayout(this);
        checkHit.setClickable(true);
        checkHit.setFocusable(true);
        checkHit.setContentDescription(task.done
                ? "Kembalikan " + task.title + " ke aktif"
                : "Tandai " + task.title + " selesai");
        View circleBg = new View(this);
        circleBg.setBackground(UiTheme.rounded(this,
                task.done ? theme.done : 0x00000000, 99,
                task.done ? theme.done : theme.border, 2));
        checkHit.addView(circleBg, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        if (task.done) {
            ImageView tick = UiTheme.iconView(this, R.drawable.ic_check, theme.onPrimary, 14);
            checkHit.addView(tick, new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
        }
        checkHit.setOnClickListener(view -> toggleTaskDone(task));
        body.addView(checkHit, new LinearLayout.LayoutParams(dp(48), dp(48)));

        // Center clickable task info
        LinearLayout info = column();
        info.setPadding(dp(4), dp(4), dp(6), dp(4));
        info.setClickable(true);
        info.setFocusable(true);
        info.setOnClickListener(view -> openTaskDetailSheet(task));

        LinearLayout badges = row();
        badges.setGravity(Gravity.CENTER_VERTICAL);
        TextView statusBadge = label(statusText(task, timeLeft), 12, stripeColor, true);
        statusBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
        statusBadge.setBackground(UiTheme.rounded(this, badgeBg, 8, 0, 0));
        statusLabels.put(statusBadge, task);
        badges.addView(statusBadge);

        if (task.fromUmbyCalendar()) {
            TextView sourceBadge = label("UMBY", 12, theme.muted, true);
            sourceBadge.setPadding(dp(7), dp(2), dp(7), dp(2));
            sourceBadge.setBackground(UiTheme.rounded(this, theme.chipBg, 8, 0, 0));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.setMarginStart(dp(6));
            badges.addView(sourceBadge, sp);
        }
        if (!task.checklist.isEmpty()) {
            int doneSteps = 0;
            for (ChecklistStep step : task.checklist) if (step.checked) doneSteps++;
            boolean allStepsDone = doneSteps == task.checklist.size();
            TextView checklistBadge = label("Checklist " + task.checklistProgress(), 12,
                    allStepsDone ? theme.safe : theme.primary, true);
            checklistBadge.setPadding(dp(7), dp(2), dp(7), dp(2));
            checklistBadge.setBackground(UiTheme.rounded(this,
                    allStepsDone ? theme.safeBg : theme.primarySoft, 8, 0, 0));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(dp(6));
            badges.addView(checklistBadge, clp);
        }
        if (task.muted && !task.done) {
            ImageView bellOff = UiTheme.iconView(this, R.drawable.ic_bell_off, theme.muted, 14);
            bellOff.setContentDescription("Alarm dibisukan");
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(14), dp(14));
            bp.setMarginStart(dp(6));
            badges.addView(bellOff, bp);
        }
        info.addView(badges);

        TextView titleView = label(task.title, 15, theme.text, true);
        if (task.done) {
            titleView.setPaintFlags(titleView.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            titleView.setAlpha(0.78f);
        }
        addWithTopMargin(info, titleView, 5);

        TextView metaView = label(buildMetaLine(task), 12, theme.muted, false);
        metaView.setMaxLines(1);
        metaView.setEllipsize(TextUtils.TruncateAt.END);
        courseLabels.put(metaView, task);
        addWithTopMargin(info, metaView, 3);

        body.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Right button: STRICTLY 1-tap Red Trash button on filter == DONE && task.done
        if (filter == DONE && task.done) {
            FrameLayout trashHit = new FrameLayout(this);
            trashHit.setClickable(true);
            trashHit.setFocusable(true);
            trashHit.setContentDescription("Hapus " + task.title);
            View trashBg = new View(this);
            trashBg.setBackground(UiTheme.ripple(this, theme.overdueBg, 12, theme.overdueBorder, theme.ripple));
            trashHit.addView(trashBg, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));
            trashHit.addView(UiTheme.iconView(this, R.drawable.ic_trash, theme.overdue, 20),
                    new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            trashHit.setOnClickListener(view -> animateAndDeleteCompleted(outer, task));
            body.addView(trashHit, new LinearLayout.LayoutParams(dp(48), dp(48)));
        } else {
            FrameLayout moreHit = new FrameLayout(this);
            moreHit.setClickable(true);
            moreHit.setFocusable(true);
            moreHit.setContentDescription("Aksi untuk " + task.title);
            moreHit.setBackground(UiTheme.ripple(this, 0x00000000, 12, 0, theme.ripple));
            moreHit.addView(UiTheme.iconView(this, R.drawable.ic_more, theme.muted, 20),
                    new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
            moreHit.setOnClickListener(view -> openTaskDetailSheet(task));
            body.addView(moreHit, new LinearLayout.LayoutParams(dp(44), dp(48)));
        }

        outer.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return outer;
    }

    private String buildMetaLine(Task task) {
        String course = courseLabel(task);
        String dl = Reminders.formatDeadline(task.deadline);
        return course.isEmpty() ? dl : course + " · " + dl;
    }

    private Task findNextUpcomingTask(long now) {
        return tasks.stream()
                .filter(task -> task.group == showGroups && !task.done && task.deadline > now)
                .min(Comparator.comparingLong(task -> task.deadline))
                .orElse(null);
    }

    private void updateLiveTimes() {
        long now = System.currentTimeMillis();
        if (dateLabel != null) dateLabel.setText(TODAY.format(ZonedDateTime.now()));
        if (heroKicker != null) {
            heroKicker.setText(showGroups ? "Tenggat kelompok terdekat" : "Tenggat terdekat");
            Task next = findNextUpcomingTask(now);
            if (next == null) {
                heroTitle.setText("Belum ada tenggat mendatang");
                long overdue = tasks.stream()
                        .filter(task -> task.group == showGroups && !task.done && task.deadline <= now).count();
                heroMeta.setText(overdue > 0 ? overdue + " tugas sudah melewati tenggat."
                        : "Semua tugas " + (showGroups ? "kelompok" : "pribadi") + " terjadwal sudah aman.");
                heroPill.setVisibility(View.GONE);
                heroProgressFill.setVisibility(View.INVISIBLE);
            } else {
                long left = next.deadline - now;
                heroTitle.setText(next.title);
                String course = courseLabel(next);
                heroMeta.setText((course.isEmpty() ? "" : course + " · ")
                        + Reminders.formatDeadline(next.deadline));
                heroPill.setText(remaining(left));
                heroPill.setVisibility(View.VISIBLE);
                heroProgressFill.setVisibility(View.VISIBLE);
                View parentTrack = (View) heroProgressFill.getParent();
                int trackWidth = parentTrack.getWidth();
                if (trackWidth > 0) {
                    float ratio = 1f - Math.min(1f, Math.max(0.08f,
                            (float) left / (7f * 24f * 60f * 60f * 1000f)));
                    FrameLayout.LayoutParams fp = (FrameLayout.LayoutParams) heroProgressFill.getLayoutParams();
                    fp.width = Math.max(dp(16), Math.round(trackWidth * ratio));
                    heroProgressFill.setLayoutParams(fp);
                }
            }
        }
        for (Map.Entry<TextView, Task> entry : statusLabels.entrySet()) {
            Task task = entry.getValue();
            long left = task.deadline - now;
            TextView badge = entry.getKey();
            int color = urgencyColor(task, left);
            badge.setText(statusText(task, left));
            badge.setTextColor(color);
            badge.setBackground(UiTheme.rounded(this, urgencyBg(task, left), 8, 0, 0));
        }
        for (Map.Entry<TextView, Task> entry : courseLabels.entrySet()) {
            entry.getKey().setText(buildMetaLine(entry.getValue()));
        }
    }

    private int urgencyColor(Task task, long timeLeft) {
        if (task.done) return theme.done;
        if (timeLeft <= 0) return theme.overdue;
        if (timeLeft <= Task.URGENT_WINDOW) return theme.urgent;
        return theme.safe;
    }

    private int urgencyBg(Task task, long timeLeft) {
        if (task.done) return theme.doneBg;
        if (timeLeft <= 0) return theme.overdueBg;
        if (timeLeft <= Task.URGENT_WINDOW) return theme.urgentBg;
        return theme.safeBg;
    }

    private String statusText(Task task, long timeLeft) {
        if (task.done) return "Selesai";
        if (timeLeft <= 0) return "Lewat tenggat";
        return remaining(timeLeft) + " lagi";
    }

    private String remaining(long milliseconds) {
        long minutes = (milliseconds + 59_999) / 60_000;
        long hours = minutes / 60;
        if (hours >= 24) return (hours / 24) + " hari " + (hours % 24) + " jam";
        if (hours > 0) return hours + " jam " + (minutes % 60) + " mnt";
        return minutes + " mnt";
    }

    private String courseLabel(Task task) {
        String name = CourseNames.get(this, task);
        return name.isEmpty() && task.fromUmbyCalendar() ? "Nama mata kuliah belum tersedia" : name;
    }

    // ==================== 1-TAP DELETE (SELESAI) & UNDO ====================

    private void animateAndDeleteCompleted(View cardView, Task task) {
        if (animatingDeletes.contains(task.id)) return;
        animatingDeletes.add(task.id);
        cardView.animate()
                .alpha(0f)
                .translationX(dp(36))
                .setDuration(140)
                .withEndAction(() -> {
                    animatingDeletes.remove(task.id);
                    deleteTasksWithUndo(Collections.singletonList(task), "Tugas dihapus");
                })
                .start();
    }

    private void deleteAllCompletedInSection() {
        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<Task> targets = new ArrayList<>();
        for (Task task : tasks) {
            if (task.group != showGroups || !task.done) continue;
            if (!query.isEmpty()) {
                String c = CourseNames.get(this, task).toLowerCase(Locale.ROOT);
                String t = task.title.toLowerCase(Locale.ROOT);
                if (!t.contains(query) && !c.contains(query)) continue;
            }
            targets.add(task);
        }
        if (targets.isEmpty()) return;
        deleteTasksWithUndo(targets, targets.size() + " tugas selesai dihapus");
    }

    private void deleteTasksWithUndo(List<Task> targets, String message) {
        try {
            List<Task> current = store.read();
            Set<String> targetIds = new HashSet<>();
            List<String> newlyDismissed = new ArrayList<>();
            List<Task> removedSnapshot = new ArrayList<>();
            for (Task t : targets) {
                targetIds.add(t.id);
            }
            List<Task> remaining = new ArrayList<>();
            for (Task task : current) {
                if (task.done && targetIds.contains(task.id)) {
                    removedSnapshot.add(task);
                    if (task.fromUmbyCalendar()) newlyDismissed.add(task.id);
                } else {
                    remaining.add(task);
                }
            }
            if (removedSnapshot.isEmpty()) {
                tasks = current;
                renderCurrentTab();
                return;
            }

            Set<String> dismissed = store.readDismissedUmbyIds();
            dismissed.addAll(newlyDismissed);
            if (!store.save(remaining, dismissed)) {
                renderCurrentTab();
                showSnackbar("Tugas belum dapat dihapus. Coba lagi.", null, null);
                return;
            }
            for (Task task : removedSnapshot) {
                Reminders.clearTaskNotification(this, task.id);
            }
            refreshReminders();
            renderCurrentTab();

            showSnackbar(message, "Urungkan", () -> restoreDeletedTasks(removedSnapshot, newlyDismissed));
        } catch (IllegalStateException error) {
            showSnackbar("Data tugas tidak dapat disimpan.", null, null);
        }
    }

    private void restoreDeletedTasks(List<Task> snapshot, List<String> undismissIds) {
        try {
            List<Task> current = store.read();
            Set<String> existingIds = new HashSet<>();
            for (Task task : current) existingIds.add(task.id);
            for (Task task : snapshot) {
                if (!existingIds.contains(task.id)) current.add(task);
            }
            Set<String> dismissed = store.readDismissedUmbyIds();
            dismissed.removeAll(undismissIds);
            if (!store.save(current, dismissed)) {
                showSnackbar("Tugas belum bisa dikembalikan.", null, null);
                return;
            }
            refreshReminders();
            renderCurrentTab();
            showSnackbar("Tugas dikembalikan.", null, null);
        } catch (IllegalStateException error) {
            showSnackbar("Data tugas tidak dapat disimpan.", null, null);
        }
    }

    private void toggleTaskDone(Task task) {
        boolean nextDone = !task.done;
        if (updateTask(task.id, current -> current.withDone(nextDone))) {
            showSnackbar(nextDone ? "Tugas ditandai selesai" : "Tugas dibuka kembali", "Urungkan",
                    () -> updateTask(task.id, current -> current.withDone(!nextDone)));
        }
    }

    // ==================== TAB 1: KALENDER UMBY ====================

    private void renderCalendarTab() {
        contentContainer.addView(buildTopHeader("Sinkronisasi Moodle", "Kalender UMBY", false));

        LinearLayout connectionCard = card(theme.surface, theme.border);
        if (!CalendarSync.connected(this)) {
            connectionCard.addView(label("Belum terhubung ke e-learning", 16, theme.text, true));
            addWithTopMargin(connectionCard,
                    label("Sambungkan tautan kalender resmi dari Moodle UMBY agar tenggat masuk otomatis.",
                            13, theme.muted, false), 6);
            LinearLayout actions = row();
            addWeighted(actions, actionButton("Sambungkan", true, this::openCalendarLinkSheet), 0);
            addWeighted(actions, actionButton("Buka SSO UMBY", false, () -> openSettings(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(CalendarSync.PORTAL)))), 8);
            addWithTopMargin(connectionCard, actions, 14);
        } else {
            LinearLayout topRow = row();
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView pill = label("● Terhubung e-learning", 12, theme.done, true);
            pill.setPadding(dp(10), dp(4), dp(10), dp(4));
            pill.setBackground(UiTheme.rounded(this, theme.doneBg, 99, 0, 0));
            topRow.addView(pill);

            long lastSync = preferences().getLong(CalendarSync.LAST_SYNC, 0L);
            TextView syncTime = label(lastSync == 0 ? "Menunggu…" : Reminders.formatDeadline(lastSync),
                    12, theme.muted, false);
            syncTime.setGravity(Gravity.END);
            topRow.addView(syncTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            connectionCard.addView(topRow);

            long now = System.currentTimeMillis();
            long upcoming = tasks.stream()
                    .filter(task -> task.fromUmbyCalendar() && !task.done && task.deadline > now).count();
            addWithTopMargin(connectionCard,
                    label(upcoming + " tenggat mendatang · sinkron otomatis tiap 30 menit.",
                            13, theme.muted, false), 8);

            boolean syncing = CalendarSync.syncing();
            String status = preferences().getString(CalendarSync.STATUS, "");
            if (syncing) status = "Menyinkronkan kalender…";
            if (!status.isEmpty()) {
                addWithTopMargin(connectionCard,
                        label(status, 13, syncing ? theme.primary : theme.urgent, true), 6);
            }

            LinearLayout primaryRow = row();
            TextView syncBtn = actionButton(syncing ? "Menyinkronkan…" : "Sinkronkan", true, () -> {
                CalendarSync.sync(this, null, () -> {});
                renderCurrentTab();
            });
            syncBtn.setEnabled(!syncing);
            addWeighted(primaryRow, syncBtn, 0);
            addWeighted(primaryRow, actionButton("Buka SSO UMBY", false, () -> openSettings(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(CalendarSync.PORTAL)))), 8);
            addWithTopMargin(connectionCard, primaryRow, 14);

            View divider = new View(this);
            divider.setBackgroundColor(theme.border);
            addWithTopMargin(connectionCard, divider, 14);
            divider.getLayoutParams().height = Math.max(1, dp(1));

            LinearLayout footerRow = row();
            footerRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView changeUrl = label("Ganti URL kalender", 13, theme.primary, true);
            changeUrl.setPadding(dp(4), dp(10), dp(8), dp(6));
            changeUrl.setMinHeight(dp(44));
            changeUrl.setGravity(Gravity.CENTER_VERTICAL);
            changeUrl.setClickable(true);
            changeUrl.setFocusable(true);
            changeUrl.setOnClickListener(view -> openCalendarLinkSheet());
            footerRow.addView(changeUrl, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView disconnect = label("Putuskan", 13, theme.overdue, true);
            disconnect.setPadding(dp(12), dp(10), dp(4), dp(6));
            disconnect.setMinHeight(dp(44));
            disconnect.setGravity(Gravity.CENTER_VERTICAL);
            disconnect.setClickable(true);
            disconnect.setFocusable(true);
            disconnect.setOnClickListener(view -> confirmDisconnectCalendar());
            footerRow.addView(disconnect);
            addWithTopMargin(connectionCard, footerRow, 4);
        }
        addWithTopMargin(contentContainer, connectionCard, 14);

        // Detected course names list
        Map<String, Task> uniqueCourses = new LinkedHashMap<>();
        for (Task task : tasks) {
            if (!task.fromUmbyCalendar()) continue;
            String key = task.course.trim().isEmpty() ? "event:" + task.id : task.course.trim();
            if (!uniqueCourses.containsKey(key)) uniqueCourses.put(key, task);
        }

        addWithTopMargin(contentContainer,
                label("NAMA MATA KULIAH TERDETEKSI", 12, theme.muted, true), 20);
        LinearLayout coursesCard = card(theme.surface, theme.border);
        coursesCard.setPadding(0, dp(4), 0, dp(4));
        if (uniqueCourses.isEmpty()) {
            LinearLayout empty = column();
            empty.setPadding(dp(16), dp(16), dp(16), dp(16));
            empty.addView(label("Belum ada mata kuliah dari kalender UMBY.", 13, theme.muted, false));
            coursesCard.addView(empty);
        } else {
            int idx = 0;
            for (Task sample : uniqueCourses.values()) {
                if (idx > 0) {
                    View div = new View(this);
                    div.setBackgroundColor(theme.border);
                    coursesCard.addView(div, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
                }
                LinearLayout row = row();
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(16), dp(12), dp(12), dp(12));

                LinearLayout textCol = column();
                String resolved = courseLabel(sample);
                textCol.addView(label(resolved, 14, theme.text, true));
                String code = sample.course.trim();
                boolean manual = CourseNames.hasOverride(this, sample);
                String meta = (code.isEmpty() ? "Acara kalender" : "Kode " + code)
                        + " · " + (manual ? "Diubah manual" : "Otomatis");
                addWithTopMargin(textCol, label(meta, 12, theme.muted, false), 2);
                row.addView(textCol, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView editBtn = label("Ubah", 12, theme.text, true);
                editBtn.setGravity(Gravity.CENTER);
                editBtn.setMinimumHeight(dp(40));
                editBtn.setPadding(dp(14), dp(8), dp(14), dp(8));
                editBtn.setBackground(UiTheme.ripple(this, theme.chipBg, 10, 0, theme.ripple));
                editBtn.setClickable(true);
                editBtn.setFocusable(true);
                editBtn.setOnClickListener(view -> openCourseNameSheet(sample));
                row.addView(editBtn);
                coursesCard.addView(row);
                idx++;
            }
        }
        addWithTopMargin(contentContainer, coursesCard, 8);
        LinearLayout monthly = column();
        monthly.setBackground(UiTheme.rounded(this, theme.surface, 16, theme.border, 1));
        monthly.setClipToOutline(true);
        renderMonthlyCalendar(monthly);
        addWithTopMargin(contentContainer, monthly, 12);
    }

    private void renderMonthlyCalendar(LinearLayout monthly) {
        monthly.removeAllViews();
        ZoneId zone = ZoneId.systemDefault();
        Map<LocalDate, List<Task>> byDate = new HashMap<>();
        int monthTaskCount = 0;
        for (Task task : tasks) {
            LocalDate date = Instant.ofEpochMilli(task.deadline).atZone(zone).toLocalDate();
            if (YearMonth.from(date).equals(calendarMonth)) {
                byDate.computeIfAbsent(date, ignored -> new ArrayList<>()).add(task);
                monthTaskCount++;
            }
        }
        if (!YearMonth.from(selectedCalendarDate).equals(calendarMonth)) {
            int clamped = Math.min(selectedCalendarDate.getDayOfMonth(),
                    calendarMonth.lengthOfMonth());
            selectedCalendarDate = calendarMonth.atDay(clamped);
        }

        // Tinted hero month header band
        LinearLayout headerBand = row();
        headerBand.setGravity(Gravity.CENTER_VERTICAL);
        headerBand.setPadding(dp(14), dp(12), dp(12), dp(12));
        headerBand.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{theme.heroStart, theme.heroEnd}));
        LinearLayout headText = column();
        String rawHeading = calendarMonth.format(
                DateTimeFormatter.ofPattern("MMMM yyyy", Reminders.INDONESIAN));
        String heading = rawHeading.isEmpty() ? rawHeading
                : rawHeading.substring(0, 1).toUpperCase(Reminders.INDONESIAN)
                + rawHeading.substring(1);
        headText.addView(label(heading, 16, theme.heroText, true));
        addWithTopMargin(headText, label(monthTaskCount + " tenggat bulan ini",
                12, theme.heroMuted, false), 2);
        headerBand.addView(headText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView todayBtn = label("Hari ini", 12, theme.text, true);
        todayBtn.setGravity(Gravity.CENTER);
        todayBtn.setMinimumHeight(dp(36));
        todayBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        todayBtn.setBackground(UiTheme.ripple(this, theme.surface, 10, theme.heroBorder, theme.ripple));
        todayBtn.setClickable(true);
        todayBtn.setFocusable(true);
        todayBtn.setOnClickListener(view -> {
            calendarMonth = YearMonth.now();
            selectedCalendarDate = LocalDate.now(zone);
            renderMonthlyCalendar(monthly);
        });
        headerBand.addView(todayBtn);

        FrameLayout prevBtn = calendarNavButton(R.drawable.ic_chevron_left, "Bulan sebelumnya", () -> {
            calendarMonth = calendarMonth.minusMonths(1);
            int clamped = Math.min(selectedCalendarDate.getDayOfMonth(), calendarMonth.lengthOfMonth());
            selectedCalendarDate = calendarMonth.atDay(clamped);
            renderMonthlyCalendar(monthly);
        });
        LinearLayout.LayoutParams prevP = new LinearLayout.LayoutParams(dp(36), dp(36));
        prevP.setMarginStart(dp(6));
        headerBand.addView(prevBtn, prevP);

        FrameLayout nextBtn = calendarNavButton(R.drawable.ic_chevron_right, "Bulan berikutnya", () -> {
            calendarMonth = calendarMonth.plusMonths(1);
            int clamped = Math.min(selectedCalendarDate.getDayOfMonth(), calendarMonth.lengthOfMonth());
            selectedCalendarDate = calendarMonth.atDay(clamped);
            renderMonthlyCalendar(monthly);
        });
        LinearLayout.LayoutParams nextP = new LinearLayout.LayoutParams(dp(36), dp(36));
        nextP.setMarginStart(dp(4));
        headerBand.addView(nextBtn, nextP);
        monthly.addView(headerBand);

        View headerDiv = new View(this);
        headerDiv.setBackgroundColor(theme.heroBorder);
        monthly.addView(headerDiv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        // Grid body
        LinearLayout gridBody = column();
        gridBody.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout weekdays = row();
        for (String day : new String[]{"Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min"}) {
            TextView caption = label(day, 12, theme.muted, true);
            caption.setGravity(Gravity.CENTER);
            addWeighted(weekdays, caption, 0);
        }
        gridBody.addView(weekdays);

        long now = System.currentTimeMillis();
        int offset = calendarMonth.atDay(1).getDayOfWeek().getValue() - 1;
        LocalDate today = LocalDate.now(zone);
        int cells = ((offset + calendarMonth.lengthOfMonth() + 6) / 7) * 7;
        LinearLayout week = null;
        for (int i = 0; i < cells; i++) {
            if (i % 7 == 0) {
                week = row();
                addWithTopMargin(gridBody, week, 2);
            }
            int day = i - offset + 1;
            if (day < 1 || day > calendarMonth.lengthOfMonth()) {
                addWeighted(week, new View(this), 0);
                continue;
            }
            LocalDate date = calendarMonth.atDay(day);
            List<Task> dayList = byDate.getOrDefault(date, Collections.emptyList());
            int count = dayList.size();
            boolean isToday = date.equals(today);
            boolean isSelected = date.equals(selectedCalendarDate);

            LinearLayout cell = column();
            cell.setGravity(Gravity.CENTER);
            cell.setMinimumHeight(dp(46));
            cell.setPadding(dp(2), dp(3), dp(2), dp(3));
            cell.setBackground(UiTheme.ripple(this,
                    count >= 3 && !isSelected ? theme.urgentBg : 0x00000000,
                    10, 0, theme.ripple));
            cell.setContentDescription(TODAY.format(date) + ", " + count + " tugas");
            cell.setClickable(true);
            cell.setFocusable(true);
            cell.setOnClickListener(view -> {
                selectedCalendarDate = date;
                renderMonthlyCalendar(monthly);
                openCalendarDay(date);
            });

            TextView badge = label(String.valueOf(day), 12,
                    isSelected ? theme.onPrimary
                            : isToday ? theme.primary
                            : count >= 3 ? theme.urgent : theme.text,
                    isSelected || isToday || count >= 3);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(isSelected
                    ? UiTheme.rounded(this, theme.primary, 99, 0, 0)
                    : isToday
                    ? UiTheme.rounded(this, theme.primarySoft, 99, theme.primary, 1)
                    : null);
            cell.addView(badge, new LinearLayout.LayoutParams(dp(28), dp(28)));

            LinearLayout dots = row();
            dots.setGravity(Gravity.CENTER);
            int dotLimit = Math.min(3, count);
            for (int d = 0; d < dotLimit; d++) {
                Task item = dayList.get(d);
                int dotColor = item.done ? theme.done
                        : (item.deadline - now) <= 0 ? theme.overdue
                        : (item.deadline - now) <= Task.URGENT_WINDOW ? theme.urgent
                        : theme.primary;
                View dot = new View(this);
                dot.setBackground(UiTheme.rounded(this, dotColor, 99, 0, 0));
                LinearLayout.LayoutParams dpParams = new LinearLayout.LayoutParams(dp(5), dp(5));
                if (d > 0) dpParams.setMarginStart(dp(2));
                dots.addView(dot, dpParams);
            }
            LinearLayout.LayoutParams dotsP = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(7));
            dotsP.topMargin = dp(2);
            cell.addView(dots, dotsP);

            addWeighted(week, cell, 0);
        }

        // Compact 1-line legend
        View legendDiv = new View(this);
        legendDiv.setBackgroundColor(theme.border);
        addWithTopMargin(gridBody, legendDiv, 8);
        legendDiv.getLayoutParams().height = Math.max(1, dp(1));

        LinearLayout legend = row();
        legend.setGravity(Gravity.CENTER_VERTICAL);
        legend.addView(calendarLegendItem("Aman", theme.primary));
        LinearLayout urgentItem = calendarLegendItem("Mendesak", theme.urgent);
        LinearLayout.LayoutParams uiP = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uiP.setMarginStart(dp(12));
        legend.addView(urgentItem, uiP);
        LinearLayout overdueItem = calendarLegendItem("Lewat", theme.overdue);
        LinearLayout.LayoutParams oiP = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        oiP.setMarginStart(dp(12));
        legend.addView(overdueItem, oiP);
        addWithTopMargin(gridBody, legend, 8);
        monthly.addView(gridBody);

        // Footer summary strip
        View footDiv = new View(this);
        footDiv.setBackgroundColor(theme.border);
        monthly.addView(footDiv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        List<Task> selTasks = byDate.getOrDefault(selectedCalendarDate, Collections.emptyList());
        String shortLabel = selectedCalendarDate.format(
                DateTimeFormatter.ofPattern("EEE, d MMM", Reminders.INDONESIAN));
        LinearLayout footer = row();
        footer.setGravity(Gravity.CENTER_VERTICAL);
        footer.setPadding(dp(14), dp(11), dp(14), dp(11));
        footer.setBackground(UiTheme.ripple(this, theme.surfaceAlt, 0, 0, theme.ripple));
        footer.setClickable(true);
        footer.setFocusable(true);
        footer.setOnClickListener(view -> openCalendarDay(selectedCalendarDate));
        footer.addView(label(shortLabel + " · " + selTasks.size() + " tugas",
                12, theme.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        footer.addView(label("Lihat", 12, theme.primary, true));
        ImageView fChev = UiTheme.iconView(this, R.drawable.ic_chevron_right, theme.primary, 14);
        LinearLayout.LayoutParams fcP = new LinearLayout.LayoutParams(dp(14), dp(14));
        fcP.setMarginStart(dp(4));
        footer.addView(fChev, fcP);
        monthly.addView(footer);
    }

    private FrameLayout calendarNavButton(int iconResId, String description, Runnable action) {
        FrameLayout btn = new FrameLayout(this);
        btn.setBackground(UiTheme.ripple(this, theme.surface, 10, theme.heroBorder, theme.ripple));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription(description);
        btn.addView(UiTheme.iconView(this, iconResId, theme.text, 16),
                new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER));
        btn.setOnClickListener(view -> action.run());
        return btn;
    }

    private LinearLayout calendarLegendItem(String text, int dotColor) {
        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(this);
        dot.setBackground(UiTheme.rounded(this, dotColor, 99, 0, 0));
        item.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));
        TextView lbl = label(text, 12, theme.muted, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(5));
        item.addView(lbl, lp);
        return item;
    }

    private void openCalendarDay(LocalDate date) {
        LinearLayout content = column();
        ZoneId zone = ZoneId.systemDefault();
        List<Task> dayTasks = new ArrayList<>();
        for (Task task : tasks) {
            if (Instant.ofEpochMilli(task.deadline).atZone(zone).toLocalDate().equals(date)) {
                dayTasks.add(task);
            }
        }
        dayTasks.sort(Comparator.comparingLong(task -> task.deadline));

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(label(TODAY.format(date), 17, theme.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView countPill = label(dayTasks.size() + " tugas", 12,
                dayTasks.size() >= 3 ? theme.urgent : theme.primary, true);
        countPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        countPill.setBackground(UiTheme.rounded(this,
                dayTasks.size() >= 3 ? theme.urgentBg : theme.primarySoft, 99, 0, 0));
        header.addView(countPill);
        content.addView(header);

        Dialog dialog = BottomSheets.create(this, theme, content);
        if (dayTasks.isEmpty()) {
            LinearLayout empty = column();
            empty.setPadding(dp(14), dp(14), dp(14), dp(14));
            empty.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 12, theme.border, 1));
            empty.addView(label("Tidak ada tugas pada tanggal ini.", 13, theme.muted, false));
            addWithTopMargin(content, empty, 10);
        }
        long now = System.currentTimeMillis();
        DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("HH.mm", Reminders.INDONESIAN);
        for (Task task : dayTasks) {
            int stripeColor = urgencyColor(task, task.deadline - now);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setMinimumHeight(dp(52));
            item.setBackground(UiTheme.ripple(this, theme.surfaceAlt, 12, 0, theme.ripple));
            item.setClipToOutline(true);
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(view -> openTaskDetailSheet(task));

            View stripe = new View(this);
            stripe.setBackgroundColor(stripeColor);
            item.addView(stripe, new LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout info = column();
            info.setPadding(dp(10), dp(9), dp(8), dp(9));
            TextView tTitle = label(task.title, 13, theme.text, true);
            tTitle.setMaxLines(1);
            tTitle.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(tTitle);
            String course = courseLabel(task);
            if (!course.isEmpty()) {
                TextView tCourse = label(course, 12, theme.muted, false);
                tCourse.setMaxLines(1);
                tCourse.setEllipsize(TextUtils.TruncateAt.END);
                addWithTopMargin(info, tCourse, 1);
            }
            item.addView(info, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            String rightText = task.done ? "Selesai"
                    : timeFormat.format(Instant.ofEpochMilli(task.deadline).atZone(zone));
            TextView timeLabel = label(rightText, 12, stripeColor, true);
            timeLabel.setPadding(0, 0, dp(12), 0);
            item.addView(timeLabel);
            addWithTopMargin(content, item, 8);
        }

        addWithTopMargin(content, actionButton("Tambah tugas di tanggal ini", true,
                () -> openTaskEditorSheet(null, date)), 14);
        addWithTopMargin(content, actionButton("Tutup", false, dialog::dismiss), 8);
        showSheet(dialog);
    }

    // ==================== TAB 2: PENGINGAT & PROFIL ====================

    private void renderSettingsTab() {
        contentContainer.addView(buildTopHeader("Preferensi & Izin", "Pengingat & Profil", false));

        // Profile summary card
        LinearLayout profileCard = card(theme.surface, theme.border);
        profileCard.setClickable(true);
        profileCard.setFocusable(true);
        profileCard.setBackground(UiTheme.ripple(this, theme.surface, 16, theme.border, theme.ripple));
        profileCard.setOnClickListener(view -> openProfileSheet());
        LinearLayout profileRow = row();
        profileRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout avatarBox = createAvatarBox(48, 16);
        ImageView pImg = (ImageView) avatarBox.getChildAt(1);
        TextView pInit = (TextView) avatarBox.getChildAt(0);
        bindAvatar(pImg, pInit);
        profileRow.addView(avatarBox, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout pText = column();
        String name = preferences().getString(PROFILE_NAME, "").trim();
        String nim = preferences().getString(PROFILE_NIM, "").trim();
        String prodi = preferences().getString(PROFILE_PROGRAM, "").trim();
        pText.addView(label(name.isEmpty() ? "Atur profil mahasiswa" : name, 15, theme.text, true));
        String sub;
        if (!prodi.isEmpty() && !nim.isEmpty()) sub = prodi + " · " + nim;
        else if (!prodi.isEmpty()) sub = prodi;
        else if (!nim.isEmpty()) sub = "NIM " + nim;
        else sub = "Tambah nama, NIM, & foto profil";
        addWithTopMargin(pText, label(sub, 12, theme.muted, false), 2);
        LinearLayout.LayoutParams ptParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ptParams.setMarginStart(dp(12));
        profileRow.addView(pText, ptParams);

        TextView editBadge = label("Edit", 12, theme.text, true);
        editBadge.setPadding(dp(12), dp(6), dp(12), dp(6));
        editBadge.setBackground(UiTheme.rounded(this, theme.chipBg, 10, 0, 0));
        profileRow.addView(editBadge);
        profileCard.addView(profileRow);
        addWithTopMargin(contentContainer, profileCard, 14);

        // Theme Mode Card (Biasa | Gelap | Sistem)
        LinearLayout themeCard = card(theme.surface, theme.border);
        LinearLayout themeHeader = row();
        themeHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout thText = column();
        thText.addView(label("Tampilan Tema", 15, theme.text, true));
        thText.addView(label("Clean Academic · mode biasa, gelap, atau ikuti HP",
                12, theme.muted, false));
        themeHeader.addView(thText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String pref = UiTheme.getPreference(this);
        String activeLabel = UiTheme.MODE_LIGHT.equals(pref) ? "Biasa"
                : UiTheme.MODE_DARK.equals(pref) ? "Gelap" : "Sistem";
        themeHeader.addView(label(activeLabel, 12, theme.primary, true));
        themeCard.addView(themeHeader);

        LinearLayout modeSeg = row();
        modeSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
        modeSeg.setBackground(UiTheme.rounded(this, theme.bg, 14, theme.border, 1));
        modeSeg.addView(themeOption("Biasa", UiTheme.MODE_LIGHT, pref),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams darkP = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        darkP.setMarginStart(dp(4));
        modeSeg.addView(themeOption("Gelap", UiTheme.MODE_DARK, pref), darkP);
        LinearLayout.LayoutParams sysP = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sysP.setMarginStart(dp(4));
        modeSeg.addView(themeOption("Sistem", UiTheme.MODE_SYSTEM, pref), sysP);
        addWithTopMargin(themeCard, modeSeg, 12);
        addWithTopMargin(contentContainer, themeCard, 12);

        // Reminder Health Checklist Card
        LinearLayout healthCard = card(theme.surface, theme.border);
        healthCard.addView(label("KESEHATAN PENGINGAT", 12, theme.muted, true));
        boolean notifOk = Reminders.notificationsAllowed(this);
        boolean exactOk = Reminders.exactAlarmsAllowed(this);
        boolean batteryOk = Reminders.ignoringBatteryOptimizations(this);

        addWithTopMargin(healthCard, healthRow("Notifikasi Android",
                notifOk ? "Aktif · prioritas tinggi" : "Ketuk untuk mengizinkan",
                notifOk, this::requestNotifications), 10);
        addWithTopMargin(healthCard, healthRow("Alarm Tepat Waktu",
                exactOk ? "Aktif" : "Diperlukan agar alarm akurat",
                exactOk, this::openExactAlarmSettings), 10);
        addWithTopMargin(healthCard, healthRow("Optimasi Baterai",
                batteryOk ? "Tanpa batasan latar belakang" : "Disarankan: tanpa batasan (OEM)",
                batteryOk, () -> openSettings(Reminders.batteryOptimizationSettings(this))), 10);
        addWithTopMargin(contentContainer, healthCard, 12);

        // Multi-reminder schedule & sound Card
        LinearLayout schedCard = card(theme.surface, theme.border);
        String currentSchedule = Reminders.getSchedule(this);
        LinearLayout shRow = row();
        shRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout shText = column();
        shText.addView(label("Jadwal Pengingat", 15, theme.text, true));
        shText.addView(label(Reminders.scheduleDescription(currentSchedule), 12, theme.muted, false));
        shRow.addView(shText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        shRow.addView(label(Reminders.scheduleLabel(currentSchedule), 13, theme.primary, true));
        schedCard.addView(shRow);

        LinearLayout schedChips = row();
        String[] schedules = {
                Reminders.SCHEDULE_30M,
                Reminders.SCHEDULE_1H,
                Reminders.SCHEDULE_3H_30M,
                Reminders.SCHEDULE_24H_30M
        };
        for (int i = 0; i < schedules.length; i++) {
            final String code = schedules[i];
            boolean sel = code.equals(currentSchedule);
            TextView chip = label(Reminders.scheduleLabel(code), 12,
                    sel ? theme.onPrimary : theme.muted, true);
            chip.setGravity(Gravity.CENTER);
            chip.setMinimumHeight(dp(40));
            chip.setPadding(dp(6), dp(8), dp(6), dp(8));
            chip.setBackground(UiTheme.ripple(this, sel ? theme.primary : theme.chipBg,
                    10, 0, theme.ripple));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(view -> {
                Reminders.setSchedule(this, code);
                refreshReminders();
                renderCurrentTab();
                showSnackbar("Jadwal pengingat: " + Reminders.scheduleDescription(code), null, null);
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) cp.setMarginStart(dp(6));
            schedChips.addView(chip, cp);
        }
        addWithTopMargin(schedCard, schedChips, 12);

        View div = new View(this);
        div.setBackgroundColor(theme.border);
        addWithTopMargin(schedCard, div, 14);
        div.getLayoutParams().height = Math.max(1, dp(1));

        LinearLayout soundRow = row();
        soundRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout sText = column();
        sText.addView(label("Nada Pengingat", 14, theme.text, true));
        sText.addView(label(Reminders.soundName(this), 12, theme.muted, false));
        soundRow.addView(sText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView changeSound = label("Ubah", 12, theme.text, true);
        changeSound.setGravity(Gravity.CENTER);
        changeSound.setMinimumHeight(dp(40));
        changeSound.setPadding(dp(14), dp(8), dp(14), dp(8));
        changeSound.setBackground(UiTheme.ripple(this, theme.chipBg, 10, 0, theme.ripple));
        changeSound.setClickable(true);
        changeSound.setFocusable(true);
        changeSound.setOnClickListener(view -> openReminderSound());
        soundRow.addView(changeSound);
        addWithTopMargin(schedCard, soundRow, 12);

        addWithTopMargin(schedCard, actionButton("Kirim Tes Notifikasi", false, () -> {
            if (!Reminders.sendTest(this)) {
                showSnackbar("Notifikasi belum diizinkan.", null, null);
            } else {
                showSnackbar("Notifikasi tes DueKu dikirim.", null, null);
            }
        }), 12);
        addWithTopMargin(contentContainer, schedCard, 12);
        renderDailySummarySettings();
        renderBackupSettings();
        renderUpdateSettings();
    }

    private void renderUpdateSettings() {
        LinearLayout updCard = card(theme.surface, theme.border);
        String versionName = "—";
        try {
            String pkgVer = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (pkgVer != null && !pkgVer.trim().isEmpty()) versionName = pkgVer.trim();
        } catch (PackageManager.NameNotFoundException ignored) {
            // Keep default label if package info is unavailable.
        }

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headText = column();
        headText.addView(label("Pembaruan Aplikasi", 15, theme.text, true));
        addWithTopMargin(headText, label(checkingUpdate
                ? "Memeriksa rilis di GitHub…"
                : "Dicek otomatis maks. 1× per hari", 12, theme.muted, false), 2);
        header.addView(headText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView versionPill = label("v" + versionName, 12, theme.primary, true);
        versionPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        versionPill.setBackground(UiTheme.rounded(this, theme.primarySoft, 99, 0, 0));
        header.addView(versionPill);
        updCard.addView(header);

        if (lastFoundUpdate != null) {
            UpdateCheck available = lastFoundUpdate;
            LinearLayout banner = row();
            banner.setGravity(Gravity.CENTER_VERTICAL);
            banner.setPadding(dp(12), dp(12), dp(12), dp(12));
            banner.setBackground(UiTheme.heroBackground(this, theme));
            banner.setClickable(true);
            banner.setFocusable(true);
            banner.setOnClickListener(view -> showUpdateSheet(available));
            banner.addView(label(available.version + " tersedia · Lihat catatan rilis",
                    13, theme.heroText, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView chev = UiTheme.iconView(this, R.drawable.ic_chevron_right, theme.heroAccent, 16);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(16), dp(16));
            cp.setMarginStart(dp(8));
            banner.addView(chev, cp);
            addWithTopMargin(updCard, banner, 10);
        }
        String prepared = UpdateApk.readyVersion(this);
        if (prepared != null) {
            addWithTopMargin(updCard, label(prepared + " siap dipasang", 13, theme.muted, false), 10);
            addWithTopMargin(updCard, actionButton("Restart to update", true, this::restartToUpdate), 8);
        }

        LinearLayout checkBtn = row();
        checkBtn.setGravity(Gravity.CENTER);
        checkBtn.setMinimumHeight(dp(46));
        checkBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
        checkBtn.setBackground(UiTheme.ripple(this, theme.surfaceAlt, 12, theme.border, theme.ripple));
        checkBtn.setClickable(!checkingUpdate);
        checkBtn.setFocusable(!checkingUpdate);
        checkBtn.setAlpha(checkingUpdate ? 0.65f : 1f);
        checkBtn.setOnClickListener(view -> {
            if (!checkingUpdate) checkForUpdate(true);
        });
        checkBtn.addView(UiTheme.iconView(this, R.drawable.ic_sync, theme.text, 16));
        TextView checkLabel = label(checkingUpdate ? "Memeriksa…" : "Cek update",
                14, theme.text, true);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginStart(dp(8));
        checkBtn.addView(checkLabel, clp);
        addWithTopMargin(updCard, checkBtn, 10);

        addWithTopMargin(contentContainer, updCard, 12);
    }

    private void checkForUpdate(boolean manual) {
        long day = LocalDate.now().toEpochDay();
        if (!manual && preferences().getLong(UPDATE_CHECK_DAY, Long.MIN_VALUE) == day) return;
        if (manual) {
            manualUpdateRequested = true;
            showSnackbar("Memeriksa update…", null, null);
        }
        if (checkingUpdate) return;
        checkingUpdate = true;
        preferences().edit().putLong(UPDATE_CHECK_DAY, day).apply();
        if (activeTab == TAB_SETTINGS) renderCurrentTab();
        UPDATE_IO.execute(() -> {
            UpdateCheck release = null;
            String message;
            try {
                String current = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                UpdateCheck latest = UpdateCheck.fetch();
                if (latest == null) {
                    message = "Belum ada rilis stabil di GitHub.";
                } else if (UpdateCheck.compareVersions(latest.version, current) > 0) {
                    release = latest;
                    message = null;
                } else {
                    message = "DueKu sudah menggunakan versi terbaru.";
                }
            } catch (IOException | JSONException | PackageManager.NameNotFoundException error) {
                message = "Update belum dapat diperiksa. Cek koneksi internet.";
            }
            UpdateCheck result = release;
            String feedback = message;
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                checkingUpdate = false;
                boolean report = manualUpdateRequested;
                manualUpdateRequested = false;
                if (result != null) {
                    lastFoundUpdate = result;
                    pendingUpdate = result;
                    if (activeTab == TAB_SETTINGS) renderCurrentTab();
                    presentUpdate();
                } else {
                    if (activeTab == TAB_SETTINGS) renderCurrentTab();
                    if (report && feedback != null) showSnackbar(feedback, null, null);
                }
            });
        });
    }

    private void presentUpdate() {
        if (!foreground || activeSheet != null || pendingUpdate == null) return;
        UpdateCheck update = pendingUpdate;
        pendingUpdate = null;
        showUpdateSheet(update);
    }

    private void showUpdateSheet(UpdateCheck update) {
        LinearLayout content = column();
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headText = column();
        headText.addView(label("DueKu " + update.version + " tersedia", 18, theme.text, true));
        addWithTopMargin(headText, label("Rilis GitHub", 12, theme.muted, false), 2);
        header.addView(headText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView newPill = label("Versi baru", 12, theme.safe, true);
        newPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        newPill.setBackground(UiTheme.rounded(this, theme.safeBg, 99, 0, 0));
        header.addView(newPill);
        content.addView(header);

        String notes = update.notes.trim();
        if (notes.length() > 10_000) notes = notes.substring(0, 10_000) + "…";
        LinearLayout notesBox = column();
        notesBox.setPadding(dp(12), dp(12), dp(12), dp(12));
        notesBox.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 12, theme.border, 1));
        notesBox.addView(label(notes.isEmpty() ? "Catatan rilis tersedia di GitHub." : notes,
                13, theme.text, false));
        addWithTopMargin(content, notesBox, 12);

        TextView status = label("", 13, theme.muted, false);
        addWithTopMargin(content, status, 8);
        TextView action = actionButton("Unduh pembaruan", true, () -> {});
        updateDownloadControls(update, status, action);
        action.setOnClickListener(view -> {
            if (update.version.equals(UpdateApk.readyVersion(this))) {
                restartToUpdate();
            } else if (!downloadingUpdate && update.apk != null) {
                downloadUpdate(update, status, action);
            }
        });
        addWithTopMargin(content, action, 14);
        Dialog dialog = BottomSheets.create(this, theme, content);
        addWithTopMargin(content, actionButton("Nanti", false, dialog::dismiss), 8);
        showSheet(dialog);
    }

    private void updateDownloadControls(UpdateCheck update, TextView status, TextView action) {
        boolean ready = update.version.equals(UpdateApk.readyVersion(this));
        String message = ready ? "APK siap dipasang."
                : downloadingUpdate ? "Mengunduh dan memeriksa APK…"
                : update.apk == null ? "APK yang dapat diverifikasi belum tersedia." : "";
        status.setText(message);
        status.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
        action.setText(ready ? "Restart to update" : downloadingUpdate ? "Mengunduh…" : "Unduh pembaruan");
        action.setEnabled(ready || (!downloadingUpdate && update.apk != null));
    }

    private void downloadUpdate(UpdateCheck update, TextView status, TextView action) {
        downloadingUpdate = true;
        updateDownloadControls(update, status, action);
        Context app = getApplicationContext();
        UPDATE_IO.execute(() -> {
            boolean success;
            try {
                UpdateApk.prepare(app, update);
                success = true;
            } catch (IOException | SecurityException error) {
                success = false;
            }
            boolean prepared = success;
            handler.post(() -> {
                downloadingUpdate = false;
                if (isFinishing() || isDestroyed()) return;
                updateDownloadControls(update, status, action);
                if (!prepared) {
                    status.setText("APK gagal diunduh atau diverifikasi. Coba lagi.");
                    status.setVisibility(View.VISIBLE);
                    if (!status.isAttachedToWindow()) showSnackbar(status.getText().toString(), null, null);
                } else if (activeTab == TAB_SETTINGS) {
                    renderCurrentTab();
                }
            });
        });
    }

    private void restartToUpdate() {
        if (UpdateApk.readyVersion(this) == null) {
            showSnackbar("APK belum siap. Unduh pembaruan lagi.", null, null);
            return;
        }
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", getPackageName(), null)), REQUEST_INSTALL_SOURCE);
                return;
            }
            Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE)
                    .setDataAndType(UpdateApk.uri(this), UpdateApk.MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(install);
        } catch (ActivityNotFoundException | SecurityException error) {
            showSnackbar("Pemasang pembaruan Android tidak tersedia.", null, null);
        }
    }

    private void openBackupPicker(boolean export) {
        Intent intent = new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(export ? "application/json" : "*/*");
        if (export) intent.putExtra(Intent.EXTRA_TITLE, "dueku-backup-" + LocalDate.now() + ".json");
        try {
            startActivityForResult(intent, export ? REQUEST_EXPORT : REQUEST_IMPORT);
        } catch (ActivityNotFoundException error) {
            showSnackbar("Pemilih file tidak tersedia.", null, null);
        }
    }

    private FrameLayout buildPillSwitch(boolean checked, String description, Runnable onToggle) {
        FrameLayout hit = new FrameLayout(this);
        hit.setClickable(true);
        hit.setFocusable(true);
        hit.setContentDescription(description);
        hit.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        hit.setOnClickListener(view -> onToggle.run());

        FrameLayout track = new FrameLayout(this);
        track.setPadding(dp(3), dp(3), dp(3), dp(3));
        track.setBackground(UiTheme.rounded(this,
                checked ? theme.primary : theme.chipBg, 99,
                checked ? theme.primary : theme.border, 1));
        hit.addView(track, new FrameLayout.LayoutParams(dp(46), dp(26), Gravity.CENTER));

        View thumb = new View(this);
        thumb.setBackground(UiTheme.rounded(this, 0xFFFFFFFF, 99, 0, 0));
        track.addView(thumb, new FrameLayout.LayoutParams(dp(20), dp(20),
                Gravity.CENTER_VERTICAL | (checked ? Gravity.END : Gravity.START)));
        return hit;
    }

    private void renderDailySummarySettings() {
        LinearLayout summary = card(theme.surface, theme.border);
        boolean enabled = DailySummary.enabled(this);
        int minutes = DailySummary.minutes(this);
        String time = String.format(Locale.ROOT, "%02d.%02d", minutes / 60, minutes % 60);

        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(UiTheme.rounded(this, enabled ? theme.primarySoft : theme.chipBg, 10, 0, 0));
        iconBox.addView(UiTheme.iconView(this, R.drawable.ic_sun,
                enabled ? theme.primary : theme.muted, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        header.addView(iconBox, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout textCol = column();
        textCol.addView(label("Ringkasan Harian", 15, theme.text, true));
        addWithTopMargin(textCol, label(enabled
                ? "Aktif · " + time + " setiap hari (waktu HP)"
                : "Nonaktif sementara", 12, theme.muted, false), 2);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(12));
        header.addView(textCol, textParams);

        header.addView(buildPillSwitch(enabled,
                enabled ? "Nonaktifkan ringkasan harian" : "Aktifkan ringkasan harian", () -> {
                    preferences().edit().putBoolean(DailySummary.ENABLED, !enabled).apply();
                    DailySummary.schedule(this);
                    renderCurrentTab();
                }));
        summary.addView(header);

        LinearLayout tray = row();
        tray.setPadding(dp(4), dp(4), dp(4), dp(4));
        tray.setBackground(UiTheme.rounded(this, theme.bg, 14, theme.border, 1));
        int[] presets = {6 * 60 + 30, 7 * 60, 8 * 60, 20 * 60};
        for (int i = 0; i < presets.length; i++) {
            final int preset = presets[i];
            final String presetLabel = String.format(Locale.ROOT, "%02d.%02d",
                    preset / 60, preset % 60);
            boolean active = minutes == preset;
            TextView chip = label(presetLabel, 12, active ? theme.onPrimary : theme.muted, true);
            chip.setGravity(Gravity.CENTER);
            chip.setMinimumHeight(dp(40));
            chip.setPadding(dp(4), dp(8), dp(4), dp(8));
            chip.setBackground(UiTheme.ripple(this, active ? theme.primary : 0x00000000,
                    10, 0, theme.ripple));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setSelected(active);
            chip.setOnClickListener(view -> {
                preferences().edit().putInt(DailySummary.MINUTES, preset).apply();
                DailySummary.schedule(this);
                renderCurrentTab();
                showSnackbar("Jam ringkasan harian: " + presetLabel + " (waktu HP)", null, null);
            });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) cp.setMarginStart(dp(4));
            tray.addView(chip, cp);
        }
        addWithTopMargin(summary, tray, 12);

        LinearLayout customRow = row();
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        customRow.addView(label("Atau pilih jam lainnya", 12, theme.muted, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView chooseTime = label(time + " · Ubah", 12, theme.primary, true);
        chooseTime.setGravity(Gravity.CENTER);
        chooseTime.setMinimumHeight(dp(36));
        chooseTime.setPadding(dp(10), dp(6), dp(10), dp(6));
        chooseTime.setBackground(UiTheme.ripple(this, theme.primarySoft, 10, 0, theme.ripple));
        chooseTime.setContentDescription("Ubah jam ringkasan harian, " + time);
        chooseTime.setClickable(true);
        chooseTime.setFocusable(true);
        chooseTime.setOnClickListener(view -> new TimePickerDialog(this, theme.dialogTheme,
                (picker, hour, minute) -> {
                    preferences().edit().putInt(DailySummary.MINUTES, hour * 60 + minute).apply();
                    DailySummary.schedule(this);
                    renderCurrentTab();
                }, minutes / 60, minutes % 60, true).show());
        customRow.addView(chooseTime);
        addWithTopMargin(summary, customRow, 10);

        addWithTopMargin(contentContainer, summary, 12);
    }

    private void handleBackupFile(int request, Uri uri) {
        if (request == REQUEST_EXPORT) {
            final byte[] data;
            try {
                data = BackupData.snapshot(this);
            } catch (IOException | JSONException | IllegalStateException error) {
                showSnackbar("Data tidak dapat diekspor.", null, null);
                return;
            }
            BACKUP_IO.execute(() -> {
                try {
                    BackupData.write(getApplicationContext(), uri, data);
                    backupMessage("Cadangan berhasil diekspor.");
                } catch (IOException | RuntimeException error) {
                    backupMessage("File cadangan tidak dapat ditulis.");
                }
            });
        } else {
            BACKUP_IO.execute(() -> {
                try {
                    BackupData backup = BackupData.read(getApplicationContext(), uri);
                    handler.post(() -> {
                        if (!isFinishing() && !isDestroyed()) showImportOptions(backup, false);
                    });
                } catch (BackupData.UnsupportedVersion error) {
                    backupMessage("Versi file cadangan tidak didukung.");
                } catch (IOException | JSONException | RuntimeException error) {
                    backupMessage("File cadangan rusak atau tidak dapat dibaca.");
                }
            });
        }
    }

    private void backupMessage(String message) {
        handler.post(() -> {
            if (!isFinishing() && !isDestroyed()) showSnackbar(message, null, null);
        });
    }

    private void renderBackupSettings() {
        LinearLayout backup = card(theme.surface, theme.border);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout headerText = column();
        headerText.addView(label("Cadangan Data", 15, theme.text, true));
        addWithTopMargin(headerText,
                label("Pindahkan atau pulihkan data lokal DueKu", 12, theme.muted, false), 2);
        header.addView(headerText, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView formatPill = label("JSON · maks. 8 MB", 11, theme.muted, true);
        formatPill.setPadding(dp(8), dp(3), dp(8), dp(3));
        formatPill.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 99, theme.border, 1));
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillParams.setMarginStart(dp(8));
        header.addView(formatPill, pillParams);
        backup.addView(header);

        LinearLayout tiles = row();
        LinearLayout exportTile = backupActionTile(
                R.drawable.ic_download, theme.surface, theme.text,
                theme.surfaceAlt, theme.border,
                "Ekspor JSON", theme.text, "Simpan salinan",
                () -> openBackupPicker(true));
        LinearLayout importTile = backupActionTile(
                R.drawable.ic_upload, theme.primary, theme.onPrimary,
                theme.primarySoft, theme.primary,
                "Impor JSON", theme.primary, "Gabung / ganti",
                () -> openBackupPicker(false));
        addWeighted(tiles, exportTile, 0);
        addWeighted(tiles, importTile, 8);
        addWithTopMargin(backup, tiles, 12);
        addWithTopMargin(contentContainer, backup, 12);
    }

    private LinearLayout backupActionTile(int iconResId, int iconBg, int iconTint,
            int tileBg, int tileStroke, String title, int titleColor, String subtitle,
            Runnable onClick) {
        LinearLayout tile = column();
        tile.setMinimumHeight(dp(92));
        tile.setPadding(dp(12), dp(12), dp(12), dp(12));
        tile.setBackground(UiTheme.ripple(this, tileBg, 12, tileStroke, theme.ripple));
        tile.setClickable(true);
        tile.setFocusable(true);
        tile.setOnClickListener(view -> onClick.run());

        FrameLayout iconBox = new FrameLayout(this);
        iconBox.setBackground(UiTheme.rounded(this, iconBg, 10, 0, 0));
        iconBox.addView(UiTheme.iconView(this, iconResId, iconTint, 18),
                new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        tile.addView(iconBox, new LinearLayout.LayoutParams(dp(34), dp(34)));
        addWithTopMargin(tile, label(title, 13, titleColor, true), 8);
        addWithTopMargin(tile, label(subtitle, 12, theme.muted, false), 2);
        return tile;
    }

    private void showImportOptions(BackupData backup, boolean confirmReplace) {
        LinearLayout content = column();
        Dialog dialog = BottomSheets.create(this, theme, content);
        if (confirmReplace) {
            content.addView(label("Ganti Data DueKu?", 18, theme.text, true));
            LinearLayout warning = row();
            warning.setGravity(Gravity.TOP);
            warning.setPadding(dp(12), dp(12), dp(12), dp(12));
            warning.setBackground(UiTheme.rounded(this, theme.overdueBg, 12, theme.overdueBorder, 1));
            ImageView warnIcon = UiTheme.iconView(this, R.drawable.ic_alert, theme.overdue, 18);
            LinearLayout.LayoutParams wiParams = new LinearLayout.LayoutParams(dp(18), dp(18));
            wiParams.topMargin = dp(1);
            warning.addView(warnIcon, wiParams);
            TextView warnText = label(
                    "Seluruh tugas dan pengaturan yang tercakup akan digantikan dengan file cadangan. Tindakan ini tidak bisa dibatalkan.",
                    13, theme.overdue, false);
            LinearLayout.LayoutParams wtParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            wtParams.setMarginStart(dp(10));
            warning.addView(warnText, wtParams);
            addWithTopMargin(content, warning, 10);

            TextView replaceBtn = label("Ya, ganti data", 14, theme.onPrimary, true);
            replaceBtn.setGravity(Gravity.CENTER);
            replaceBtn.setMinimumHeight(dp(48));
            replaceBtn.setPadding(dp(14), dp(10), dp(14), dp(10));
            replaceBtn.setBackground(UiTheme.ripple(this, theme.overdue, 12, 0, theme.ripple));
            replaceBtn.setClickable(true);
            replaceBtn.setFocusable(true);
            replaceBtn.setOnClickListener(view -> restoreBackup(backup, true));
            addWithTopMargin(content, replaceBtn, 12);
            addWithTopMargin(content, actionButton("Batal", false,
                    () -> showImportOptions(backup, false)), 8);
        } else {
            content.addView(label("Impor Data", 18, theme.text, true));
            addWithTopMargin(content,
                    label("Pilih cara memulihkan isi file cadangan:", 13, theme.muted, false), 4);

            LinearLayout summary = row();
            summary.setGravity(Gravity.CENTER_VERTICAL);
            summary.setPadding(dp(12), dp(9), dp(12), dp(9));
            summary.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 12, theme.border, 1));
            summary.addView(label(backup.tasks.size() + " tugas · "
                    + backup.manualCourseCount() + " matkul manual · Pengaturan",
                    12, theme.muted, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            summary.addView(label("v1", 12, theme.text, true));
            addWithTopMargin(content, summary, 10);

            LinearLayout mergeCard = column();
            mergeCard.setPadding(dp(14), dp(14), dp(14), dp(14));
            mergeCard.setBackground(UiTheme.ripple(this, theme.primarySoft, 14, theme.primary, theme.ripple));
            mergeCard.setClickable(true);
            mergeCard.setFocusable(true);
            mergeCard.setOnClickListener(view -> restoreBackup(backup, false));
            LinearLayout mergeTop = row();
            mergeTop.setGravity(Gravity.CENTER_VERTICAL);
            mergeTop.addView(label("Gabung", 14, theme.primary, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView recPill = label("Disarankan", 11, theme.safe, true);
            recPill.setPadding(dp(8), dp(3), dp(8), dp(3));
            recPill.setBackground(UiTheme.rounded(this, theme.safeBg, 99, 0, 0));
            mergeTop.addView(recPill);
            mergeCard.addView(mergeTop);
            addWithTopMargin(mergeCard,
                    label("Tambahkan tugas baru. Tugas dengan ID yang sama dan pengaturan di HP tetap dipakai.",
                            12, theme.muted, false), 4);
            addWithTopMargin(content, mergeCard, 12);

            LinearLayout replaceCard = column();
            replaceCard.setPadding(dp(14), dp(14), dp(14), dp(14));
            replaceCard.setBackground(UiTheme.ripple(this, theme.surface, 14, theme.overdueBorder, theme.ripple));
            replaceCard.setClickable(true);
            replaceCard.setFocusable(true);
            replaceCard.setOnClickListener(view -> showImportOptions(backup, true));
            LinearLayout replaceTop = row();
            replaceTop.setGravity(Gravity.CENTER_VERTICAL);
            replaceTop.addView(UiTheme.iconView(this, R.drawable.ic_alert, theme.overdue, 16));
            TextView replaceTitle = label("Ganti semua", 14, theme.overdue, true);
            LinearLayout.LayoutParams rtParams = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rtParams.setMarginStart(dp(6));
            replaceTop.addView(replaceTitle, rtParams);
            replaceTop.addView(label("Konfirmasi 2 langkah", 11, theme.muted, true));
            replaceCard.addView(replaceTop);
            addWithTopMargin(replaceCard,
                    label("Hapus data saat ini dan gantikan seluruhnya dengan isi cadangan.",
                            12, theme.muted, false), 4);
            addWithTopMargin(content, replaceCard, 8);

            addWithTopMargin(content, actionButton("Batal", false, dialog::dismiss), 10);
        }
        showSheet(dialog);
    }

    private void restoreBackup(BackupData backup, boolean replace) {
        dismissActiveSheet();
        try {
            if (!backup.restore(this, replace)) {
                showSnackbar("Data cadangan belum dapat disimpan.", null, null);
                return;
            }
            dismissSnackbar();
            if (replace) {
                getSystemService(NotificationManager.class).cancelAll();
                searchOpen = false;
                searchQuery = "";
                filter = ALL;
            }
            refreshReminders();
            CourseNames.resolve(this, tasks);
            DailySummary.schedule(this);
            applyThemeChange(UiTheme.resolve(this), "Data cadangan berhasil diimpor.");
        } catch (IllegalStateException error) {
            showSnackbar("Data cadangan belum dapat disimpan.", null, null);
        }
    }

    private TextView themeOption(String title, String mode, String currentPref) {
        boolean active = mode.equals(currentPref);
        TextView item = label(title, 13, active ? theme.onPrimary : theme.muted, true);
        item.setGravity(Gravity.CENTER);
        item.setMinimumHeight(dp(42));
        item.setPadding(dp(6), dp(8), dp(6), dp(8));
        item.setBackground(UiTheme.ripple(this, active ? theme.primary : 0x00000000, 10, 0, theme.ripple));
        item.setClickable(true);
        item.setFocusable(true);
        item.setSelected(active);
        item.setOnClickListener(view -> {
            UiTheme.setPreference(this, mode);
            UiTheme next = UiTheme.resolve(this);
            String msg = UiTheme.MODE_SYSTEM.equals(mode) ? "Tema mengikuti sistem"
                    : UiTheme.MODE_LIGHT.equals(mode) ? "Mode biasa aktif" : "Mode gelap aktif";
            applyThemeChange(next, msg);
        });
        return item;
    }

    private LinearLayout healthRow(String title, String subtitle, boolean ok, Runnable action) {
        LinearLayout r = row();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(44));
        r.setClickable(true);
        r.setFocusable(true);
        r.setOnClickListener(view -> action.run());

        LinearLayout col = column();
        col.addView(label(title, 14, theme.text, true));
        col.addView(label(subtitle, 12, theme.muted, false));
        r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = label(ok ? "Siap" : "Cek", 12, ok ? theme.done : theme.urgent, true);
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        pill.setBackground(UiTheme.rounded(this, ok ? theme.doneBg : theme.urgentBg, 99, 0, 0));
        r.addView(pill);
        return r;
    }

    // ==================== HEADER & AVATAR ====================

    private LinearLayout buildTopHeader(String kicker, String title, boolean showSyncAndAvatar) {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout left = column();
        left.addView(label(kicker, 12, theme.muted, false));
        TextView titleView = label(title, 22, theme.text, true);
        titleView.setMaxLines(1);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        left.addView(titleView);
        header.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Quick Sun / Moon toggle
        View modeToggle = iconSquareButton(
                theme.isDark ? R.drawable.ic_sun : R.drawable.ic_moon,
                theme.surface, theme.text, theme.border,
                theme.isDark ? "Ganti ke mode biasa" : "Ganti ke mode gelap",
                () -> {
                    UiTheme next = UiTheme.toggleQuickMode(this);
                    applyThemeChange(next, next.isDark ? "Mode gelap aktif" : "Mode biasa aktif");
                });
        header.addView(modeToggle);

        if (showSyncAndAvatar) {
            if (CalendarSync.connected(this)) {
                View syncBtn = iconSquareButton(R.drawable.ic_sync, theme.surface,
                        CalendarSync.syncing() ? theme.primary : theme.muted, theme.border,
                        "Sinkronkan kalender UMBY", () -> {
                            CalendarSync.sync(this, null, () -> {});
                            showSnackbar("Menyinkronkan kalender UMBY…", null, null);
                            renderCurrentTab();
                        });
                LinearLayout.LayoutParams sp = (LinearLayout.LayoutParams) syncBtn.getLayoutParams();
                sp.setMarginStart(dp(6));
                header.addView(syncBtn, sp);
            }

            FrameLayout avatarTouch = new FrameLayout(this);
            avatarTouch.setClickable(true);
            avatarTouch.setFocusable(true);
            avatarTouch.setContentDescription("Buka profil DueKu");
            avatarTouch.setOnClickListener(view -> openProfileSheet());
            FrameLayout avatarBox = createAvatarBox(40, 14);
            headerAvatarInitials = (TextView) avatarBox.getChildAt(0);
            headerAvatarImage = (ImageView) avatarBox.getChildAt(1);
            avatarTouch.addView(avatarBox, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(44), dp(48));
            ap.setMarginStart(dp(4));
            header.addView(avatarTouch, ap);
            bindAvatar(headerAvatarImage, headerAvatarInitials);
        }
        return header;
    }

    private FrameLayout createAvatarBox(int sizeDp, int fontSp) {
        FrameLayout box = new FrameLayout(this);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF172650, 0xFF2563EB});
        grad.setCornerRadius(dp(sizeDp));
        grad.setStroke(dp(2), theme.primary);
        box.setBackground(grad);
        box.setClipToOutline(true);

        TextView initials = label(userInitials(), fontSp, 0xFFFFFFFF, true);
        initials.setGravity(Gravity.CENTER);
        box.addView(initials, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView photo = new ImageView(this);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setVisibility(View.GONE);
        box.addView(photo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return box;
    }

    private void bindAvatar(ImageView image, TextView initials) {
        if (image == null || initials == null) return;
        initials.setText(userInitials());
        if (currentPhoto != null) {
            image.setImageBitmap(currentPhoto);
            image.setVisibility(View.VISIBLE);
            initials.setVisibility(View.GONE);
        } else {
            image.setImageDrawable(null);
            image.setVisibility(View.GONE);
            initials.setVisibility(View.VISIBLE);
        }
    }

    private void applyPhotoToViews() {
        bindAvatar(headerAvatarImage, headerAvatarInitials);
        bindAvatar(profileSheetAvatar, profileSheetInitials);
        if (profileSheetChoose != null) {
            profileSheetChoose.setText(profilePhotoBusy ? "Memproses…"
                    : currentPhoto == null ? "Pilih foto" : "Ganti foto");
            profileSheetChoose.setEnabled(!profilePhotoBusy);
        }
        if (profileSheetRemove != null) {
            profileSheetRemove.setEnabled(!profilePhotoBusy);
            profileSheetRemove.setVisibility(currentPhoto == null ? View.GONE : View.VISIBLE);
        }
    }

    private String userInitials() {
        String name = preferences().getString(PROFILE_NAME, "").trim();
        if (name.isEmpty()) return "DK";
        String[] parts = name.split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        }
        return (parts[0].substring(0, 1) + parts[1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }

    // ==================== BOTTOM SHEETS ====================

    private void showSheet(Dialog dialog) {
        dismissActiveSheet();
        activeSheet = dialog;
        dialog.setOnDismissListener(ignored -> {
            if (activeSheet == dialog) activeSheet = null;
            profileSheetAvatar = null;
            profileSheetInitials = null;
            profileSheetChoose = null;
            profileSheetRemove = null;
            handler.post(this::presentUpdate);
        });
        dialog.show();
    }

    private void dismissActiveSheet() {
        if (activeSheet != null && activeSheet.isShowing()) {
            activeSheet.dismiss();
        }
        activeSheet = null;
    }

    private void openTaskEditorSheet(Task existing) {
        openTaskEditorSheet(existing, null);
    }

    private void openTaskEditorSheet(Task existing, LocalDate requestedDate) {
        LinearLayout content = column();
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = label(existing == null ? "Tambah Tugas Baru" : "Edit Tugas",
                18, theme.text, true);
        head.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = label("Tutup", 13, theme.muted, true);
        close.setPadding(dp(10), dp(6), dp(2), dp(6));
        close.setClickable(true);
        close.setFocusable(true);
        head.addView(close);
        content.addView(head);

        final boolean[] isGroup = {existing == null ? showGroups : existing.group};
        LinearLayout groupSeg = row();
        groupSeg.setPadding(dp(4), dp(4), dp(4), dp(4));
        groupSeg.setBackground(UiTheme.rounded(this, theme.bg, 12, theme.border, 1));
        TextView personalChoice = label("Pribadi", 13, theme.text, true);
        TextView groupChoice = label("Kelompok", 13, theme.muted, true);
        personalChoice.setGravity(Gravity.CENTER);
        groupChoice.setGravity(Gravity.CENTER);
        personalChoice.setMinimumHeight(dp(40));
        groupChoice.setMinimumHeight(dp(40));
        Runnable refreshGroupChoice = () -> {
            personalChoice.setTextColor(!isGroup[0] ? theme.onPrimary : theme.muted);
            personalChoice.setBackground(UiTheme.ripple(this,
                    !isGroup[0] ? theme.primary : 0x00000000, 10, 0, theme.ripple));
            groupChoice.setTextColor(isGroup[0] ? theme.onPrimary : theme.muted);
            groupChoice.setBackground(UiTheme.ripple(this,
                    isGroup[0] ? theme.primary : 0x00000000, 10, 0, theme.ripple));
        };
        personalChoice.setOnClickListener(view -> { isGroup[0] = false; refreshGroupChoice.run(); });
        groupChoice.setOnClickListener(view -> { isGroup[0] = true; refreshGroupChoice.run(); });
        refreshGroupChoice.run();
        groupSeg.addView(personalChoice, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams gcParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        gcParams.setMarginStart(dp(4));
        groupSeg.addView(groupChoice, gcParams);
        addWithTopMargin(content, groupSeg, 14);

        EditText titleInput = BottomSheets.styledField(this, theme, content,
                "Nama tugas *", existing == null ? "" : existing.title, 100, false);

        // Quick deadline presets
        addWithTopMargin(content, label("Tenggat cepat", 13, theme.muted, true), 12);
        long initial = existing == null ? defaultEndOfDayMillis(0) : existing.deadline;
        if (requestedDate != null) {
            initial = requestedDate.atTime(23, 59).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        }
        final long[] deadline = {initial - initial % 60_000};
        final TextView dateButton = actionButton(Reminders.formatDeadline(deadline[0]), false, () -> {});

        LinearLayout presets = row();
        TextView todayPreset = presetChip("Hari ini · 23.59", () -> {
            deadline[0] = defaultEndOfDayMillis(0);
            dateButton.setText(Reminders.formatDeadline(deadline[0]));
        });
        TextView tomorrowPreset = presetChip("Besok · 23.59", () -> {
            deadline[0] = defaultEndOfDayMillis(1);
            dateButton.setText(Reminders.formatDeadline(deadline[0]));
        });
        TextView plus3Preset = presetChip("+3 hari", () -> {
            deadline[0] = defaultEndOfDayMillis(3);
            dateButton.setText(Reminders.formatDeadline(deadline[0]));
        });
        presets.addView(todayPreset, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(6));
        presets.addView(tomorrowPreset, tp);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f);
        p3.setMarginStart(dp(6));
        presets.addView(plus3Preset, p3);
        addWithTopMargin(content, presets, 6);

        dateButton.setOnClickListener(view -> pickDeadline(deadline, dateButton));
        addWithTopMargin(content, dateButton, 8);

        EditText courseInput = BottomSheets.styledField(this, theme, content,
                "Mata kuliah (opsional)", existing == null ? "" : existing.course, 80, false);
        EditText notesInput = BottomSheets.styledField(this, theme, content,
                "Catatan (opsional)", existing == null ? "" : existing.notes, 500, true);

        Dialog dialog = BottomSheets.create(this, theme, content);
        close.setOnClickListener(view -> dialog.dismiss());

        TextView save = actionButton("Simpan Tugas", true, () -> {
            String taskTitle = titleInput.getText().toString().trim();
            if (taskTitle.isEmpty()) {
                titleInput.setError("Masukkan nama tugas.");
                titleInput.requestFocus();
                return;
            }
            boolean newDeadline = existing == null || existing.deadline != deadline[0];
            if (requestedDate == null && newDeadline && deadline[0] <= System.currentTimeMillis()) {
                showSnackbar("Pilih tenggat yang masih akan datang.", null, null);
                return;
            }
            Task updated = new Task(
                    existing == null ? UUID.randomUUID().toString() : existing.id,
                    taskTitle,
                    courseInput.getText().toString().trim(),
                    notesInput.getText().toString().trim(),
                    deadline[0],
                    existing != null && existing.done,
                    newDeadline ? -1 : existing.notifiedDeadline,
                    newDeadline ? Long.MAX_VALUE : existing.notifiedLead,
                    existing != null && existing.muted,
                    isGroup[0]);
            if (saveManualTask(updated, false, newDeadline && existing != null)) {
                dialog.dismiss();
                if (existing == null) {
                    showGroups = isGroup[0];
                    if (filter == DONE) filter = ALL;
                    renderCurrentTab();
                }
                showSnackbar(existing == null ? "Tugas ditambahkan." : "Tugas diperbarui.", null, null);
            }
        });
        addWithTopMargin(content, save, 16);
        showSheet(dialog);
    }

    private TextView presetChip(String labelText, Runnable onClick) {
        TextView chip = label(labelText, 12, theme.primary, true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinimumHeight(dp(40));
        chip.setPadding(dp(6), dp(8), dp(6), dp(8));
        chip.setBackground(UiTheme.ripple(this, theme.primarySoft, 10, 0, theme.ripple));
        chip.setClickable(true);
        chip.setFocusable(true);
        chip.setOnClickListener(view -> onClick.run());
        return chip;
    }

    private long defaultEndOfDayMillis(int addDays) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate date = LocalDate.now(zone).plusDays(addDays);
        long candidate = date.atTime(23, 59).atZone(zone).toInstant().toEpochMilli();
        if (candidate <= System.currentTimeMillis()) {
            return System.currentTimeMillis() + 3_600_000L;
        }
        return candidate;
    }

    private void openTaskDetailSheet(Task task) {
        LinearLayout content = column();
        String course = courseLabel(task);
        String sourceTag = task.fromUmbyCalendar() ? "Kalender UMBY" : "Tugas manual";
        content.addView(label((course.isEmpty() ? "" : course + " · ") + sourceTag,
                12, theme.primary, true));
        addWithTopMargin(content, label(task.title, 18, theme.text, true), 4);
        long left = task.deadline - System.currentTimeMillis();
        addWithTopMargin(content, label(Reminders.formatDeadline(task.deadline)
                + " · " + statusText(task, left), 13, theme.muted, false), 4);

        if (!task.notes.isEmpty()) {
            LinearLayout noteBox = card(theme.bg, theme.border);
            noteBox.setPadding(dp(12), dp(10), dp(12), dp(10));
            noteBox.addView(label(task.notes, 13, theme.text, false));
            addWithTopMargin(content, noteBox, 10);
        }

        Dialog dialog = BottomSheets.create(this, theme, content);

        addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_check,
                task.done ? "Buka Kembali Tugas" : "Tandai Selesai", false, () -> {
                    dialog.dismiss();
                    toggleTaskDone(task);
                }), 14);

        addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_users,
                task.group ? "Pindahkan ke Tugas Pribadi" : "Pindahkan ke Tugas Kelompok", false, () -> {
                    dialog.dismiss();
                    boolean nextGroup = !task.group;
                    if (updateTask(task.id, current -> current.withGroup(nextGroup))) {
                        showSnackbar(nextGroup ? "Dipindahkan ke tugas kelompok."
                                : "Dipindahkan ke tugas pribadi.", null, null);
                    }
                }), 8);

        addWithTopMargin(content, BottomSheets.actionRow(this, theme,
                task.muted ? R.drawable.ic_bell : R.drawable.ic_bell_off,
                task.muted ? "Aktifkan Alarm Tugas" : "Bisukan Alarm Tugas", false, () -> {
                    dialog.dismiss();
                    boolean nextMute = !task.muted;
                    if (updateTask(task.id, current -> current.withMuted(nextMute))) {
                        showSnackbar(nextMute ? "Alarm tugas dibisukan."
                                : "Alarm tugas diaktifkan.", null, null);
                    }
                }), 8);

        addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_share,
                "Bagikan ke Grup / WhatsApp", false, () -> {
                    dialog.dismiss();
                    shareTask(task);
                }), 8);

        if (task.fromUmbyCalendar()) {
            addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_edit,
                    "Ubah Nama Mata Kuliah", false, () -> {
                        dialog.dismiss();
                        openCourseNameSheet(task);
                    }), 8);
            addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_edit,
                    task.notes.isEmpty() ? "Tambah Catatan Pribadi" : "Edit Catatan Pribadi", false, () -> {
                        dialog.dismiss();
                        openNotesSheet(task);
                    }), 8);
            addWithTopMargin(content, buildChecklistDetailRow(task), 8);
        } else {
            addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_edit,
                    "Edit Tugas", false, () -> {
                        dialog.dismiss();
                        openTaskEditorSheet(task);
                    }), 8);
            addWithTopMargin(content, buildChecklistDetailRow(task), 8);
            View dangerDiv = new View(this);
            dangerDiv.setBackgroundColor(theme.border);
            addWithTopMargin(content, dangerDiv, 10);
            dangerDiv.getLayoutParams().height = Math.max(1, dp(1));
            addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_trash,
                    "Hapus Tugas", true, () -> {
                        dialog.dismiss();
                        confirmDelete(task);
                    }), 10);
        }

        showSheet(dialog);
    }

    private LinearLayout buildChecklistDetailRow(Task task) {
        int doneSteps = 0;
        for (ChecklistStep step : task.checklist) if (step.checked) doneSteps++;
        boolean allDone = !task.checklist.isEmpty() && doneSteps == task.checklist.size();

        LinearLayout item = row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinimumHeight(dp(48));
        item.setPadding(dp(14), dp(10), dp(14), dp(10));
        item.setBackground(UiTheme.ripple(this, theme.primarySoft, 12, theme.primary, theme.ripple));
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(view -> openChecklist(task.id));

        item.addView(UiTheme.iconView(this, R.drawable.ic_tasks, theme.primary, 20));
        TextView title = label("Checklist", 14, theme.primary, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(12));
        item.addView(title, tp);

        if (!task.checklist.isEmpty()) {
            TextView pill = label(task.checklistProgress(), 12,
                    allDone ? theme.safe : theme.primary, true);
            pill.setPadding(dp(8), dp(3), dp(8), dp(3));
            pill.setBackground(UiTheme.rounded(this,
                    allDone ? theme.safeBg : theme.surface, 99, 0, 0));
            item.addView(pill);
        }
        ImageView chevron = UiTheme.iconView(this, R.drawable.ic_chevron_right, theme.primary, 16);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(16), dp(16));
        cp.setMarginStart(dp(6));
        item.addView(chevron, cp);
        return item;
    }

    private Task taskById(String id) {
        for (Task task : tasks) if (task.id.equals(id)) return task;
        return null;
    }

    private void openChecklist(String taskId) {
        Task task = taskById(taskId);
        if (task == null) return;
        int done = 0;
        for (ChecklistStep step : task.checklist) if (step.checked) done++;
        int total = task.checklist.size();
        int pct = total == 0 ? 0 : Math.round((done * 100f) / total);
        boolean allDone = total > 0 && done == total;

        LinearLayout content = column();
        content.addView(label("Checklist", 18, theme.text, true));
        addWithTopMargin(content, label(task.title, 13, theme.muted, false), 2);

        // Hero progress banner
        LinearLayout banner = column();
        banner.setPadding(dp(14), dp(12), dp(14), dp(12));
        banner.setBackground(UiTheme.heroBackground(this, theme));
        LinearLayout bTop = row();
        bTop.setGravity(Gravity.CENTER_VERTICAL);
        String statusHeadline = allDone ? "Semua langkah selesai"
                : total == 0 ? "Belum ada langkah" : pct + "% selesai";
        bTop.addView(label(statusHeadline, 13, theme.heroText, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bTop.addView(label(done + " dari " + total + " langkah", 12, theme.heroMuted, true));
        banner.addView(bTop);

        LinearLayout track = row();
        track.setBackground(UiTheme.rounded(this, theme.heroTrack, 99, 0, 0));
        track.setClipToOutline(true);
        if (total > 0 && done > 0) {
            View fill = new View(this);
            fill.setBackground(UiTheme.rounded(this, allDone ? theme.safe : theme.heroAccent, 99, 0, 0));
            track.addView(fill, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, (float) done));
            if (done < total) {
                track.addView(new View(this), new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, (float) (total - done)));
            }
        }
        LinearLayout.LayoutParams trackParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        trackParams.topMargin = dp(8);
        banner.addView(track, trackParams);
        addWithTopMargin(content, banner, 12);

        if (task.checklist.isEmpty()) {
            LinearLayout empty = column();
            empty.setPadding(dp(14), dp(14), dp(14), dp(14));
            empty.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 12, theme.border, 1));
            empty.addView(label("Tambahkan langkah kecil agar tugas lebih mudah dicicil.",
                    13, theme.muted, false));
            addWithTopMargin(content, empty, 10);
        }

        for (ChecklistStep step : task.checklist) {
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(4), dp(6), dp(6), dp(6));
            item.setBackground(UiTheme.rounded(this, theme.surfaceAlt, 12, theme.border, 1));

            FrameLayout checkHit = new FrameLayout(this);
            checkHit.setClickable(true);
            checkHit.setFocusable(true);
            checkHit.setContentDescription((step.checked ? "Sudah dicentang, " : "Belum dicentang, ")
                    + step.title);
            View circleBg = new View(this);
            circleBg.setBackground(UiTheme.rounded(this,
                    step.checked ? theme.done : 0x00000000, 99,
                    step.checked ? theme.done : theme.border, 2));
            checkHit.addView(circleBg, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
            if (step.checked) {
                checkHit.addView(UiTheme.iconView(this, R.drawable.ic_check, theme.onPrimary, 14),
                        new FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER));
            }
            checkHit.setOnClickListener(view ->
                    changeChecklist(taskId, step.id, ChecklistStep::toggle, null));
            item.addView(checkHit, new LinearLayout.LayoutParams(dp(48), dp(48)));

            LinearLayout info = column();
            info.setPadding(dp(4), dp(4), dp(4), dp(4));
            info.setClickable(true);
            info.setFocusable(true);
            info.setOnClickListener(view ->
                    changeChecklist(taskId, step.id, ChecklistStep::toggle, null));
            TextView stepTitle = label(step.title, 14,
                    step.checked ? theme.muted : theme.text, !step.checked);
            if (step.checked) {
                stepTitle.setPaintFlags(stepTitle.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            info.addView(stepTitle);

            if (task.group && !step.assignee.isEmpty()) {
                LinearLayout pjRow = row();
                pjRow.setGravity(Gravity.CENTER_VERTICAL);
                pjRow.setPadding(dp(4), dp(3), dp(8), dp(3));
                pjRow.setBackground(UiTheme.rounded(this, theme.chipBg, 99, 0, 0));
                String initial = step.assignee.trim().isEmpty() ? "?"
                        : step.assignee.trim().substring(0, 1).toUpperCase(Locale.ROOT);
                TextView avatar = label(initial, 10, theme.primary, true);
                avatar.setGravity(Gravity.CENTER);
                avatar.setBackground(UiTheme.rounded(this, theme.primarySoft, 99, 0, 0));
                pjRow.addView(avatar, new LinearLayout.LayoutParams(dp(18), dp(18)));
                TextView pjName = label(step.assignee, 12, theme.muted, false);
                LinearLayout.LayoutParams pnParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pnParams.setMarginStart(dp(5));
                pjRow.addView(pjName, pnParams);
                LinearLayout.LayoutParams pjParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                pjParams.topMargin = dp(4);
                info.addView(pjRow, pjParams);
            }
            item.addView(info, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            item.addView(iconSquareButton(R.drawable.ic_edit, 0x00000000, theme.muted, 0,
                    "Ubah langkah " + step.title, () -> openChecklistEditor(task, step)));
            addWithTopMargin(content, item, 8);
        }

        TextView add = actionButton("Tambah langkah", true, () -> openChecklistEditor(task, null));
        add.setEnabled(task.checklist.size() < ChecklistStep.MAX_STEPS);
        addWithTopMargin(content, add, 14);

        TextView back = label("Kembali ke detail tugas", 13, theme.muted, true);
        back.setGravity(Gravity.CENTER);
        back.setMinimumHeight(dp(44));
        back.setBackground(UiTheme.ripple(this, 0x00000000, 10, 0, theme.ripple));
        back.setClickable(true);
        back.setFocusable(true);
        back.setOnClickListener(view -> openTaskDetailSheet(task));
        addWithTopMargin(content, back, 6);
        showSheet(BottomSheets.create(this, theme, content));
    }

    private void openChecklistEditor(Task task, ChecklistStep step) {
        LinearLayout content = column();
        content.addView(label(step == null ? "Tambah Langkah" : "Ubah Langkah", 18, theme.text, true));
        EditText name = BottomSheets.styledField(this, theme, content, "Langkah *",
                step == null ? "" : step.title, 200, false);
        EditText person = task.group ? BottomSheets.styledField(this, theme, content,
                "Penanggung jawab (opsional)", step == null ? "" : step.assignee, 100, false) : null;
        addWithTopMargin(content, actionButton("Simpan langkah", true, () -> {
            String title = name.getText().toString().trim();
            if (title.isEmpty()) {
                name.setError("Masukkan nama langkah.");
                return;
            }
            String assignee = person == null ? "" : person.getText().toString().trim();
            if (step == null) {
                changeChecklist(task.id, null, null,
                        new ChecklistStep(UUID.randomUUID().toString(), title, assignee, false));
            } else {
                changeChecklist(task.id, step.id, latest -> new ChecklistStep(latest.id, title,
                        person == null ? latest.assignee : assignee, latest.checked), null);
            }
        }), 12);
        if (step != null) {
            addWithTopMargin(content, BottomSheets.actionRow(this, theme, R.drawable.ic_trash,
                    "Hapus langkah", true, () -> changeChecklist(task.id, step.id, latest -> null, null)), 8);
        }
        addWithTopMargin(content, actionButton("Batal", false, () -> openChecklist(task.id)), 8);
        showSheet(BottomSheets.create(this, theme, content));
    }

    private void changeChecklist(String taskId, String stepId, UnaryOperator<ChecklistStep> change,
            ChecklistStep added) {
        if (updateTask(taskId, task -> {
            List<ChecklistStep> steps = new ArrayList<>(task.checklist);
            if (added != null && steps.size() < ChecklistStep.MAX_STEPS) steps.add(added);
            for (int i = 0; stepId != null && i < steps.size(); i++) {
                if (!stepId.equals(steps.get(i).id)) continue;
                ChecklistStep updated = change.apply(steps.get(i));
                if (updated == null) steps.remove(i);
                else steps.set(i, updated);
                break;
            }
            return task.withChecklist(steps);
        })) openChecklist(taskId);
    }

    private void shareTask(Task task) {
        String course = courseLabel(task);
        StringBuilder body = new StringBuilder();
        body.append(task.group ? "[Tugas Kelompok] " : "[Tugas Kuliah] ").append(task.title).append('\n');
        if (!course.isEmpty()) body.append("Mata kuliah: ").append(course).append('\n');
        body.append("Tenggat: ").append(Reminders.formatDeadline(task.deadline));
        if (!task.notes.isEmpty()) body.append('\n').append("Catatan: ").append(task.notes);
        if (!task.checklist.isEmpty()) {
            body.append("\nChecklist (").append(task.checklistProgress()).append(")");
            for (ChecklistStep step : task.checklist) {
                body.append('\n').append(step.checked ? "[x] " : "[ ] ").append(step.title);
                if (task.group && !step.assignee.isEmpty()) body.append(" · ").append(step.assignee);
            }
        }

        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, body.toString());
        try {
            startActivity(Intent.createChooser(send, "Bagikan tugas"));
        } catch (ActivityNotFoundException error) {
            showSnackbar("Tidak ada aplikasi untuk membagikan teks.", null, null);
        }
    }

    private void openNotesSheet(Task task) {
        LinearLayout content = column();
        content.addView(label("Catatan Pribadi", 18, theme.text, true));
        addWithTopMargin(content, label(task.title, 13, theme.muted, false), 4);
        EditText notesInput = BottomSheets.styledField(this, theme, content,
                "Catatan (tersimpan lokal & aman saat sinkron ulang)", task.notes, 500, true);
        Dialog dialog = BottomSheets.create(this, theme, content);
        addWithTopMargin(content, actionButton("Simpan Catatan", true, () -> {
            String value = notesInput.getText().toString().trim();
            if (updateTask(task.id, current -> current.withNotes(value))) {
                dialog.dismiss();
                showSnackbar("Catatan tersimpan.", null, null);
            }
        }), 16);
        showSheet(dialog);
    }

    private void openProfileSheet() {
        SharedPreferences profile = preferences();
        LinearLayout content = column();
        content.addView(label("Profil Mahasiswa", 18, theme.text, true));

        FrameLayout previewBox = createAvatarBox(80, 26);
        profileSheetInitials = (TextView) previewBox.getChildAt(0);
        profileSheetAvatar = (ImageView) previewBox.getChildAt(1);
        LinearLayout.LayoutParams pvParams = new LinearLayout.LayoutParams(dp(80), dp(80));
        pvParams.gravity = Gravity.CENTER_HORIZONTAL;
        pvParams.topMargin = dp(12);
        content.addView(previewBox, pvParams);

        LinearLayout photoBtns = row();
        photoBtns.setGravity(Gravity.CENTER);
        profileSheetChoose = actionButton("Pilih foto", false, this::pickProfilePhoto);
        profileSheetRemove = actionButton("Hapus foto", false, () -> changeProfilePhoto(null));
        profileSheetRemove.setTextColor(theme.overdue);
        addWeighted(photoBtns, profileSheetChoose, 0);
        addWeighted(photoBtns, profileSheetRemove, 8);
        addWithTopMargin(content, photoBtns, 12);

        EditText nameInput = BottomSheets.styledField(this, theme, content,
                "Nama", profile.getString(PROFILE_NAME, ""), 80, false);
        EditText nimInput = BottomSheets.styledField(this, theme, content,
                "NIM (opsional)", profile.getString(PROFILE_NIM, ""), 24, false);
        nimInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText prodiInput = BottomSheets.styledField(this, theme, content,
                "Program studi (opsional)", profile.getString(PROFILE_PROGRAM, ""), 100, false);

        Dialog dialog = BottomSheets.create(this, theme, content);
        addWithTopMargin(content, actionButton("Simpan Profil", true, () -> {
            boolean saved = profile.edit()
                    .putString(PROFILE_NAME, nameInput.getText().toString().trim())
                    .putString(PROFILE_NIM, nimInput.getText().toString().trim())
                    .putString(PROFILE_PROGRAM, prodiInput.getText().toString().trim()).commit();
            if (!saved) {
                showSnackbar("Profil belum tersimpan. Coba lagi.", null, null);
                return;
            }
            dialog.dismiss();
            renderCurrentTab();
            showSnackbar("Profil disimpan.", null, null);
        }), 16);
        applyPhotoToViews();
        showSheet(dialog);
    }

    private void openCourseNameSheet(Task task) {
        LinearLayout content = column();
        content.addView(label("Ubah Nama Mata Kuliah", 18, theme.text, true));
        if (!task.course.trim().isEmpty()) {
            addWithTopMargin(content,
                    label("Nama ini dipakai untuk semua tugas dari mata kuliah berkode "
                            + task.course.trim() + ".", 13, theme.muted, false), 4);
        }
        EditText nameInput = BottomSheets.styledField(this, theme, content,
                "Nama mata kuliah", CourseNames.get(this, task), 180, false);

        Dialog dialog = BottomSheets.create(this, theme, content);
        addWithTopMargin(content, actionButton("Simpan Nama", true, () -> {
            String value = nameInput.getText().toString().trim();
            if (value.isEmpty() || UmbyCourseCatalog.isCode(value)) {
                nameInput.setError("Masukkan nama mata kuliah.");
                return;
            }
            saveCourseName(task, value, dialog);
        }), 16);
        if (CourseNames.hasOverride(this, task)) {
            addWithTopMargin(content, actionButton("Pakai Otomatis", false,
                    () -> saveCourseName(task, "", dialog)), 8);
        }
        showSheet(dialog);
    }

    private void saveCourseName(Task task, String name, Dialog dialog) {
        if (!CourseNames.setOverride(this, task, name)) {
            showSnackbar("Nama mata kuliah belum tersimpan. Coba lagi.", null, null);
            return;
        }
        dialog.dismiss();
        if (name.isEmpty()) CourseNames.resolve(this, tasks);
        courseUpdate.run();
        showSnackbar("Nama mata kuliah diperbarui.", null, null);
    }

    private void openCalendarLinkSheet() {
        LinearLayout content = column();
        content.addView(label("Sambungkan Kalender UMBY", 18, theme.text, true));
        addWithTopMargin(content,
                label("Di e-learning UMBY, pilih Events related to courses dan Recent and next 60 days. "
                        + "Tekan Get Calendar URL, lalu tempel tautannya di sini.", 13, theme.muted, false), 4);
        EditText linkInput = BottomSheets.styledField(this, theme, content,
                "Tautan kalender UMBY", "", 4096, false);
        linkInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        linkInput.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        linkInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);

        Dialog dialog = BottomSheets.create(this, theme, content);
        addWithTopMargin(content, actionButton("Sambungkan", true, () -> {
            try {
                if (CalendarSync.connect(this, MoodleCalendar.validateLink(linkInput.getText().toString()))) {
                    dialog.dismiss();
                    renderCurrentTab();
                    showSnackbar("Menyambungkan kalender UMBY…", null, null);
                } else {
                    linkInput.setError("Tautan belum tersimpan. Coba lagi.");
                }
            } catch (IllegalArgumentException error) {
                linkInput.setError("Gunakan tautan dari Get Calendar URL di e-learning UMBY.");
            }
        }), 16);
        showSheet(dialog);
    }

    // ==================== DIALOG HELPERS & ACTIONS ====================

    private void pickDeadline(long[] deadline, TextView button) {
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime current = Instant.ofEpochMilli(deadline[0]).atZone(zone);
        new DatePickerDialog(this, theme.dialogTheme, (picker, year, month, day) -> {
            new TimePickerDialog(this, theme.dialogTheme, (time, hour, minute) -> {
                LocalDateTime selected = LocalDateTime.of(year, month + 1, day, hour, minute);
                deadline[0] = selected.atZone(zone).toInstant().toEpochMilli();
                button.setText(Reminders.formatDeadline(deadline[0]));
            }, current.getHour(), current.getMinute(), true).show();
        }, current.getYear(), current.getMonthValue() - 1, current.getDayOfMonth()).show();
    }

    private void confirmDelete(Task task) {
        new AlertDialog.Builder(this, theme.dialogTheme)
                .setTitle("Hapus tugas?")
                .setMessage(task.title)
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (dialog, which) -> saveManualTask(task, true, true))
                .show();
    }

    private void confirmDisconnectCalendar() {
        new AlertDialog.Builder(this, theme.dialogTheme)
                .setTitle("Putuskan kalender?")
                .setMessage("Tugas hasil sinkronisasi akan dihapus dari DueKu.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Putuskan", (dialog, which) -> {
                    try {
                        if (!CalendarSync.disconnect(this)) {
                            showSnackbar("Kalender belum bisa diputuskan. Coba lagi.", null, null);
                        } else {
                            loadTasks();
                            renderCurrentTab();
                            showSnackbar("Kalender UMBY diputuskan.", null, null);
                        }
                    } catch (IllegalStateException error) {
                        showSnackbar("Data kalender tidak dapat disimpan.", null, null);
                    }
                }).show();
    }

    private void pickProfilePhoto() {
        if (profilePhotoBusy) return;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"),
                        REQUEST_PROFILE_PHOTO);
                return;
            } catch (ActivityNotFoundException ignored) {
                // Fallback to document picker.
            }
        }
        Intent source = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        try {
            startActivityForResult(source, REQUEST_PROFILE_PHOTO);
        } catch (ActivityNotFoundException error) {
            showSnackbar("Pemilih foto tidak tersedia di perangkat ini.", null, null);
        }
    }

    private void changeProfilePhoto(Uri photo) {
        if (profilePhotoBusy) return;
        profilePhotoBusy = true;
        applyPhotoToViews();
        Context app = getApplicationContext();
        PROFILE_PHOTO_IO.execute(() -> {
            boolean saved = false;
            try {
                if (photo == null) ProfilePhoto.remove(app);
                else ProfilePhoto.save(app, photo);
                saved = true;
            } catch (IOException | IllegalArgumentException | SecurityException ignored) {
                // Keep the previous photo if the selected image cannot be read or saved.
            }
            if (saved) {
                app.getSharedPreferences("tenggat", MODE_PRIVATE).edit()
                        .putLong(PROFILE_PHOTO_REVISION, System.nanoTime()).apply();
            }
            boolean done = saved;
            handler.post(() -> {
                if (isDestroyed()) return;
                profilePhotoBusy = false;
                currentPhoto = ProfilePhoto.peekCached();
                applyPhotoToViews();
                if (done) {
                    showSnackbar(photo == null ? "Foto profil dihapus." : "Foto profil disimpan.",
                            null, null);
                } else {
                    showSnackbar(photo == null ? "Foto belum bisa dihapus."
                            : "Foto belum bisa disimpan. Coba gambar lain.", null, null);
                }
            });
        });
    }

    private boolean updateTask(String id, UnaryOperator<Task> change) {
        try {
            List<Task> current = store.read();
            for (int index = 0; index < current.size(); index++) {
                Task task = current.get(index);
                if (!task.id.equals(id)) continue;
                Task updated = change.apply(task);
                current.set(index, updated);
                if (!store.save(current)) {
                    showSnackbar("Perubahan belum tersimpan. Coba lagi.", null, null);
                    return false;
                }
                if (updated.done || updated.muted) Reminders.clearTaskNotification(this, id);
                refreshReminders();
                renderCurrentTab();
                return true;
            }
            tasks = current;
            renderCurrentTab();
            return false;
        } catch (IllegalStateException error) {
            showSnackbar("Data tugas tidak dapat disimpan.", null, null);
            return false;
        }
    }

    private boolean saveManualTask(Task replacement, boolean delete, boolean clearNotification) {
        try {
            List<Task> changed = store.read();
            int position = -1;
            for (int index = 0; index < changed.size(); index++) {
                if (changed.get(index).id.equals(replacement.id)) {
                    position = index;
                    break;
                }
            }
            if (delete && position >= 0) {
                changed.remove(position);
            } else if (position >= 0) {
                Task current = changed.get(position);
                boolean sameDeadline = current.deadline == replacement.deadline;
                changed.set(position, new Task(
                        replacement.id, replacement.title, replacement.course,
                        replacement.notes, replacement.deadline, current.done,
                        sameDeadline ? current.notifiedDeadline : -1,
                        sameDeadline ? current.notifiedLead : Long.MAX_VALUE,
                        current.muted, replacement.group, current.checklist));
            } else if (!delete) {
                changed.add(replacement);
            }
            if (!store.save(changed)) {
                showSnackbar("Perubahan belum tersimpan. Coba lagi.", null, null);
                return false;
            }
            if (clearNotification) Reminders.clearTaskNotification(this, replacement.id);
            refreshReminders();
            renderCurrentTab();
            return true;
        } catch (IllegalStateException error) {
            showSnackbar("Data tugas tidak dapat disimpan.", null, null);
            return false;
        }
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
                && (!preferences().getBoolean("askedNotifications", false)
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        } else {
            openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) {
            openSettings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    private void openReminderSound() {
        try {
            startActivity(Reminders.soundSettings(this));
        } catch (ActivityNotFoundException error) {
            openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private void openSettings(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException error) {
            showSnackbar("Buka izin DueKu di Setelan Android.", null, null);
        }
    }

    // ==================== SNACKBAR ====================

    private void showSnackbar(String message, String actionLabel, Runnable undoAction) {
        if (snackbar == null) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            return;
        }
        handler.removeCallbacks(hideSnackbar);
        snackbarText.setText(message);
        pendingUndo = undoAction;
        if (actionLabel != null && undoAction != null) {
            snackbarAction.setText(actionLabel);
            snackbarAction.setVisibility(View.VISIBLE);
        } else {
            snackbarAction.setVisibility(View.GONE);
        }
        snackbar.setVisibility(View.VISIBLE);
        handler.postDelayed(hideSnackbar, SNACKBAR_DURATION);
    }

    private void dismissSnackbar() {
        handler.removeCallbacks(hideSnackbar);
        pendingUndo = null;
        if (snackbar != null) snackbar.setVisibility(View.GONE);
    }

    // ==================== VIEW HELPERS ====================

    private View iconSquareButton(int iconResId, int fill, int tint, int borderColor,
            String description, Runnable action) {
        FrameLayout touch = new FrameLayout(this);
        touch.setClickable(true);
        touch.setFocusable(true);
        touch.setContentDescription(description);
        touch.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(48)));
        View bg = new View(this);
        bg.setBackground(UiTheme.ripple(this, fill, 12, borderColor, theme.ripple));
        touch.addView(bg, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        touch.addView(UiTheme.iconView(this, iconResId, tint, 20),
                new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        touch.setOnClickListener(view -> action.run());
        return touch;
    }

    private LinearLayout card(int fill, int strokeColor) {
        LinearLayout view = column();
        view.setPadding(dp(16), dp(15), dp(16), dp(15));
        view.setBackground(UiTheme.rounded(this, fill, 16, strokeColor, 1));
        return view;
    }

    private TextView actionButton(String text, boolean primary, Runnable action) {
        TextView view = label(text, 14, primary ? theme.onPrimary : theme.text, true);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(48));
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
        view.setBackground(UiTheme.ripple(this,
                primary ? theme.primary : theme.surfaceAlt,
                12, primary ? 0 : theme.border, theme.ripple));
        view.setClickable(true);
        view.setFocusable(true);
        view.setOnClickListener(ignored -> action.run());
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private void addWithTopMargin(LinearLayout container, View child, int marginTopDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginTopDp);
        container.addView(child, params);
    }

    private void addWeighted(LinearLayout container, View child, int marginStartDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(dp(marginStartDp));
        container.addView(child, params);
    }

    private TextView label(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private int dp(int value) {
        return UiTheme.dp(this, value);
    }
}
