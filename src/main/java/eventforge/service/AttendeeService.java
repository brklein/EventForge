package eventforge.service;

import eventforge.dao.AttendeeDao;
import eventforge.dao.DatabaseManager;
import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.model.Role;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Attendee registration, search and editing (UC-1). Registration is open to Organizers, Event Staff and the
 * self-registration screen; search and edit need a staff login. Validates and saves within 2 seconds (NFR-1).
 */
public class AttendeeService {
    private final DatabaseManager db;
    private final AttendeeDao attendeeDao;
    private final AuthService auth;

    public AttendeeService(DatabaseManager db, AttendeeDao attendeeDao, AuthService auth) {
        this.db = db;
        this.attendeeDao = attendeeDao;
        this.auth = auth;
    }

    /**
     * Creates an attendee record and returns it with its new attendee ID (UC-1 steps 4–6).
     * Validates name, email and badge type first (alt 3a: ValidationException naming the field). If a record with
     * the same name or email exists and allowDuplicate is false, throws DuplicateAttendeeException (alt 5a);
     * the screen then asks the user and calls again with allowDuplicate true to proceed. Phone is optional.
     */
    public Attendee registerAttendee(int conventionId, String firstName, String lastName, String email,
                                     String phone, BadgeType badgeType, boolean allowDuplicate) {
        Attendee attendee = validated(0, conventionId, firstName, lastName, email, phone, badgeType, null);
        return db.inTransaction(connection -> {
            if (!allowDuplicate) {
                List<Attendee> matches = attendeeDao.findPossibleDuplicates(connection, attendee.getFirstName(),
                        attendee.getLastName(), attendee.getEmail());
                if (!matches.isEmpty()) {
                    throw new DuplicateAttendeeException(matches);
                }
            }
            return attendeeDao.insert(connection, attendee);
        });
    }

    /** Searches by name or badge ID (Organizer or Event Staff). */
    public List<Attendee> search(String query) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> attendeeDao.search(connection, query));
    }

    /** Returns one attendee (Organizer or Event Staff). */
    public Optional<Attendee> findById(int attendeeId) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> attendeeDao.findById(connection, attendeeId));
    }

    /**
     * Saves edits to an attendee record after the same validation as registration (Organizer or Event Staff).
     * The stored check-in time is kept, whatever the edited object holds, so editing never undoes a check-in.
     */
    public Attendee updateAttendee(Attendee attendee) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> {
            Attendee stored = attendeeDao.findById(connection, attendee.getAttendeeId())
                    .orElseThrow(() -> new BusinessRuleException(
                            "Attendee " + attendee.getAttendeeId() + " no longer exists."));
            Attendee edited = validated(stored.getAttendeeId(), stored.getConventionId(), attendee.getFirstName(),
                    attendee.getLastName(), attendee.getEmail(), attendee.getPhone(), attendee.getBadgeType(),
                    stored.getCheckedInAt());
            attendeeDao.update(connection, edited);
            return edited;
        });
    }

    /** Checks the required fields in form order (UC-1 alt 3a) and returns a trimmed copy. */
    private static Attendee validated(int attendeeId, int conventionId, String firstName, String lastName,
                                      String email, String phone, BadgeType badgeType,
                                      LocalDateTime checkedInAt) {
        String first = InputValidator.requireText("firstName", firstName);
        String last = InputValidator.requireText("lastName", lastName);
        String mail = InputValidator.requireEmail("email", email);
        if (badgeType == null) {
            throw new ValidationException("badgeType", "Choose a badge type.");
        }
        String phoneNumber = phone == null || phone.isBlank() ? null : phone.trim();
        return new Attendee(attendeeId, conventionId, first, last, mail, phoneNumber, badgeType, checkedInAt);
    }
}
