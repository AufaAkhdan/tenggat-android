package id.tenggat.kuliah;

import java.io.IOException;
import java.net.URI;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class MoodleCalendar {
    private static final Pattern EXPORT_TOKEN = Pattern.compile("(?:^|&)authtoken=[A-Za-z0-9]+(?:&|$)");
    private static final ZoneId CAMPUS_ZONE = ZoneId.of("Asia/Jakarta");
    private static final DateTimeFormatter ICAL_TIME = DateTimeFormatter
            .ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private MoodleCalendar() {}

    static URI validateLink(String entered) {
        String value = entered.trim();
        if (value.regionMatches(true, 0, "webcal://", 0, 9)) value = "https://" + value.substring(9);
        URI uri = URI.create(value);
        String query = uri.getRawQuery();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !UmbyCourseCatalog.HOST.equalsIgnoreCase(uri.getHost())
                || !"/calendar/export_execute.php".equals(uri.getRawPath())
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getRawUserInfo() != null
                || uri.getRawFragment() != null || query == null
                || !EXPORT_TOKEN.matcher(query).find()) {
            throw new IllegalArgumentException("Gunakan tautan dari Get Calendar URL di e-learning UMBY.");
        }
        return uri;
    }

    static Map<String, Task> parse(String text) throws IOException {
        String unfolded = text.replaceFirst("^\\uFEFF", "").replaceAll("\\r?\\n[ \\t]", "");
        Deque<String> components = new ArrayDeque<>();
        Map<String, Task> deadlines = new LinkedHashMap<>();
        Map<String, String> event = null;
        boolean complete = false;

        for (String line : unfolded.split("\\r?\\n")) {
            if (line.isEmpty()) continue;
            int colon = line.indexOf(':');
            if (colon < 1 || complete) throw new IOException("Format kalender tidak valid.");
            String key = line.substring(0, colon);
            String value = line.substring(colon + 1);
            if ("BEGIN".equalsIgnoreCase(key)) {
                String component = value.toUpperCase(Locale.ROOT);
                if (components.isEmpty() && !"VCALENDAR".equals(component)) {
                    throw new IOException("Tautan tidak berisi kalender Moodle.");
                }
                components.push(component);
                if (components.size() == 2 && "VEVENT".equals(component)) event = new LinkedHashMap<>();
            } else if ("END".equalsIgnoreCase(key)) {
                if (components.isEmpty() || !value.equalsIgnoreCase(components.peek())) {
                    throw new IOException("Kalender tidak lengkap.");
                }
                if (components.size() == 2 && event != null) {
                    Task task = toTask(event);
                    if (task != null) deadlines.put(task.id, task);
                    event = null;
                }
                components.pop();
                complete = components.isEmpty();
            } else if (event != null && components.size() == 2) {
                int param = key.indexOf(';');
                String name = (param < 0 ? key : key.substring(0, param)).toUpperCase(Locale.ROOT);
                // Only date properties need their parameters (e.g. TZID).
                event.put("DTSTART".equals(name) || "DTEND".equals(name) ? key : name, value);
            }
        }

        if (!complete) throw new IOException("Kalender tidak lengkap.");
        return deadlines;
    }

    static List<Task> merge(List<Task> existing, Map<String, Task> calendar, long now) {
        return merge(existing, calendar, now, Collections.<String>emptySet());
    }

    static List<Task> merge(List<Task> existing, Map<String, Task> calendar, long now,
            Set<String> dismissedIds) {
        return merge(existing, calendar, now, dismissedIds, new LinkedHashMap<>());
    }

    static List<Task> merge(List<Task> existing, Map<String, Task> calendar, long now,
            Set<String> dismissedIds, Map<String, Task> missing) {
        Map<String, Task> remaining = new LinkedHashMap<>(calendar);
        List<Task> result = new ArrayList<>();
        for (Task previous : existing) {
            if (!previous.fromUmbyCalendar()) {
                result.add(previous);
                continue;
            }
            missing.remove(previous.id);
            Task latest = remaining.remove(previous.id);
            if (latest != null) {
                result.add(withLocalData(latest, previous));
            } else if (previous.deadline <= now) {
                result.add(previous);
            } else if (previous.done || previous.muted || previous.group || !previous.notes.isEmpty()
                    || !previous.checklist.isEmpty() || previous.notifiedDeadline == previous.deadline) {
                missing.put(previous.id, previous);
            }
        }
        for (Iterator<Task> iterator = missing.values().iterator(); iterator.hasNext();) {
            Task previous = iterator.next();
            if (dismissedIds != null && dismissedIds.contains(previous.id)) {
                iterator.remove();
                continue;
            }
            Task latest = remaining.remove(previous.id);
            if (latest != null) {
                result.add(withLocalData(latest, previous));
                iterator.remove();
            }
        }
        for (Task added : remaining.values()) {
            if (dismissedIds != null && dismissedIds.contains(added.id)) continue;
            if (added.deadline > now) result.add(added);
        }
        return result;
    }

    private static Task withLocalData(Task latest, Task previous) {
        boolean sameDeadline = latest.deadline == previous.deadline;
        return new Task(previous.id, latest.title, latest.course, previous.notes,
                latest.deadline, previous.done, sameDeadline ? previous.notifiedDeadline : -1,
                sameDeadline ? previous.notifiedLead : Long.MAX_VALUE,
                previous.muted, previous.group, previous.checklist);
    }

    private static Task toTask(Map<String, String> event) throws IOException {
        if ("CANCELLED".equalsIgnoreCase(event.get("STATUS"))) return null;
        long start = eventTime(event, "DTSTART", true);
        if (start == -1) return null;
        long end = eventTime(event, "DTEND", false);
        // Moodle exports module due dates with start and end at the same instant.
        if ((end != -1 && end != start) || event.containsKey("DURATION")) return null;

        String uid = event.getOrDefault("UID", "").trim();
        String title = plainText(event.getOrDefault("SUMMARY", ""));
        if (uid.isEmpty() || uid.length() > 512 || title.isEmpty()) {
            throw new IOException("Data waktu tenggat dari Moodle tidak lengkap.");
        }
        String course = plainText(event.getOrDefault("CATEGORIES", ""));
        return new Task(Task.UMBY_ID_PREFIX + uid, title, course, "", start, false, -1);
    }

    private static long eventTime(Map<String, String> event, String name, boolean required) throws IOException {
        for (Map.Entry<String, String> property : event.entrySet()) {
            String[] parts = property.getKey().split(";");
            if (!name.equalsIgnoreCase(parts[0])) continue;
            String value = property.getValue();
            try {
                if (value.length() == 8) {
                    LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
                    return -1;
                }
                boolean utc = value.endsWith("Z");
                ZoneId zone = CAMPUS_ZONE;
                if (utc) {
                    return LocalDateTime.parse(value.substring(0, value.length() - 1), ICAL_TIME)
                            .toInstant(ZoneOffset.UTC).toEpochMilli();
                }
                for (int i = 1; i < parts.length; i++) {
                    if (parts[i].regionMatches(true, 0, "TZID=", 0, 5)) {
                        zone = ZoneId.of(parts[i].substring(5).replace("\"", ""));
                    }
                }
                return LocalDateTime.parse(value, ICAL_TIME).atZone(zone).toInstant().toEpochMilli();
            } catch (DateTimeException error) {
                throw new IOException("Waktu tenggat dari Moodle tidak dapat dibaca.");
            }
        }
        if (required) throw new IOException("Data waktu tenggat dari Moodle tidak lengkap.");
        return -1;
    }

    private static String plainText(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '\\' && i + 1 < value.length()) {
                char next = value.charAt(i + 1);
                if (next == 'N' || next == 'n' || next == '\\' || next == ',' || next == ';') {
                    i++;
                    current = next == 'N' || next == 'n' ? ' ' : next;
                }
            }
            result.append(current);
        }
        return result.toString().replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#039;", "'").replaceAll("\\s+", " ").trim();
    }
}
