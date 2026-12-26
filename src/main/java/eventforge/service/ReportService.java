package eventforge.service;

import eventforge.dao.DatabaseManager;
import eventforge.dao.ReportDao;
import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.model.EventAttendance;
import eventforge.model.Role;
import eventforge.model.RoomUtilization;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * Administrative Dashboard reports (UC-8). Organizer only. An empty list means no data matched the filters;
 * the screen shows a "no results" message (alt 4a). Screens run these on a background JavaFX Task (Design §8).
 */
public class ReportService {
    /** Column headings for the attendee list export, in the order of attendeeRow. */
    public static final List<String> ATTENDEE_HEADER =
            List.of("Badge ID", "First Name", "Last Name", "Email", "Phone", "Badge Type", "Checked In");

    private final DatabaseManager db;
    private final ReportDao reportDao;
    private final CsvExporter csv;
    private final AuthService auth;

    public ReportService(DatabaseManager db, ReportDao reportDao, CsvExporter csv, AuthService auth) {
        this.db = db;
        this.reportDao = reportDao;
        this.csv = csv;
        this.auth = auth;
    }

    /** Attendee list for a convention, optionally one badge type (null = all). */
    public List<Attendee> attendeeList(int conventionId, BadgeType badgeType) {
        auth.requireRole(Role.ORGANIZER);
        return db.inTransaction(connection -> reportDao.attendeeList(connection, conventionId, badgeType));
    }

    /**
     * Event attendance between two dates, optionally one event (null = all). Throws ValidationException if
     * from is after to.
     */
    public List<EventAttendance> eventAttendance(LocalDate from, LocalDate to, Integer eventId) {
        auth.requireRole(Role.ORGANIZER);
        checkDates(from, to);
        return db.inTransaction(connection -> reportDao.eventAttendance(connection, from, to, eventId));
    }

    /** Room utilization between two dates. Throws ValidationException if from is after to. */
    public List<RoomUtilization> roomUtilization(LocalDate from, LocalDate to) {
        auth.requireRole(Role.ORGANIZER);
        checkDates(from, to);
        return db.inTransaction(connection -> reportDao.roomUtilization(connection, from, to));
    }

    /** Exports event attendance rows to a CSV file that opens in Excel (UC-8 step 5). */
    public void exportEventAttendance(List<EventAttendance> rows, Path file) {
        auth.requireRole(Role.ORGANIZER);
        csv.write(file, EventAttendance.csvHeader(), rows.stream().map(EventAttendance::toCsvRow).toList());
    }

    /** Exports room utilization rows to a CSV file (UC-8 step 5). */
    public void exportRoomUtilization(List<RoomUtilization> rows, Path file) {
        auth.requireRole(Role.ORGANIZER);
        csv.write(file, RoomUtilization.csvHeader(), rows.stream().map(RoomUtilization::toCsvRow).toList());
    }

    /** Exports an attendee list to a CSV file (UC-8 step 5). */
    public void exportAttendeeList(List<Attendee> rows, Path file) {
        auth.requireRole(Role.ORGANIZER);
        csv.write(file, ATTENDEE_HEADER, rows.stream().map(ReportService::attendeeRow).toList());
    }

    /** One attendee as CSV values, in ATTENDEE_HEADER order. */
    public static List<String> attendeeRow(Attendee a) {
        return List.of(String.valueOf(a.getAttendeeId()), a.getFirstName(), a.getLastName(), a.getEmail(),
                a.getPhone() == null ? "" : a.getPhone(), a.getBadgeType().name(),
                a.isCheckedIn() ? a.getCheckedInAt().toString() : "");
    }

    /** Both dates are required and must be in order (UC-8 step 3). */
    private static void checkDates(LocalDate from, LocalDate to) {
        if (from == null) {
            throw new ValidationException("from", "Choose a start date.");
        }
        if (to == null) {
            throw new ValidationException("to", "Choose an end date.");
        }
        if (from.isAfter(to)) {
            throw new ValidationException("to", "The end date (" + to + ") must be on or after the start date ("
                    + from + ").");
        }
    }
}
