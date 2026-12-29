package id.tenggat.kuliah;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.UnaryOperator;

public final class MainActivity extends Activity {
    private static final int BACKGROUND = 0xFF11141B;
    private static final int SURFACE = 0xFF1A202B;
    private static final int BORDER = 0xFF333C4C;
    private static final int TEXT = 0xFFF4F6FA;
    private static final int MUTED = 0xFFBBC4D4;
    private static final int LIME = 0xFFD9F478;
    private static final int INK = 0xFF171E0D;
    private static final int WARNING = 0xFFFFC48A;
    private static final int REQUEST_NOTIFICATIONS = 1;
    private static final int REQUEST_PROFILE_PHOTO = 2;
    private static final int ALL = 0;
    private static final int OPEN = 1;
    private static final int DONE = 2;
    private static final String PROFILE_NAME = "profileName";
    private static final String PROFILE_NIM = "profileNim";
    private static final String PROFILE_PROGRAM = "profileProgram";
    private static final String PROFILE_PHOTO_REVISION = "profilePhotoRevision";
    private static final ExecutorService PROFILE_PHOTO_IO = Executors.newSingleThreadExecutor();
    private static final DateTimeFormatter TODAY =
            DateTimeFormatter.ofPattern("EEEE, d MMMM", Reminders.INDONESIAN);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable profilePhotoUpdate = this::renderProfile;
    private final Map<TextView, Task> statusLabels = new LinkedHashMap<>();
    private final Map<TextView, Task> courseLabels = new LinkedHashMap<>();
    private final Runnable courseUpdate = () -> {
        for (Map.Entry<TextView, Task> entry : courseLabels.entrySet()) {
            entry.getKey().setText(courseLabel(entry.getValue()));
        }
        updateTime();
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener courseNamesListener = (preferences, key) -> {
        handler.removeCallbacks(courseUpdate);
        handler.post(courseUpdate);
    };
    private final Runnable calendarUpdate = () -> {
        try {
            tasks = this.store.read();
            storageReadable = true;
        } catch (IllegalStateException error) {
            storageReadable = false;
        }
        renderTasks();
        renderCalendar();
        CourseNames.resolve(this, this.tasks);
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener calendarListener = (preferences, key) -> {
        if (CalendarSync.LINK.equals(key) || CalendarSync.STATUS.equals(key) || CalendarSync.LAST_SYNC.equals(key)) {
            handler.removeCallbacks(calendarUpdate);
            handler.post(calendarUpdate);
        } else if (PROFILE_PHOTO_REVISION.equals(key)) {
            handler.post(profilePhotoUpdate);
        }
    };
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            updateTime();
            handler.postDelayed(this, 15_000);
        }
    };
    private TaskStore store;
    private List<Task> tasks = new ArrayList<>();
    private LinearLayout rows;
    private LinearLayout settings;
    private LinearLayout calendarPanel;
    private TextView dateLabel;
    private TextView profileGreeting;
    private TextView profileButton;
    private ImageView profileAvatar;
    private ImageView profilePhotoPreview;
    private TextView profilePhotoChoose;
    private TextView profilePhotoRemove;
    private TextView personalTab;
    private TextView groupTab;
    private TextView nextHeading;
    private TextView nextTitle;
    private TextView nextCourse;
    private TextView nextTime;
    private TextView taskCount;
    private TextView addTask;
    private final TextView[] filterButtons = new TextView[3];
    private int filter = ALL;
    private boolean showGroups;
    private boolean profilePhotoBusy;
    private boolean storageReadable = true;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            filter = state.getInt("filter", ALL);
            showGroups = state.getBoolean("showGroups");
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        store = new TaskStore(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACKGROUND);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        LinearLayout page = column();
        page.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(page);
        setContentView(scroll);
        scroll.requestApplyInsets();

