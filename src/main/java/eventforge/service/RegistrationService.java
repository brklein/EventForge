package eventforge.service;

import eventforge.dao.DataAccessException;
import eventforge.dao.DatabaseManager;
import eventforge.dao.EventDao;
import eventforge.dao.RegistrationDao;
import eventforge.model.Event;
import eventforge.model.EventStatus;
import eventforge.model.Registration;
import eventforge.model.RegistrationStatus;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Event registration, waitlist and cancellation for the attendee in the current self-service session
 * (UC-5, UC-5a, UC-6). Seat checks run inside BEGIN IMMEDIATE so two attendees cannot take the last seat
 * at once (NFR-4(3), Design §6.1). The capacity trigger is the backstop.
 */
public class RegistrationService {
    private final DatabaseManager db;
    private final RegistrationDao registrationDao;
    private final EventDao eventDao;
    private final SchedulingRules rules;
    private final AuthService auth;

    public RegistrationService(DatabaseManager db, RegistrationDao registrationDao, EventDao eventDao,
                               SchedulingRules rules, AuthService auth) {
        this.db = db;
        this.registrationDao = registrationDao;
        this.eventDao = eventDao;
        this.rules = rules;
        this.auth = auth;
    }

    /** Scheduled events open for registration (UC-5 step 1). */
    public List<Event> browseEvents() {
        auth.requireAttendee();
        return db.inTransaction(connection -> eventDao.findScheduled(connection));
    }

    /** Seats left: maxCapacity minus confirmed registrations. Never negative. */
    public int remainingSeats(int eventId) {
        auth.requireAttendee();
        return db.inTransaction(connection -> {
            Event event = loadEvent(connection, eventId);
            return Math.max(0, event.getMaxCapacity() - registrationDao.countConfirmed(connection, eventId));
        });
    }

    /**
     * Registers the current attendee for a scheduled event (UC-5 steps 2–5). Returns ALREADY_REGISTERED if they
     * hold any registration for it (alt 2a), FULL if no seat is left (alt 3a; nothing is saved), otherwise saves a
     * CONFIRMED registration and returns CONFIRMED. Throws BusinessRuleException if the event is not scheduled.
     */
    public RegistrationResult register(int eventId) {
        int attendeeId = auth.requireAttendee();
        try {
            return db.inImmediateTransaction(connection -> {
                Event event = loadScheduledEvent(connection, eventId);
                if (registrationDao.findByAttendeeAndEvent(connection, attendeeId, eventId).isPresent()) {
                    return RegistrationResult.ALREADY_REGISTERED;
                }
                if (!rules.hasSeat(registrationDao.countConfirmed(connection, eventId), event.getMaxCapacity())) {
                    return RegistrationResult.FULL;
                }
                registrationDao.insert(connection,
                        new Registration(attendeeId, eventId, RegistrationStatus.CONFIRMED, now()));
                return RegistrationResult.CONFIRMED;
            });
        } catch (DataAccessException e) {
            if (BusinessRuleException.isEventFull(e)) {      // the trigger caught what the check missed
                return RegistrationResult.FULL;
            }
            throw BusinessRuleException.fromDatabase(e);
        }
    }

    /**
     * Adds the current attendee to an event's waitlist after register returned FULL (UC-5a). Throws
     * BusinessRuleException if the event has a free seat (register instead) or they are already registered.
     */
    public Registration joinWaitlist(int eventId) {
        int attendeeId = auth.requireAttendee();
        return db.inImmediateTransaction(connection -> {
            Event event = loadScheduledEvent(connection, eventId);
            Optional<Registration> existing = registrationDao.findByAttendeeAndEvent(connection, attendeeId, eventId);
            if (existing.isPresent()) {
                String where = existing.get().getStatus() == RegistrationStatus.WAITLISTED ? "on the waitlist" : "registered";
                throw new BusinessRuleException("You are already " + where + " for \"" + event.getName() + "\".");
            }
            if (rules.hasSeat(registrationDao.countConfirmed(connection, eventId), event.getMaxCapacity())) {
                throw new BusinessRuleException("\"" + event.getName() + "\" still has seats. Register instead.");
            }
            return registrationDao.insert(connection,
                    new Registration(attendeeId, eventId, RegistrationStatus.WAITLISTED, now()));
        });
    }

    /**
     * Cancels the current attendee's registration for an event (UC-6 step 4). The confirmation prompt (step 3)
     * is shown by the screen before this is called. If a CONFIRMED seat was freed, promoteNextWaitlisted runs in
     * the same transaction (step 5). Throws BusinessRuleException if there is no registration to cancel.
     */
    public void cancelRegistration(int eventId) {
        int attendeeId = auth.requireAttendee();
        db.inImmediateTransaction(connection -> {
            Registration registration = registrationDao.findByAttendeeAndEvent(connection, attendeeId, eventId)
                    .orElseThrow(() -> new BusinessRuleException("You are not registered for this event."));
            registrationDao.delete(connection, registration.getRegistrationId());
            if (registration.getStatus() == RegistrationStatus.CONFIRMED) {
                promoteNextWaitlisted(connection, eventId);   // the freed seat goes to the oldest waitlist entry
            }
            return null;
        });
    }

    /**
     * Promotes the oldest waitlisted registration to CONFIRMED and sets its promotion notice (Design §6.3).
     * Called only inside cancelRegistration's transaction. Returns the promoted registration, or empty.
     */
    Optional<Registration> promoteNextWaitlisted(Connection connection, int eventId) {
        Event event = loadEvent(connection, eventId);
        if (!rules.hasSeat(registrationDao.countConfirmed(connection, eventId), event.getMaxCapacity())) {
            return Optional.empty();
        }
        Optional<Registration> next = registrationDao.findFirstWaitlisted(connection, eventId);
        if (next.isEmpty()) {
            return Optional.empty();
        }
        int id = next.get().getRegistrationId();
        registrationDao.updateStatus(connection, id, RegistrationStatus.CONFIRMED, true);
        return registrationDao.findById(connection, id);
    }

    /** The current attendee's registrations for "My Registrations" (UC-6 step 1). */
    public List<Registration> myRegistrations() {
        int attendeeId = auth.requireAttendee();
        return db.inTransaction(connection -> registrationDao.findByAttendee(connection, attendeeId));
    }

    /**
     * Returns the current attendee's registrations promoted from the waitlist since their last visit and clears
     * the notices, so the in-app message shows once (Design §6.3).
     */
    public List<Registration> takePromotionNotices() {
        int attendeeId = auth.requireAttendee();
        return db.inTransaction(connection -> {
            List<Registration> promoted = registrationDao.findByAttendee(connection, attendeeId).stream()
                    .filter(Registration::hasPromotionNotice)
                    .toList();
            for (Registration registration : promoted) {
                registrationDao.clearPromotionNotice(connection, registration.getRegistrationId());
            }
            return promoted;
        });
    }

    private Event loadEvent(Connection connection, int eventId) {
        return eventDao.findById(connection, eventId)
                .orElseThrow(() -> new BusinessRuleException("Event " + eventId + " no longer exists."));
    }

    /** Loads the event and refuses one that has no room yet (UC-5 precondition). */
    private Event loadScheduledEvent(Connection connection, int eventId) {
        Event event = loadEvent(connection, eventId);
        if (event.getStatus() != EventStatus.SCHEDULED) {
            throw new BusinessRuleException("\"" + event.getName() + "\" is not open for registration yet.");
        }
        return event;
    }

    /** Registration time, to the second, as stored in the database. */
    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
