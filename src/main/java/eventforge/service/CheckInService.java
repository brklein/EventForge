package eventforge.service;

import eventforge.dao.AttendeeDao;
import eventforge.dao.DatabaseManager;
import eventforge.dao.RegistrationDao;
import eventforge.model.Attendee;
import eventforge.model.Registration;
import eventforge.model.RegistrationStatus;
import eventforge.model.Role;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Day-of check-in (UC-7). Event Staff or Organizer. Search must return within 2 seconds (NFR-1). */
public class CheckInService {
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("MMM d 'at' H:mm");

    private final DatabaseManager db;
    private final AttendeeDao attendeeDao;
    private final RegistrationDao registrationDao;
    private final AuthService auth;

    public CheckInService(DatabaseManager db, AttendeeDao attendeeDao, RegistrationDao registrationDao,
                          AuthService auth) {
        this.db = db;
        this.attendeeDao = attendeeDao;
        this.registrationDao = registrationDao;
        this.auth = auth;
    }

    /**
     * Finds attendees by name or badge ID (UC-7 step 1). Returns an empty list when nothing matches; the screen
     * then suggests checking the details or registering a new attendee (alt 1a).
     */
    public List<Attendee> searchAttendees(String query) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> attendeeDao.search(connection, query));
    }

    /**
     * Records convention-level check-in with the current time and returns the updated attendee (UC-7 step 4).
     * Throws BusinessRuleException if the attendee is already checked in.
     */
    public Attendee checkIn(int attendeeId) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> {
            Attendee attendee = attendeeDao.findById(connection, attendeeId)
                    .orElseThrow(() -> new BusinessRuleException("No attendee has badge ID " + attendeeId + "."));
            if (attendee.isCheckedIn()) {
                throw new BusinessRuleException(attendee.getFirstName() + " " + attendee.getLastName()
                        + " was already checked in on " + SHOWN.format(attendee.getCheckedInAt()) + ".");
            }
            attendeeDao.setCheckedIn(connection, attendeeId, now());
            return attendeeDao.findById(connection, attendeeId).orElseThrow();
        });
    }

    /**
     * Records check-in to one event. The attendee must hold a CONFIRMED registration for it; otherwise throws
     * BusinessRuleException (waitlisted attendees have no seat).
     */
    public Registration checkInToEvent(int attendeeId, int eventId) {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> {
            Registration registration = registrationDao.findByAttendeeAndEvent(connection, attendeeId, eventId)
                    .orElseThrow(() -> new BusinessRuleException("This attendee is not registered for that event."));
            if (registration.getStatus() != RegistrationStatus.CONFIRMED) {
                throw new BusinessRuleException("This attendee is on the waitlist and has no seat for that event.");
            }
            if (registration.getCheckedInAt() != null) {
                throw new BusinessRuleException("This attendee was already checked in to that event on "
                        + SHOWN.format(registration.getCheckedInAt()) + ".");
            }
            registrationDao.setCheckedIn(connection, registration.getRegistrationId(), now());
            return registrationDao.findById(connection, registration.getRegistrationId()).orElseThrow();
        });
    }

    /** Check-in time, to the second, as stored in the database. */
    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
