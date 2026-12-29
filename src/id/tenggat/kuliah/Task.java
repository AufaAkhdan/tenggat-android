package id.tenggat.kuliah;

final class Task {
    static final long REMINDER_LEAD = 30 * 60 * 1000L;
    static final long URGENT_WINDOW = 24 * 60 * 60 * 1000L;
    static final String UMBY_ID_PREFIX = "umby-calendar:";

    final String id;
    final String title;
    final String course;
    final String notes;
    final long deadline;
    final boolean done;
    final long notifiedDeadline;
    final long notifiedLead;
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
        this(id, title, course, notes, deadline, done, notifiedDeadline,
                notifiedDeadline == deadline ? 0L : Long.MAX_VALUE, muted, group);
    }

    Task(String id, String title, String course, String notes, long deadline,
            boolean done, long notifiedDeadline, long notifiedLead, boolean muted, boolean group) {
        this.id = id;
        this.title = title;
        this.course = course;
        this.notes = notes;
        this.deadline = deadline;
        this.done = done;
        this.notifiedDeadline = notifiedDeadline;
        this.notifiedLead = notifiedLead;
        this.muted = muted;
        this.group = group;
    }

    Task withDone(boolean value) {
        return new Task(id, title, course, notes, deadline, value,
                notifiedDeadline, notifiedLead, muted, group);
    }

    Task withMuted(boolean value) {
        return new Task(id, title, course, notes, deadline, done,
                notifiedDeadline, notifiedLead, value, group);
    }

    Task withGroup(boolean value) {
        return new Task(id, title, course, notes, deadline, done,
                notifiedDeadline, notifiedLead, muted, value);
    }

    Task withNotes(String value) {
        return new Task(id, title, course, value, deadline, done,
                notifiedDeadline, notifiedLead, muted, group);
    }

    Task withReminderSent() {
        return withReminderSent(0L);
    }

    Task withReminderSent(long lead) {
        return new Task(id, title, course, notes, deadline, done,
                deadline, lead, muted, group);
    }

    boolean hasPendingReminder(long now) {
        return !done && !muted && deadline > now && notifiedDeadline != deadline;
    }

    long effectiveNotifiedLead() {
        return notifiedDeadline == deadline ? notifiedLead : Long.MAX_VALUE;
    }

    long nextDueLead(long now, long[] leadsDesc) {
        if (done || muted || deadline <= now || leadsDesc == null) return -1L;
        long sentLead = effectiveNotifiedLead();
        long due = -1L;
        for (long lead : leadsDesc) {
            if (lead >= sentLead) continue;
            if (deadline - lead <= now && (due == -1L || lead < due)) {
                due = lead;
            }
        }
        return due;
    }

    long nextScheduledTime(long now, long[] leadsDesc) {
        if (done || muted || deadline <= now || leadsDesc == null) return Long.MAX_VALUE;
        long sentLead = effectiveNotifiedLead();
        long earliest = Long.MAX_VALUE;
        for (long lead : leadsDesc) {
            if (lead >= sentLead) continue;
            long at = deadline - lead;
            if (at > now && at < earliest) {
                earliest = at;
            }
        }
        return earliest;
    }

    boolean fromUmbyCalendar() {
        return id.startsWith(UMBY_ID_PREFIX);
    }

    long reminderTime() {
        return deadline - REMINDER_LEAD;
    }
}
