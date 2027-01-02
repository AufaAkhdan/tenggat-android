package id.tenggat.kuliah;

import android.content.pm.Signature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class RegressionSmoke {
    private static final ZonedDateTime MORNING = ZonedDateTime.parse("2026-12-29T07:00:00+07:00[Asia/Jakarta]");
    private static final long NOW = MORNING.toInstant().toEpochMilli();
    private static int checks;

    public static void main(String[] args) throws Exception {
        calendar();
        reminders();
        backup();
        updates();
        System.out.println(checks + " regression checks passed.");
    }

    private static void calendar() throws Exception {
        String ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nuid:id\r\nsummary;LANGUAGE=id:Ujian\r\n"
                + "categories;LANGUAGE=id:Basis Data\r\ndtstart;TZID=\"Asia/Jakarta\":20261229T080000\r\n"
                + "DTEND:20261229T010000Z\r\nEND:VEVENT\r\nEND:VCALENDAR";
        Map<String, Task> parsed = MoodleCalendar.parse(ics);
        Task task = parsed.get("umby-calendar:id");
        expect(task != null && task.deadline == NOW + 3_600_000, "Jakarta deadline");
        expect(task.course.equals("Basis Data") && task.title.equals("Ujian"), "localized properties");
        expect(MoodleCalendar.parse(ics.replace("uid:id", "uid:id\r\nstatus:cancelled")).isEmpty(), "cancelled");
        expect(MoodleCalendar.parse(ics.replace("20261229T080000", "20261229")).isEmpty(), "all-day event");
        reject(() -> MoodleCalendar.parse(ics.replace("20261229T080000", "20260230")), "invalid date");
        reject(() -> MoodleCalendar.parse(ics.replace("END:VCALENDAR", "")), "partial calendar");
        Task annotated = task.withNotes("Draf").withGroup(true).withMuted(true).withChecklist(
                Collections.singletonList(new ChecklistStep("step", "Uji", "Ayu", true)));
        Map<String, Task> archive = new LinkedHashMap<>();
        List<Task> empty = MoodleCalendar.merge(Collections.singletonList(annotated),
                Collections.emptyMap(), NOW, Collections.emptySet(), archive);
        expect(empty.isEmpty() && archive.containsKey(task.id), "temporarily missing");
        Task back = MoodleCalendar.merge(empty, parsed, NOW, Collections.emptySet(), archive).get(0);
        expect(archive.isEmpty() && back.group && back.muted && !back.done && back.notes.equals("Draf")
                && back.checklistProgress().equals("1/1"), "local edits recover on reappearance");
        expect(MoodleCalendar.merge(empty, parsed, NOW, Collections.singleton(task.id)).isEmpty(), "dismissal");
    }

    private static Task task(String name, long offset) {
        return new Task(name, name, "", "", NOW + offset, false, -1);
    }

    private static void reminders() {
        Task late = task("late", -60_000);
        Task future = task("future", 86_400_000);
        Task soon = task("soon", 1_800_000);
        Task old = task("old", -86_400_000);
        List<Task> ordered = Arrays.asList(old, future, late, soon);
        ordered.sort(DeadlineWidget.deadlineOrder(NOW));
        expect(ordered.equals(Arrays.asList(soon, future, late, old)), "future deadlines first");
        String summary = DailySummary.summarize(ordered, MORNING);
        expect(summary.startsWith("1 tugas hari ini · 2 tugas dalam 7 hari") && summary.endsWith("soon"),
                "no expired tasks in today's count");
        expect(DailySummary.summarize(Arrays.asList(late, task("now", 0), task("week", 604_800_000),
                future.withDone(true)), MORNING) == null, "empty week");
        long[] leads = Reminders.leadsFor(Reminders.SCHEDULE_24H_30M);
        expect(future.nextDueLead(NOW, leads) == 86_400_000, "first reminder");
        expect(future.withReminderSent(86_400_000).nextScheduledTime(NOW, leads)
                == future.deadline - 1_800_000, "second reminder");
        expect(Reminders.dueLead(late, NOW, late.deadline - 1_800_000, leads) == 1_800_000, "delayed alarm");
        expect(Reminders.dueLead(late.withMuted(true), NOW, late.deadline - 1_800_000, leads) < 0, "muted");
        expect(Reminders.dueLead(late.withReminderSent(1_800_000), NOW, NOW - 2_000_000, leads) < 0,
                "avoid repeated alarm");
    }

    private static void backup() throws Exception {
        JSONObject options = new JSONObject().put("themeMode", "dark").put("reminderSchedule", "30m")
                .put("profileName", "Nama").put("profileNim", "01").put("profileProgram", "SI");
        JSONObject data = new JSONObject().put("formatVersion", 1).put("settings", options)
                .put("tasks", TaskStore.encode(Collections.singletonList(task("A", 1_000))))
                .put("manualCourseNames", new JSONObject()).put("dismissedUmbyIds", new JSONArray());
        String json = data.toString();
        expect(BackupData.parse(json).tasks.size() == 1, "backward compatible backup");
        reject(() -> BackupData.parse(json.replace("Nama", repeat(81))), "profile too long");
        reject(() -> BackupData.parse(json.replace("\"01\"", "\"" + repeat(25) + "\"")), "NIM too long");
        reject(() -> BackupData.parse(json + "{}"), "trailing data");
        reject(() -> BackupData.parse(data.put("formatVersion", 9).toString()), "unknown backup");
        data.put("formatVersion", 1);
        JSONObject record = data.getJSONArray("tasks").getJSONObject(0);
        reject(() -> BackupData.parse(dataWith(record, "notes", repeat(501), data)), "oversize notes");
        record.put("notes", "");
        reject(() -> BackupData.parse(dataWith(record, "title", repeat(101), data)), "oversize manual title");
        record.put("id", "umby-calendar:1");
        expect(BackupData.parse(data.toString()).tasks.get(0).title.length() == 101, "long imported title");
        reject(() -> BackupData.parse(dataWith(record, "id", "umby-calendar:", data)), "empty calendar ID");
    }

    private static String dataWith(JSONObject record, String key, String value, JSONObject data) throws Exception {
        record.put(key, value);
        return data.toString();
    }

    private static String repeat(int length) {
        return String.join("", Collections.nCopies(length, "a"));
    }

    private static void updates() throws Exception {
        String root = "https://github.com/AufaAkhdan/tenggat-android/releases/";
        JSONObject asset = new JSONObject().put("name", "DueKu-v1.10.apk").put("size", 3)
                .put("browser_download_url", root + "download/v1.10/DueKu-v1.10.apk").put("state", "uploaded")
                .put("digest", "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        JSONObject release = new JSONObject().put("tag_name", "v1.10").put("html_url", root + "tag/v1.10")
                .put("assets", new JSONArray().put(asset));
        UpdateCheck.Asset apk = UpdateCheck.parse(release).apk;
        expect(apk != null && UpdateCheck.compareVersions("v1.10", "1.9") > 0, "numeric versions and asset");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        UpdateApk.copyAndVerify(new ByteArrayInputStream(new byte[]{97, 98, 99}), out, apk, Long.MAX_VALUE);
        expect(out.size() == 3, "download digest");
        reject(() -> UpdateApk.copyAndVerify(new ByteArrayInputStream(new byte[]{97, 98, 0}), null,
                apk, Long.MAX_VALUE), "same-length corrupted cached APK");
        reject(() -> UpdateApk.copyAndVerify(new ByteArrayInputStream(new byte[]{97}), null,
                apk, Long.MAX_VALUE), "truncated file");
        reject(() -> UpdateApk.redirect(apk.url, "https://example.com/a.apk"), "foreign redirect");
        reject(() -> UpdateApk.redirect(apk.url, "http://release-assets.githubusercontent.com/a"), "HTTP redirect");
        expect(UpdateApk.redirect(apk.url, "https://release-assets.githubusercontent.com/a?x=1")
                .getPath().equals("/a"), "valid GitHub redirect");
        asset.remove("digest");
        expect(UpdateCheck.parse(release).apk == null, "missing digest");
        Signature[] installed = {new Signature(new byte[]{1})};
        expect(UpdateApk.sameSignatures(installed, new Signature[]{new Signature(new byte[]{1})}), "same signer");
        expect(!UpdateApk.sameSignatures(installed, new Signature[]{new Signature(new byte[]{2})}), "wrong signer");
    }

    private interface Operation { void run() throws Exception; }

    private static void reject(Operation operation, String description) throws Exception {
        try {
            operation.run();
            throw new AssertionError(description);
        } catch (IOException | org.json.JSONException expected) {
            checks++;
        }
    }

    private static void expect(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        checks++;
    }
}