        dateLabel = label("", 13, MUTED, false);
        page.addView(dateLabel);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        addWeighted(header, label(getString(R.string.app_name), 38, TEXT, true), 0);
        TextView soundButton = button("Nada", false, this::openReminderSound);
        soundButton.setContentDescription("Pilih nada pengingat");
        addHeaderButton(header, soundButton);
        profileButton = button("Profil", false, this::openProfile);
        addHeaderButton(header, profileButton);
        profileAvatar = avatarView();
        profileAvatar.setContentDescription("Buka profil DueKu");
        profileAvatar.setOnClickListener(view -> openProfile());
        profileAvatar.setFocusable(true);
        LinearLayout.LayoutParams avatarSize = new LinearLayout.LayoutParams(dp(48), dp(48));
        avatarSize.setMarginStart(dp(8));
        header.addView(profileAvatar, avatarSize);
        profileAvatar.setVisibility(View.GONE);
        add(page, header, 4);
        profileGreeting = label("", 15, MUTED, false);
        add(page, profileGreeting, 3);
        addTask = button("+ Tambah tugas", true, () -> openEditor(null));
        add(page, addTask, 20);

        LinearLayout sections = row();
        personalTab = button("Tugas pribadi", false, () -> selectSection(false));
        groupTab = button("Tugas kelompok", false, () -> selectSection(true));
        addWeighted(sections, personalTab, 0);
        addWeighted(sections, groupTab, 7);
        add(page, sections, 12);

        LinearLayout upcoming = panel(0xFF26321E);
        nextHeading = label("", 13, LIME, true);
        upcoming.addView(nextHeading);
        nextTitle = label("", 23, TEXT, true);
        nextCourse = label("", 15, MUTED, false);
        nextTime = label("", 15, LIME, false);
        add(upcoming, nextTitle, 6);
        add(upcoming, nextCourse, 4);
        add(upcoming, nextTime, 5);
        add(page, upcoming, 14);

