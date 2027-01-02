package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.JsonReader;
import android.util.JsonToken;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class BackupData {
    private static final int VERSION = 1;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final String[] PROFILE = {"profileName", "profileNim", "profileProgram"};
    private static final String[] THEMES = {UiTheme.MODE_LIGHT, UiTheme.MODE_DARK, UiTheme.MODE_SYSTEM};
    private static final String[] SCHEDULES = {Reminders.SCHEDULE_30M, Reminders.SCHEDULE_1H,
            Reminders.SCHEDULE_3H_30M, Reminders.SCHEDULE_24H_30M};

    final List<Task> tasks;
    private final List<Task> missingUmbyTasks;
    private final Set<String> dismissed;
    private final Map<String, String> manualNames;
    private final Map<String, String> settings;
    private final boolean dailyEnabled;
    private final int dailyMinutes;

    int manualCourseCount() {
        return manualNames.size();
    }

    private BackupData(List<Task> tasks, List<Task> missingUmbyTasks, Set<String> dismissed, Map<String, String> manualNames,
            Map<String, String> settings, boolean dailyEnabled, int dailyMinutes) {
        this.tasks = tasks;
        this.missingUmbyTasks = missingUmbyTasks;
        this.dismissed = dismissed;
        this.manualNames = manualNames;
        this.settings = settings;
        this.dailyEnabled = dailyEnabled;
        this.dailyMinutes = dailyMinutes;
    }

    static byte[] snapshot(Context context) throws JSONException, IOException {
        TaskStore store = new TaskStore(context);
        SharedPreferences preferences = UiTheme.preferences(context);
        JSONObject settings = new JSONObject();
        for (String key : PROFILE) settings.put(key, preferences.getString(key, ""));
        settings.put(UiTheme.PREF_KEY, UiTheme.getPreference(context));
        settings.put(Reminders.PREF_SCHEDULE, Reminders.getSchedule(context));
        settings.put(DailySummary.ENABLED, DailySummary.enabled(context));
        settings.put(DailySummary.MINUTES, DailySummary.minutes(context));

        List<Task> records = store.read();
        List<Task> missing = store.readMissingUmbyTasks();
        Set<String> dismissed = store.readDismissedUmbyIds();
        for (Task task : records) dismissed.remove(task.id);
        for (Task task : missing) dismissed.remove(task.id);
        JSONObject file = new JSONObject()
                .put("formatVersion", VERSION)
                .put("tasks", encodeForBackup(records))
                .put("dismissedUmbyIds", new JSONArray(dismissed))
                .put("manualCourseNames", new JSONObject(manualNames(context)))
                .put("settings", settings);
        if (!missing.isEmpty()) file.put(TaskStore.MISSING_UMBY_KEY, encodeForBackup(missing));
        byte[] bytes = file.toString(2).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) throw new IOException("Cadangan terlalu besar.");
        return bytes;
    }

    private static JSONArray encodeForBackup(List<Task> records) throws JSONException {
        JSONArray data = TaskStore.encode(records);
        for (int i = 0; i < data.length(); i++) {
            JSONObject task = data.getJSONObject(i);
            task.remove("notifiedDeadline");
            task.remove("notifiedLead");
        }
        return data;
    }

    static void write(Context context, Uri uri, byte[] data) throws IOException {
        try (OutputStream output = context.getContentResolver().openOutputStream(uri, "wt")) {
            if (output == null) throw new IOException("File tidak dapat dibuka.");
            output.write(data);
        }
    }

    static BackupData read(Context context, Uri uri) throws IOException, JSONException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream input = context.getContentResolver().openInputStream(uri)) {
            if (input == null) throw new IOException("File tidak dapat dibuka.");
            byte[] buffer = new byte[8192];
            int size;
            while ((size = input.read(buffer)) != -1) {
                if (data.size() + size > MAX_BYTES) throw new IOException("Cadangan terlalu besar.");
                data.write(buffer, 0, size);
            }
        }
        return parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data.toByteArray())).toString());
    }

    static BackupData parse(String json) throws IOException, JSONException {
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            if (reader.peek() != JsonToken.BEGIN_OBJECT) throw invalid();
            validateJson(reader, 0);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw invalid();
        }
        JSONObject file = new JSONObject(json);
        if (integer(file.get("formatVersion")) != VERSION) {
            throw new UnsupportedVersion();
        }
        Set<String> ids = new HashSet<>();
        List<Task> tasks = decodeBackupTasks(file.getJSONArray("tasks"), ids, false);
        List<Task> missing = file.has(TaskStore.MISSING_UMBY_KEY)
                ? decodeBackupTasks(file.getJSONArray(TaskStore.MISSING_UMBY_KEY), ids, true)
                : Collections.emptyList();
        Set<String> dismissed = new HashSet<>();
        JSONArray removed = file.getJSONArray("dismissedUmbyIds");
        for (int i = 0; i < removed.length(); i++) {
            String id = nonEmpty(removed.get(i), 1024);
            if (!id.startsWith(Task.UMBY_ID_PREFIX) || id.equals(Task.UMBY_ID_PREFIX)
                    || ids.contains(id) || !dismissed.add(id)) throw invalid();
        }

        JSONObject names = file.getJSONObject("manualCourseNames");
        Map<String, String> manualNames = new LinkedHashMap<>();
        for (Iterator<String> keys = names.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!isManualKey(key) || key.length() > 100_010) throw invalid();
            manualNames.put(key, nonEmpty(names.get(key), CourseNames.MAX_NAME_LENGTH));
        }

        JSONObject options = file.getJSONObject("settings");
        Map<String, String> settings = new LinkedHashMap<>();
        settings.put("profileName", string(options.get("profileName"), 80));
        settings.put("profileNim", string(options.get("profileNim"), 24));
        settings.put("profileProgram", string(options.get("profileProgram"), 100));
        settings.put(UiTheme.PREF_KEY, choice(options.get(UiTheme.PREF_KEY), THEMES));
        settings.put(Reminders.PREF_SCHEDULE, choice(options.get(Reminders.PREF_SCHEDULE), SCHEDULES));
        Object enabled = options.has(DailySummary.ENABLED) ? options.get(DailySummary.ENABLED) : false;
        if (!(enabled instanceof Boolean)) throw invalid();
        long minutes = options.has(DailySummary.MINUTES)
                ? integer(options.get(DailySummary.MINUTES)) : DailySummary.DEFAULT_MINUTES;
        if (minutes < 0 || minutes >= 1440) throw invalid();
        return new BackupData(tasks, missing, dismissed, manualNames, settings, (Boolean) enabled, (int) minutes);
    }

    private static List<Task> decodeBackupTasks(JSONArray data, Set<String> ids, boolean umbyOnly)
            throws IOException, JSONException {
        for (int i = 0; i < data.length(); i++) {
            JSONObject task = data.getJSONObject(i);
            String id = nonEmpty(task.get("id"), 1024);
            boolean umby = id.startsWith(Task.UMBY_ID_PREFIX);
            if (!ids.add(id) || (umbyOnly && !umby) || id.equals(Task.UMBY_ID_PREFIX)) throw invalid();
            nonEmpty(task.get("title"), umby ? 100_000 : 100);
            string(task.get("course"), umby ? 100_000 : 80);
            string(task.get("notes"), 500);
            long deadline = integer(task.get("deadline"));
            if (deadline < -62_135_596_800_000L || deadline > 253_402_300_799_999L) throw invalid();
            for (String key : new String[]{"done", "muted", "group"}) {
                if (!(task.get(key) instanceof Boolean)) throw invalid();
            }
            task.remove("notifiedDeadline");
            task.remove("notifiedLead");
        }
        return TaskStore.decode(data);
    }

    boolean restore(Context context, boolean replace) {
        TaskStore store = new TaskStore(context);
        SharedPreferences.Editor changes = UiTheme.preferences(context).edit();
        Set<String> removed = new HashSet<>(dismissed);
        Map<String, Task> merged = new LinkedHashMap<>();
        Map<String, Task> missing = new LinkedHashMap<>();
        if (!replace) {
            for (Task task : store.read()) merged.put(task.id, task);
            for (Task task : store.readMissingUmbyTasks()) missing.put(task.id, task);
            removed.addAll(store.readDismissedUmbyIds());
            removed.removeAll(merged.keySet());
            removed.removeAll(missing.keySet());
        }
        for (Task task : tasks) {
            if (!removed.contains(task.id) && !missing.containsKey(task.id)) merged.putIfAbsent(task.id, task);
        }
        for (Task task : missingUmbyTasks) {
            if (!removed.contains(task.id) && !merged.containsKey(task.id)) missing.putIfAbsent(task.id, task);
        }
        changes.putStringSet(TaskStore.DISMISSED_UMBY_KEY, removed);
        if (replace) {
            changes.putBoolean(DailySummary.ENABLED, dailyEnabled).putInt(DailySummary.MINUTES, dailyMinutes);
            for (Map.Entry<String, String> setting : settings.entrySet()) {
                changes.putString(setting.getKey(), setting.getValue());
            }
        }

        Map<String, String> before = manualNames(context);
        Map<String, String> names = new LinkedHashMap<>(manualNames);
        if (!replace) names.putAll(before);
        if (!saveNames(context, before, names)) {
            saveNames(context, names, before);
            return false;
        }
        List<String> affected = new ArrayList<>();
        if (replace) {
            affected.addAll(settings.keySet());
            affected.add(DailySummary.ENABLED);
            affected.add(DailySummary.MINUTES);
        }
        if (store.saveWithMissingUmbyTasks(new ArrayList<>(merged.values()), missing.values(), changes,
                affected.toArray(new String[0]))) return true;
        saveNames(context, names, before);
        return false;
    }

    private static Map<String, String> manualNames(Context context) {
        Map<String, String> names = new LinkedHashMap<>();
        for (Map.Entry<String, ?> entry : CourseNames.preferences(context).getAll().entrySet()) {
            if (isManualKey(entry.getKey()) && entry.getValue() instanceof String) {
                names.put(entry.getKey(), (String) entry.getValue());
            }
        }
        return names;
    }

    private static boolean saveNames(Context context, Map<String, String> before, Map<String, String> after) {
        SharedPreferences.Editor editor = CourseNames.preferences(context).edit();
        for (String key : before.keySet()) if (!after.containsKey(key)) editor.remove(key);
        for (Map.Entry<String, String> item : after.entrySet()) editor.putString(item.getKey(), item.getValue());
        return editor.commit();
    }

    private static boolean isManualKey(String key) {
        return (key.startsWith("course:") && key.length() > 7)
                || (key.startsWith("event:") && key.length() > 6);
    }

    private static String string(Object value, int limit) throws IOException {
        if (!(value instanceof String) || ((String) value).length() > limit) throw invalid();
        return (String) value;
    }

    private static String nonEmpty(Object value, int limit) throws IOException {
        String result = string(value, limit);
        if (result.trim().isEmpty()) throw invalid();
        return result;
    }

    private static long integer(Object value) throws IOException {
        if (!(value instanceof Integer || value instanceof Long)) throw invalid();
        return ((Number) value).longValue();
    }

    private static String choice(Object value, String[] choices) throws IOException {
        for (String choice : choices) if (choice.equals(value)) return choice;
        throw invalid();
    }

    private static IOException invalid() {
        return new IOException("Isi cadangan tidak valid.");
    }

    private static void validateJson(JsonReader reader, int depth) throws IOException {
        if (depth > 12) throw invalid();
        switch (reader.peek()) {
            case BEGIN_OBJECT:
                Set<String> keys = new HashSet<>();
                reader.beginObject();
                while (reader.hasNext()) {
                    if (!keys.add(reader.nextName())) throw invalid();
                    validateJson(reader, depth + 1);
                }
                reader.endObject();
                break;
            case BEGIN_ARRAY:
                reader.beginArray();
                while (reader.hasNext()) validateJson(reader, depth + 1);
                reader.endArray();
                break;
            case STRING:
            case NUMBER:
            case BOOLEAN:
            case NULL:
                reader.skipValue();
                break;
            default:
                throw invalid();
        }
    }

    static final class UnsupportedVersion extends IOException {}
}
