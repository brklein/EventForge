package eventforge.service;

import eventforge.dao.DataAccessException;
import eventforge.dao.DatabaseManager;
import eventforge.dao.EventDao;
import eventforge.dao.RoomDao;
import eventforge.model.Event;
import eventforge.model.EventStatus;
import eventforge.model.Role;
import eventforge.model.Room;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Event creation and room assignment (UC-2, UC-4). Creating and assigning need the Organizer role; listing is
 * open to Event Staff as view only. The rules themselves live in SchedulingRules (Design §6.2).
 */
public class EventService {
    private final DatabaseManager db;
    private final EventDao eventDao;
    private final RoomDao roomDao;
    private final SchedulingRules rules;
    private final AuthService auth;

    public EventService(DatabaseManager db, EventDao eventDao, RoomDao roomDao, SchedulingRules rules,
                        AuthService auth) {
        this.db = db;
        this.eventDao = eventDao;
        this.roomDao = roomDao;
        this.rules = rules;
        this.auth = auth;
    }

    /**
     * Creates an event with status UNASSIGNED and no room (UC-2 steps 4–5). Throws ValidationException if the
     * name is blank, the end time is not after the start time, or the capacity is not positive (alt 4a).
     * Capacity text is parsed first with InputValidator.parsePositiveInt.
     */
    public Event createEvent(int conventionId, String name, String description, LocalDate date,
                             LocalTime startTime, LocalTime endTime, int maxCapacity) {
        auth.requireRole(Role.ORGANIZER);
        Event event = validated(0, conventionId, name, description, date, startTime, endTime, maxCapacity,
                EventStatus.UNASSIGNED, null);
        return db.inTransaction(connection -> eventDao.insert(connection, event));
    }

    /**
     * Saves edits to an event after the same checks as createEvent. If the event is scheduled, its room's
     * capacity and the room's other bookings are checked again (UC-4 rules). A capacity below the event's
     * confirmed seats is refused by the database trigger and reported as a BusinessRuleException.
     */
    public Event updateEvent(int eventId, String name, String description, LocalDate date,
                             LocalTime startTime, LocalTime endTime, int maxCapacity) {
        auth.requireRole(Role.ORGANIZER);
        try {
            return db.inTransaction(connection -> {
                Event current = loadEvent(connection, eventId);
                Event edited = validated(eventId, current.getConventionId(), name, description, date, startTime,
                        endTime, maxCapacity, current.getStatus(), current.getRoomId());
                if (edited.getRoomId() != null) {
                    Room room = loadRoom(connection, edited.getRoomId());
                    rules.checkRoomCapacity(room, edited);
                    rules.checkNoOverlap(edited, eventDao.findByRoom(connection, room.getRoomId()));
                }
                eventDao.update(connection, edited);
                return edited;
            });
        } catch (DataAccessException e) {
            throw BusinessRuleException.fromDatabase(e);
        }
    }

    /**
     * Assigns an event to a room in one transaction (UC-4, Design §6.2):
     * 1. requireRole(ORGANIZER); 2. load both, reject if missing or already scheduled;
     * 3. rules.checkRoomCapacity (alt 4a); 4. rules.checkNoOverlap with the room's events (alt 5a);
     * 5. set room and status SCHEDULED, commit. The room trigger repeats steps 3–4.
     * Returns the updated event.
     */
    public Event assignRoom(int eventId, int roomId) {
        auth.requireRole(Role.ORGANIZER);
        try {
            return db.inTransaction(connection -> {
                Event event = loadEvent(connection, eventId);
                if (event.getStatus() == EventStatus.SCHEDULED) {
                    throw new BusinessRuleException("\"" + event.getName() + "\" already has a room. "
                            + "Remove its room first to move it.");
                }
                Room room = loadRoom(connection, roomId);
                rules.checkRoomCapacity(room, event);
                rules.checkNoOverlap(event, eventDao.findByRoom(connection, roomId));
                eventDao.updateAssignment(connection, eventId, roomId, EventStatus.SCHEDULED);
                return loadEvent(connection, eventId);
            });
        } catch (DataAccessException e) {
            throw BusinessRuleException.fromDatabase(e);
        }
    }

    /** Removes an event's room and sets it back to UNASSIGNED (Assign Room dialog "Remove", Design §7). */
    public Event unassignRoom(int eventId) {
        auth.requireRole(Role.ORGANIZER);
        return db.inTransaction(connection -> {
            loadEvent(connection, eventId);
            eventDao.updateAssignment(connection, eventId, null, EventStatus.UNASSIGNED);
            return loadEvent(connection, eventId);
        });
    }

    /** All events with their status, for the Event List (Organizer, or Event Staff view only). */
    public List<Event> listEvents() {
        auth.requireRole(Role.ORGANIZER, Role.EVENT_STAFF);
        return db.inTransaction(connection -> eventDao.findAll(connection));
    }

    /** Checks the form values (UC-2 step 4) and builds the event, or throws ValidationException naming the field. */
    private Event validated(int eventId, int conventionId, String name, String description, LocalDate date,
                            LocalTime startTime, LocalTime endTime, int maxCapacity, EventStatus status,
                            Integer roomId) {
        String eventName = InputValidator.requireText("name", name);
        if (date == null) {
            throw new ValidationException("date", "Enter the event's date.");
        }
        rules.checkTimeRange(startTime, endTime);
        if (maxCapacity <= 0) {
            throw new ValidationException("maxCapacity", "Max capacity must be greater than zero.");
        }
        String details = description == null || description.isBlank() ? null : description.trim();
        return new Event(eventId, conventionId, eventName, details, date, startTime, endTime, maxCapacity,
                status, roomId);
    }

    private Event loadEvent(Connection connection, int eventId) {
        return eventDao.findById(connection, eventId)
                .orElseThrow(() -> new BusinessRuleException("Event " + eventId + " no longer exists."));
    }

    private Room loadRoom(Connection connection, int roomId) {
        return roomDao.findById(connection, roomId)
                .orElseThrow(() -> new BusinessRuleException("Room " + roomId + " no longer exists."));
    }
}
