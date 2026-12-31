package id.tenggat.kuliah;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class ChecklistStep {
    static final int MAX_STEPS = 100;
    final String id;
    final String title;
    final String assignee;
    final boolean checked;

    ChecklistStep(String id, String title, String assignee, boolean checked) {
        this.id = id;
        this.title = title;
        this.assignee = assignee;
        this.checked = checked;
    }

    ChecklistStep toggle() {
        return new ChecklistStep(id, title, assignee, !checked);
    }

    static JSONArray encode(List<ChecklistStep> steps) throws JSONException {
        JSONArray array = new JSONArray();
        for (ChecklistStep step : steps) {
            array.put(new JSONObject().put("id", step.id).put("title", step.title)
                    .put("assignee", step.assignee).put("checked", step.checked));
        }
        return array;
    }

    static List<ChecklistStep> decode(JSONObject task) throws JSONException {
        List<ChecklistStep> steps = new ArrayList<>();
        if (!task.has("checklist")) return steps;
        JSONArray array = task.getJSONArray("checklist");
        if (array.length() > MAX_STEPS) throw new JSONException("Terlalu banyak langkah.");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.getJSONObject(i);
            String id = field(item, "id", 80);
            String title = field(item, "title", 200);
            String assignee = field(item, "assignee", 100);
            Object checked = item.get("checked");
            if (id.trim().isEmpty() || title.trim().isEmpty() || !ids.add(id) || !(checked instanceof Boolean)) {
                throw new JSONException("Langkah checklist tidak valid.");
            }
            steps.add(new ChecklistStep(id, title, assignee, (Boolean) checked));
        }
        return steps;
    }

    private static String field(JSONObject step, String key, int max) throws JSONException {
        Object value = step.get(key);
        if (!(value instanceof String) || ((String) value).length() > max) {
            throw new JSONException("Isi checklist tidak valid.");
        }
        return (String) value;
    }
}
