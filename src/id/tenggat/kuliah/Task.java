package id.tenggat.kuliah;

final class Task {
    static final long REMINDER_LEAD = 30 * 60 * 1000L;
    static final String UMBY_ID_PREFIX = "umby-calendar:";

    final String id;
    final String title;
    final String course;
    final String notes;
    final long deadline;
    final boolean done;
    final long notifiedDeadline;
    final boolean muted;
    final boolean group;

    Task(String id, String title, String course, String notes, long deadline,
            boolean done, long notifiedDeadline) {
        this(id, title, course, notes, deadline, done, notifiedDeadline, false);
    }

    Task(String id, String title, String course, String notes, long deadline,
            boolean done, long notifiedDeadline, boolean muted) {
        this(id, title, course, notes, deadline, done, notifiedDeadline, muted, false);
    }

    Task(String id, String title, String course, String notes, long deadline,
            boolean done, long notifiedDeadline, boolean muted, boolean group) {
        this.id = id;
        this.title = title;
        this.course = course;
        this.notes = notes;
        this.deadline = deadline;
        this.done = done;
        this.notifiedDeadline = notifiedDeadline;
        this.muted = muted;
        this.group = group;
    }

    Task withDone(boolean value) {
        return new Task(id, title, course, notes, deadline, value, notifiedDeadline, muted, group);
    }

    Task withMuted(boolean value) {
        return new Task(id, title, course, notes, deadline, done, notifiedDeadline, value, group);
    }

    Task withGroup(boolean value) {
        return new Task(id, title, course, notes, deadline, done, notifiedDeadline, muted, value);
    }

    Task withReminderSent() {
        return new Task(id, title, course, notes, deadline, done, deadline, muted, group);
    }

    boolean hasPendingReminder(long now) {
        return !done && !muted && deadline > now && notifiedDeadline != deadline;
    }

    boolean fromUmbyCalendar() {
        return id.startsWith(UMBY_ID_PREFIX);
    }

    long reminderTime() {
        return deadline - REMINDER_LEAD;
    }
}
