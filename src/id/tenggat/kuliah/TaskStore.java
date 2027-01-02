package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class TaskStore {
    static final String DISMISSED_UMBY_KEY = "dismissedUmbyIds";
    static final String MISSING_UMBY_KEY = "missingUmbyTasks";
    private static final String TASKS_KEY = "tasks";
    private final SharedPreferences preferences;
    private final Context context;

    TaskStore(Context context) {
        this.context = context.getApplicationContext();
        preferences = context.getSharedPreferences("tenggat", Context.MODE_PRIVATE);
    }

    List<Task> read() {
        return read(TASKS_KEY);
    }

    List<Task> readMissingUmbyTasks() {
        return read(MISSING_UMBY_KEY);
    }

    private List<Task> read(String key) {
        try {
            return decode(new JSONArray(preferences.getString(key, "[]")));
        } catch (JSONException | ClassCastException error) {
            throw new IllegalStateException("Data tugas tidak dapat dibaca", error);
        }
    }

    static List<Task> decode(JSONArray saved) throws JSONException {
        List<Task> tasks = new ArrayList<>(saved.length());
        for (int index = 0; index < saved.length(); index++) {
            JSONObject task = saved.getJSONObject(index);
            long deadline = task.getLong("deadline");
            long notifiedDeadline = task.optLong("notifiedDeadline", -1);
            long defaultLead = notifiedDeadline == deadline ? 0L : Long.MAX_VALUE;
            long notifiedLead = task.has("notifiedLead")
                    ? task.optLong("notifiedLead", defaultLead) : defaultLead;
            tasks.add(new Task(task.getString("id"), task.getString("title"),
                    task.optString("course"), task.optString("notes"), deadline,
                    task.optBoolean("done"), notifiedDeadline, notifiedLead,
                    task.optBoolean("muted"), task.optBoolean("group"), ChecklistStep.decode(task)));
        }
        return tasks;
    }

    boolean save(List<Task> tasks) {
        return save(tasks, preferences.edit());
    }

    boolean save(List<Task> tasks, Set<String> dismissedIds) {
        SharedPreferences.Editor changes = preferences.edit();
        if (dismissedIds == null || dismissedIds.isEmpty()) {
            changes.remove(DISMISSED_UMBY_KEY);
        } else {
            changes.putStringSet(DISMISSED_UMBY_KEY, new HashSet<>(dismissedIds));
        }
        return save(tasks, changes);
    }

    boolean save(List<Task> tasks, SharedPreferences.Editor changes, String... extraKeys) {
        try {
            Map<String, ?> before = preferences.getAll();
            boolean saved = changes.putString(TASKS_KEY, encode(tasks).toString()).commit();
            if (!saved) {
                // SharedPreferences can change in memory even when writing to disk
                // fails. Only restore task data and keys owned by this operation.
                SharedPreferences.Editor rollback = preferences.edit();
                restoreKey(rollback, before, TASKS_KEY);
                restoreKey(rollback, before, DISMISSED_UMBY_KEY);
                restoreKey(rollback, before, MISSING_UMBY_KEY);
                for (String key : extraKeys) restoreKey(rollback, before, key);
                rollback.apply();
                return false;
            }
            DeadlineWidget.refresh(context);
            return true;
        } catch (JSONException error) {
            throw new IllegalStateException("Data tugas tidak dapat disiapkan", error);
        }
    }

    @SuppressWarnings("unchecked")
    private static void restoreKey(SharedPreferences.Editor editor, Map<String, ?> before, String key) {
        Object value = before.get(key);
        if (value instanceof String) editor.putString(key, (String) value);
        else if (value instanceof Set) editor.putStringSet(key, (Set<String>) value);
        else if (value instanceof Long) editor.putLong(key, (Long) value);
        else if (value instanceof Boolean) editor.putBoolean(key, (Boolean) value);
        else if (value instanceof Integer) editor.putInt(key, (Integer) value);
        else if (value instanceof Float) editor.putFloat(key, (Float) value);
        else editor.remove(key);
    }

    boolean saveWithMissingUmbyTasks(List<Task> tasks, Collection<Task> missing,
            SharedPreferences.Editor changes, String... extraKeys) {
        try {
            if (missing.isEmpty()) changes.remove(MISSING_UMBY_KEY);
            else changes.putString(MISSING_UMBY_KEY, encode(missing).toString());
            return save(tasks, changes, extraKeys);
        } catch (JSONException error) {
            throw new IllegalStateException("Data tugas UMBY tidak dapat disiapkan", error);
        }
    }

    static JSONArray encode(Collection<Task> tasks) throws JSONException {
        JSONArray saved = new JSONArray();
        for (Task task : tasks) {
            JSONObject entry = new JSONObject();
            entry.put("id", task.id);
            entry.put("title", task.title);
            entry.put("course", task.course);
            entry.put("notes", task.notes);
            entry.put("deadline", task.deadline);
            entry.put("done", task.done);
            entry.put("notifiedDeadline", task.notifiedDeadline);
            entry.put("notifiedLead", task.notifiedLead);
            entry.put("muted", task.muted);
            entry.put("group", task.group);
            if (!task.checklist.isEmpty()) entry.put("checklist", ChecklistStep.encode(task.checklist));
            saved.put(entry);
        }
        return saved;
    }

    Set<String> readDismissedUmbyIds() {
        try {
            Set<String> stored = preferences.getStringSet(DISMISSED_UMBY_KEY, Collections.<String>emptySet());
            return stored == null ? new HashSet<String>() : new HashSet<>(stored);
        } catch (ClassCastException error) {
            throw new IllegalStateException("Daftar tugas yang dihapus tidak dapat dibaca", error);
        }
    }

    boolean addDismissedUmbyIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) return true;
        Set<String> dismissed = readDismissedUmbyIds();
        dismissed.addAll(ids);
        return saveDismissedUmbyIds(dismissed);
    }

    boolean removeDismissedUmbyIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) return true;
        Set<String> dismissed = readDismissedUmbyIds();
        dismissed.removeAll(ids);
        return saveDismissedUmbyIds(dismissed);
    }

    boolean saveDismissedUmbyIds(Set<String> ids) {
        SharedPreferences.Editor edit = preferences.edit();
        if (ids == null || ids.isEmpty()) edit.remove(DISMISSED_UMBY_KEY);
        else edit.putStringSet(DISMISSED_UMBY_KEY, new HashSet<>(ids));
        return edit.commit();
    }
}
