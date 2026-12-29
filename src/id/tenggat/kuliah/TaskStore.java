package id.tenggat.kuliah;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

final class TaskStore {
    private static final String TASKS_KEY = "tasks";
    private final SharedPreferences preferences;

    TaskStore(Context context) {
        preferences = context.getSharedPreferences("tenggat", Context.MODE_PRIVATE);
    }

    List<Task> read() {
        try {
            JSONArray saved = new JSONArray(preferences.getString(TASKS_KEY, "[]"));
            List<Task> tasks = new ArrayList<>(saved.length());
            for (int index = 0; index < saved.length(); index++) {
                JSONObject task = saved.getJSONObject(index);
                tasks.add(new Task(task.getString("id"), task.getString("title"),
                        task.optString("course"), task.optString("notes"), task.getLong("deadline"),
                        task.optBoolean("done"), task.optLong("notifiedDeadline", -1),
                        task.optBoolean("muted"), task.optBoolean("group")));
            }
            return tasks;
        } catch (JSONException error) {
            throw new IllegalStateException("Data tugas tidak dapat dibaca", error);
        }
    }

    boolean save(List<Task> tasks) {
        return save(tasks, preferences.edit());
    }

    boolean save(List<Task> tasks, SharedPreferences.Editor changes) {
        JSONArray saved = new JSONArray();
        try {
            for (Task task : tasks) {
                JSONObject entry = new JSONObject();
                entry.put("id", task.id);
                entry.put("title", task.title);
                entry.put("course", task.course);
                entry.put("notes", task.notes);
                entry.put("deadline", task.deadline);
                entry.put("done", task.done);
                entry.put("notifiedDeadline", task.notifiedDeadline);
                entry.put("muted", task.muted);
                entry.put("group", task.group);
                saved.put(entry);
            }
        } catch (JSONException error) {
            throw new IllegalStateException("Data tugas tidak dapat disiapkan", error);
        }
        return changes.putString(TASKS_KEY, saved.toString()).commit();
    }
}