        calendarPanel = panel(SURFACE);
        add(page, calendarPanel, 14);
        taskCount = label("", 19, TEXT, true);
        add(page, taskCount, 22);
        LinearLayout filters = row();
        String[] filterNames = {"Semua", "Aktif", "Selesai"};
        for (int index = 0; index < filterNames.length; index++) {
            final int value = index;
            filterButtons[index] = button(filterNames[index], false, () -> {
                filter = value;
                renderTasks();
            });
            addWeighted(filters, filterButtons[index], index == 0 ? 0 : 7);
        }
        add(page, filters, 9);
        rows = column();
        add(page, rows, 8);
        settings = panel(SURFACE);
        add(page, settings, 18);
    }

    @Override protected void onResume() {
        super.onResume();
        preferences().registerOnSharedPreferenceChangeListener(calendarListener);
        CourseNames.preferences(this).registerOnSharedPreferenceChangeListener(courseNamesListener);
        CalendarSync.ensureJob(this);
        refreshReminders();
        CourseNames.resolve(this, tasks);
        renderTasks();
        renderCalendar();
        renderSettings();
        renderProfile();
        handler.removeCallbacks(clock);
        handler.post(clock);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(clock);
        preferences().unregisterOnSharedPreferenceChangeListener(calendarListener);
        CourseNames.preferences(this).unregisterOnSharedPreferenceChangeListener(courseNamesListener);
        handler.removeCallbacks(calendarUpdate);
        handler.removeCallbacks(courseUpdate);
        handler.removeCallbacks(profilePhotoUpdate);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("filter", filter);
        state.putBoolean("showGroups", showGroups);
        super.onSaveInstanceState(state);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == REQUEST_NOTIFICATIONS) {
            preferences().edit().putBoolean("askedNotifications", true).apply();
            refreshReminders();
            renderTasks();
            renderSettings();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != REQUEST_PROFILE_PHOTO || result != RESULT_OK) return;
        Uri photo = data == null ? null : data.getData();
        if (photo == null || !"content".equals(photo.getScheme())) {
            show("Foto tidak dapat dibuka. Pilih foto lain.");
            return;
        }
        changeProfilePhoto(photo);
    }

    private SharedPreferences preferences() {
        return getSharedPreferences("tenggat", MODE_PRIVATE);
    }

    private void refreshReminders() {
        try {
            Reminders.refresh(this);
            tasks = store.read();
            storageReadable = true;
        } catch (IllegalStateException error) {
            storageReadable = false;
        }
    }

    private void selectSection(boolean group) {
        if (showGroups == group) return;
        showGroups = group;
        filter = ALL;
        renderTasks();
    }

    private void renderTasks() {
        addTask.setEnabled(storageReadable);
        addTask.setText(showGroups ? "+ Tambah tugas kelompok" : "+ Tambah tugas");
        styleButton(personalTab, !showGroups);
        styleButton(groupTab, showGroups);
        personalTab.setSelected(!showGroups);
        groupTab.setSelected(showGroups);
        long active = tasks.stream().filter(task -> task.group == showGroups && !task.done).count();
        taskCount.setText((showGroups ? "Kelompok" : "Pribadi") + " · " + active + " aktif");
        for (int index = 0; index < filterButtons.length; index++) {
            TextView view = filterButtons[index];
            styleButton(view, index == filter);
            view.setSelected(index == filter);
        }
        statusLabels.clear();
        courseLabels.clear();
        rows.removeAllViews();
        if (!storageReadable) {
            add(rows, label("Data tugas tidak dapat dibaca. Coba buka ulang aplikasi.", 15, WARNING, false), 8);
            updateTime();
            return;
        }
        List<Task> sorted = new ArrayList<>(tasks);
        sorted.removeIf(task -> task.group != showGroups);
        sorted.sort(Comparator.comparing((Task task) -> task.done).thenComparingLong(task -> task.deadline));
        for (Task task : sorted) {
            if ((filter == OPEN && task.done) || (filter == DONE && !task.done)) continue;
            add(rows, taskCard(task), rows.getChildCount() == 0 ? 0 : 8);
        }
        if (rows.getChildCount() == 0) {
            String empty = filter == DONE ? "Belum ada tugas selesai" : "Belum ada tugas aktif";
            if (filter == ALL) empty = showGroups ? "Belum ada tugas kelompok" : "Belum ada tugas pribadi";
            LinearLayout card = panel(SURFACE);
            card.addView(label(empty, 16, MUTED, false));
            rows.addView(card);
        }
        updateTime();
    }

    private LinearLayout taskCard(Task task) {
        LinearLayout card = panel(SURFACE);
        TextView status = label("", 13, LIME, true);
        statusLabels.put(status, task);
        card.addView(status);
        add(card, label(task.title, 21, TEXT, true), 5);
        if (task.fromUmbyCalendar()) {
            LinearLayout courseRow = row();
            courseRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = label(courseLabel(task), 15, MUTED, false);
            courseLabels.put(name, task);
            addWeighted(courseRow, name, 0);
            TextView editCourse = button("Ubah", false, () -> openCourseName(task));
            editCourse.setContentDescription("Ubah nama mata kuliah untuk " + task.title);
            addHeaderButton(courseRow, editCourse);
            add(card, courseRow, 4);
        } else if (!task.course.isEmpty()) {
            add(card, label(task.course, 15, MUTED, false), 4);
        }
        add(card, label(Reminders.formatDeadline(task.deadline), 14, MUTED, false), 4);
        if (!task.notes.isEmpty()) add(card, label(task.notes, 14, TEXT, false), 7);

        LinearLayout actions = row();
        addWeighted(actions, button(task.done ? "Buka lagi" : "Selesai", false,
                () -> updateTask(task.id, current -> current.withDone(!current.done))), 0);
        TextView groupAction = button(task.group ? "Jadikan pribadi" : "Tugas kelompok", false,
                () -> updateTask(task.id, current -> current.withGroup(!current.group)));
        if (task.fromUmbyCalendar()) {
            addWeighted(actions, button(task.muted ? "Aktifkan alarm" : "Bisukan alarm", false,
                    () -> updateTask(task.id, current -> current.withMuted(!current.muted))), 7);
            addWeighted(actions, groupAction, 7);
            add(card, actions, 12);
            return card;
        }
        addWeighted(actions, button("Edit", false, () -> openEditor(task)), 7);
        addWeighted(actions, button("Hapus", false, () -> confirmDelete(task)), 7);
        add(card, actions, 12);
        add(card, groupAction, 7);
        return card;
    }

    private void updateTime() {
        long now = System.currentTimeMillis();
        dateLabel.setText(TODAY.format(ZonedDateTime.now()));
        Task next = tasks.stream().filter(task -> task.group == showGroups && !task.done && task.deadline > now)
                .min(Comparator.comparingLong(task -> task.deadline)).orElse(null);
        nextHeading.setText(showGroups ? "Tenggat kelompok terdekat" : "Tenggat pribadi terdekat");
        nextTitle.setText(next == null ? "Belum ada tenggat mendatang" : next.title);
        String course = next == null ? "" : courseLabel(next);
        nextCourse.setText(course);
        nextCourse.setVisibility(course.isEmpty() ? View.GONE : View.VISIBLE);
        nextTime.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (next != null) nextTime.setText(Reminders.formatDeadline(next.deadline)
                + "\n" + remaining(next.deadline - now) + " lagi");
        for (Map.Entry<TextView, Task> entry : statusLabels.entrySet()) {
            Task task = entry.getValue();
            long timeLeft = task.deadline - now;
            String status = task.done ? "Selesai" : timeLeft <= 0 ? "Lewat tenggat" : remaining(timeLeft) + " lagi";
            if (task.muted && !task.done) status += " · Alarm dibisukan";
            entry.getKey().setText(status);
            entry.getKey().setTextColor(task.done ? MUTED : timeLeft <= Task.REMINDER_LEAD ? WARNING : LIME);
        }
    }

    private String remaining(long milliseconds) {
        long minutes = (milliseconds + 59_999) / 60_000;
        long hours = minutes / 60;
        if (hours >= 24) return (hours / 24) + " hari " + (hours % 24) + " jam";
        if (hours > 0) return hours + " jam " + (minutes % 60) + " menit";
        return minutes + " menit";
    }

    private String courseLabel(Task task) {
        String name = CourseNames.get(this, task);
        return name.isEmpty() && task.fromUmbyCalendar() ? "Nama mata kuliah belum tersedia" : name;
    }

    private void openCourseName(Task task) {
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(6), dp(22), dp(8));
        EditText name = field(fields, "Nama mata kuliah", CourseNames.get(this, task), 180, false);
        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("Ubah nama mata kuliah").setView(fields)
                .setNegativeButton("Batal", null).setPositiveButton("Simpan", null);
        if (!task.course.trim().isEmpty()) {
            builder.setMessage("Nama ini dipakai untuk semua tugas dari mata kuliah yang sama.");
        }
        if (CourseNames.hasOverride(this, task)) builder.setNeutralButton("Pakai otomatis", null);
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String value = name.getText().toString().trim();
                if (value.isEmpty() || UmbyCourseCatalog.isCode(value)) {
                    name.setError("Masukkan nama mata kuliah.");
                    return;
                }
                saveCourseName(task, value, dialog);
            });
            if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
                        saveCourseName(task, "", dialog));
            }
        });
        dialog.show();
    }

    private void saveCourseName(Task task, String name, AlertDialog dialog) {
        if (!CourseNames.setOverride(this, task, name)) {
            show("Nama mata kuliah belum tersimpan. Coba lagi.");
            return;
        }
        dialog.dismiss();
        if (name.isEmpty()) CourseNames.resolve(this, tasks);
        courseUpdate.run();
    }

    private void renderProfile() {
        String name = preferences().getString(PROFILE_NAME, "");
        profileGreeting.setText(name.isEmpty() ? "Pengingat tugas kuliah" : "Halo, " + name);
        Bitmap photo = ProfilePhoto.read(this);
        profileAvatar.setImageBitmap(photo);
        profileAvatar.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        profileButton.setVisibility(photo == null ? View.VISIBLE : View.GONE);
        if (profilePhotoPreview != null) {
            profilePhotoPreview.setImageBitmap(photo);
            profilePhotoPreview.setVisibility(photo == null ? View.GONE : View.VISIBLE);
            profilePhotoChoose.setText(profilePhotoBusy ? "Memproses foto…" : photo == null ? "Pilih foto" : "Ganti foto");
            profilePhotoChoose.setEnabled(!profilePhotoBusy);
            profilePhotoRemove.setEnabled(!profilePhotoBusy);
            profilePhotoRemove.setVisibility(photo == null ? View.GONE : View.VISIBLE);
        }
    }

    private void openProfile() {
        SharedPreferences profile = preferences();
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(6), dp(22), dp(8));
        profilePhotoPreview = avatarView();
        profilePhotoPreview.setContentDescription("Foto profil saat ini");
        LinearLayout.LayoutParams previewSize = new LinearLayout.LayoutParams(dp(80), dp(80));
        previewSize.gravity = Gravity.CENTER_HORIZONTAL;
        fields.addView(profilePhotoPreview, previewSize);
        LinearLayout photoActions = row();
        profilePhotoChoose = button("Pilih foto", false, this::pickProfilePhoto);
        profilePhotoRemove = button("Hapus foto", false, () -> changeProfilePhoto(null));
        addWeighted(photoActions, profilePhotoChoose, 0);
        addWeighted(photoActions, profilePhotoRemove, 7);
        add(fields, photoActions, 10);
        EditText name = field(fields, "Nama", profile.getString(PROFILE_NAME, ""), 80, false);
        EditText nim = field(fields, "NIM (opsional)", profile.getString(PROFILE_NIM, ""), 24, false);
        nim.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText program = field(fields, "Program studi (opsional)",
                profile.getString(PROFILE_PROGRAM, ""), 100, false);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Profil")
                .setView(scroll).setNegativeButton("Batal", null).setPositiveButton("Simpan", null).create();
        dialog.setOnDismissListener(ignored -> {
            profilePhotoPreview = null;
            profilePhotoChoose = null;
            profilePhotoRemove = null;
        });
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(view -> {
                    boolean saved = profile.edit()
                            .putString(PROFILE_NAME, name.getText().toString().trim())
                            .putString(PROFILE_NIM, nim.getText().toString().trim())
                            .putString(PROFILE_PROGRAM, program.getText().toString().trim()).commit();
                    if (!saved) {
                        show("Profil belum tersimpan. Coba lagi.");
                        return;
                    }
                    dialog.dismiss();
                    renderProfile();
                }));
        dialog.show();
        renderProfile();
    }

    private ImageView avatarView() {
        ImageView avatar = new ImageView(this);
        avatar.setBackground(surface(SURFACE, 80, BORDER));
        avatar.setClipToOutline(true);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        return avatar;
    }

    private void pickProfilePhoto() {
        if (profilePhotoBusy) return;
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"),
                        REQUEST_PROFILE_PHOTO);
                return;
            } catch (ActivityNotFoundException ignored) {
                // The document picker is available on older Android versions and other devices.
            }
        }
        Intent source = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        try {
            startActivityForResult(source, REQUEST_PROFILE_PHOTO);
        } catch (ActivityNotFoundException error) {
            show("Pemilih foto tidak tersedia di perangkat ini.");
        }
    }

    private void changeProfilePhoto(Uri photo) {
        if (profilePhotoBusy) return;
        profilePhotoBusy = true;
        renderProfile();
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
            if (saved) app.getSharedPreferences("tenggat", MODE_PRIVATE).edit()
                    .putLong(PROFILE_PHOTO_REVISION, System.nanoTime()).apply();
            boolean done = saved;
            handler.post(() -> {
                if (isDestroyed()) return;
                profilePhotoBusy = false;
                renderProfile();
                if (done) show(photo == null ? "Foto profil dihapus." : "Foto profil disimpan.");
                else show(photo == null ? "Foto belum bisa dihapus." : "Foto belum bisa disimpan. Coba gambar lain.");
            });
        });
    }

    private void renderCalendar() {
        calendarPanel.removeAllViews();
        calendarPanel.addView(label("Kalender e-learning UMBY", 17, TEXT, true));
        if (!CalendarSync.connected(this)) {
            add(calendarPanel, label("Sambungkan tautan kalender untuk mengambil tenggat otomatis.",
                    14, MUTED, false), 5);
            LinearLayout actions = row();
            addWeighted(actions, button("Sambungkan", false, this::openCalendarLink), 0);
            addWeighted(actions, button("Buka SSO UMBY", false, () -> openSettings(
                    new Intent(Intent.ACTION_VIEW, Uri.parse(CalendarSync.PORTAL)))), 7);
            add(calendarPanel, actions, 10);
            return;
        }
        long now = System.currentTimeMillis();
        long upcoming = tasks.stream()
                .filter(task -> task.fromUmbyCalendar() && !task.done && task.deadline > now).count();
        long lastSync = preferences().getLong(CalendarSync.LAST_SYNC, 0L);
        String info = lastSync == 0 ? "Menunggu sinkronisasi pertama"
                : upcoming + " tenggat mendatang · " + Reminders.formatDeadline(lastSync);
        add(calendarPanel, label(info, 14, MUTED, false), 5);
        boolean syncing = CalendarSync.syncing();
        String status = preferences().getString(CalendarSync.STATUS, "");
        if (syncing) status = "Menyinkronkan kalender…";
        if (!status.isEmpty()) add(calendarPanel, label(status, 14, syncing ? MUTED : WARNING, false), 5);

        LinearLayout actions = row();
        TextView sync = button("Sinkronkan", false, () -> {
            CalendarSync.sync(this, null, () -> {});
            renderCalendar();
        });
        sync.setEnabled(!syncing);
        addWeighted(actions, sync, 0);
        addWeighted(actions, button("Ganti URL", false, this::openCalendarLink), 7);
        addWeighted(actions, button("Putuskan", false, this::confirmDisconnectCalendar), 7);
        add(calendarPanel, actions, 10);
    }

    private void openCalendarLink() {
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(6), dp(22), dp(8));
        EditText link = field(fields, "Tautan kalender UMBY", "", 4096, false);
        link.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        link.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        link.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Sambungkan kalender UMBY")
                .setMessage("Di e-learning, pilih Events related to courses dan Recent and next 60 days. "
                        + "Tekan Get Calendar URL, lalu tempel tautannya di sini.")
                .setView(fields).setNegativeButton("Batal", null).setPositiveButton("Sambungkan", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                if (CalendarSync.connect(this, MoodleCalendar.validateLink(link.getText().toString()))) dialog.dismiss();
                else link.setError("Tautan belum tersimpan. Coba lagi.");
            } catch (IllegalArgumentException error) {
                link.setError("Gunakan tautan dari Get Calendar URL di e-learning UMBY.");
            }
        }));
        dialog.show();
    }

    private void confirmDisconnectCalendar() {
        new AlertDialog.Builder(this).setTitle("Putuskan kalender?")
                .setMessage("Tugas hasil sinkronisasi akan dihapus dari DueKu.")
                .setNegativeButton("Batal", null).setPositiveButton("Putuskan", (dialog, which) -> {
                    try {
                        if (!CalendarSync.disconnect(this)) show("Kalender belum bisa diputuskan. Coba lagi.");
                    } catch (IllegalStateException error) {
                        show("Data kalender tidak dapat disimpan.");
                    }
                }).show();
    }

    private void updateTask(String id, UnaryOperator<Task> change) {
        try {
            List<Task> current = store.read();
            for (int index = 0; index < current.size(); index++) {
                Task task = current.get(index);
                if (!task.id.equals(id)) continue;
                Task updated = change.apply(task);
                current.set(index, updated);
                if (!store.save(current)) {
                    show("Perubahan belum tersimpan. Coba lagi.");
                    return;
                }
                if (updated.done || updated.muted) Reminders.clearTaskNotification(this, id);
                refreshReminders();
                renderTasks();
                renderCalendar();
                if (updated.group != task.group) {
                    show(updated.group ? "Dipindahkan ke tugas kelompok." : "Dipindahkan ke tugas pribadi.");
                } else if (updated.done != task.done) {
                    show(updated.done ? "Tugas ditandai selesai." : "Tugas dibuka lagi.");
                }
                return;
            }
            tasks = current;
            renderTasks();
        } catch (IllegalStateException error) {
            show("Data tugas tidak dapat disimpan.");
        }
    }

    private void renderSettings() {
        settings.removeAllViews();
        settings.addView(label("Pengingat otomatis", 17, TEXT, true));
        boolean notifications = Reminders.notificationsAllowed(this);
        boolean exact = Reminders.exactAlarmsAllowed(this);
        String message;
        if (!notifications) {
            message = "Izinkan notifikasi agar pengingat muncul saat aplikasi ditutup.";
        } else if (!exact) {
            message = "Izinkan alarm tepat waktu agar Android menjadwalkan pengingat 30 menit sebelum tenggat.";
        } else {
            message = "Aktif · 30 menit sebelum tenggat";
        }
        add(settings, label(message, 14, notifications && exact ? LIME : MUTED, false), 6);
        add(settings, label("Nada pengingat · " + Reminders.soundName(this), 14, MUTED, false), 6);
        if (!notifications) {
            add(settings, button("Aktifkan notifikasi", false, this::requestNotifications), 10);
        } else if (!exact) {
            add(settings, button("Izinkan alarm tepat waktu", false,
                    () -> openSettings(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.fromParts("package", getPackageName(), null)))), 10);
        }
        if (notifications) {
            add(settings, button("Tes notifikasi", false, () -> {
                if (!Reminders.sendTest(this)) show("Notifikasi belum diizinkan.");
            }), 10);
        }
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED
                && (!preferences().getBoolean("askedNotifications", false)
                || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        } else {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            openSettings(intent);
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
            show("Buka izin DueKu di Setelan Android.");
        }
    }

    private void openEditor(Task task) {
        LinearLayout fields = column();
        fields.setPadding(dp(22), dp(6), dp(22), dp(8));
        EditText title = field(fields, "Nama tugas", task == null ? "" : task.title, 100, false);
        EditText course = field(fields, "Mata kuliah (opsional)", task == null ? "" : task.course, 80, false);
        long initial = task == null ? System.currentTimeMillis() + 3_600_000 : task.deadline;
        long[] deadline = {initial - initial % 60_000};
        add(fields, label("Tenggat", 14, MUTED, true), 12);
        TextView date = button(Reminders.formatDeadline(deadline[0]), false, () -> {});
        date.setOnClickListener(view -> pickDeadline(deadline, date));
        add(fields, date, 4);
        EditText notes = field(fields, "Catatan (opsional)", task == null ? "" : task.notes, 500, true);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(fields);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(task == null ? (showGroups ? "Tambah tugas kelompok" : "Tambah tugas") : "Edit tugas")
                .setView(scroll).setNegativeButton("Batal", null).setPositiveButton("Simpan", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = title.getText().toString().trim();
            if (name.isEmpty()) {
                title.setError("Masukkan nama tugas.");
                title.requestFocus();
                return;
            }
            boolean newDeadline = task == null || task.deadline != deadline[0];
            if (newDeadline && deadline[0] <= System.currentTimeMillis()) {
                show("Pilih tenggat yang masih akan datang.");
                return;
            }
            Task updated = new Task(task == null ? UUID.randomUUID().toString() : task.id,
                    name, course.getText().toString().trim(), notes.getText().toString().trim(),
                    deadline[0], task != null && task.done, newDeadline ? -1 : task.notifiedDeadline,
                    task != null && task.muted, task == null ? showGroups : task.group);
            if (changeTask(updated, false, newDeadline && task != null)) {
                dialog.dismiss();
                if (task == null && filter == DONE) {
                    filter = ALL;
                    renderTasks();
                }
                show(task == null ? "Tugas ditambahkan." : "Tugas diperbarui.");
            }
        }));
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    private void pickDeadline(long[] deadline, TextView button) {
        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime current = Instant.ofEpochMilli(deadline[0]).atZone(zone);
        new DatePickerDialog(this, (picker, year, month, day) -> {
            new TimePickerDialog(this, (time, hour, minute) -> {
                LocalDateTime selected = LocalDateTime.of(year, month + 1, day, hour, minute);
                deadline[0] = selected.atZone(zone).toInstant().toEpochMilli();
                button.setText(Reminders.formatDeadline(deadline[0]));
            }, current.getHour(), current.getMinute(), true).show();
        }, current.getYear(), current.getMonthValue() - 1, current.getDayOfMonth()).show();
    }

    private void confirmDelete(Task task) {
        new AlertDialog.Builder(this).setTitle("Hapus tugas?")
                .setMessage(task.title).setNegativeButton("Batal", null)
                .setPositiveButton("Hapus", (dialog, which) -> changeTask(task, true, true)).show();
    }

    private boolean changeTask(Task replacement, boolean delete, boolean clearNotification) {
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
                long notified = current.deadline == replacement.deadline ? current.notifiedDeadline : -1;
                changed.set(position, new Task(replacement.id, replacement.title, replacement.course,
                        replacement.notes, replacement.deadline, current.done, notified, current.muted, current.group));
            } else if (!delete) {
                changed.add(replacement);
            }
            if (!store.save(changed)) {
                show("Perubahan belum tersimpan. Coba lagi.");
                return false;
            }
            if (clearNotification) Reminders.clearTaskNotification(this, replacement.id);
            refreshReminders();
            renderTasks();
            return true;
        } catch (IllegalStateException error) {
            show("Data tugas tidak dapat disimpan.");
            return false;
        }
    }

    private EditText field(LinearLayout container, String name, String value, int length, boolean multiline) {
        TextView caption = label(name, 14, MUTED, true);
        EditText edit = new EditText(this);
        edit.setId(View.generateViewId());
        caption.setLabelFor(edit.getId());
        edit.setSingleLine(!multiline);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        edit.setTextSize(16);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        edit.setText(value);
        add(container, caption, 12);
        container.addView(edit, new LinearLayout.LayoutParams(-1, -2));
        return edit;
    }

    private void show(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private LinearLayout panel(int color) {
        LinearLayout view = column();
        view.setPadding(dp(15), dp(14), dp(15), dp(14));
        view.setBackground(surface(color, 16, color == SURFACE ? BORDER : color));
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

    private void add(LinearLayout container, View child, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(marginTop);
        container.addView(child, params);
    }

    private void addWeighted(LinearLayout container, View child, int marginStart) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.setMarginStart(dp(marginStart));
        container.addView(child, params);
    }

    private void addHeaderButton(LinearLayout container, TextView button) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(8));
        button.setPadding(dp(12), dp(7), dp(12), dp(7));
        container.addView(button, params);
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private TextView button(String text, boolean primary, Runnable action) {
        android.widget.Button view = new android.widget.Button(this);
        view.setText(text);
        view.setAllCaps(false);
        view.setTextSize(14);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setMinimumHeight(dp(48));
        view.setMinimumWidth(0);
        view.setPadding(dp(7), dp(7), dp(7), dp(7));
        styleButton(view, primary);
        view.setOnClickListener(ignored -> action.run());
        return view;
    }

    private void styleButton(TextView view, boolean primary) {
        view.setTextColor(primary ? INK : TEXT);
        int fill = primary ? LIME : BACKGROUND;
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x285F6B7F),
                surface(fill, 12, primary ? LIME : BORDER), null));
    }

    private GradientDrawable surface(int color, int radius, int outline) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), outline);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
