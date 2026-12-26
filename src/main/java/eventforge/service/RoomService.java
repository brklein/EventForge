package eventforge.service;

import eventforge.dao.DataAccessException;
import eventforge.dao.DatabaseManager;
import eventforge.dao.EventDao;
import eventforge.dao.RoomDao;
import eventforge.model.Event;
import eventforge.model.Role;
import eventforge.model.Room;
import java.util.List;

/** Room management (UC-3). Organizer only. Capacity changes apply to the next capacity check immediately (NFR-4). */
public class RoomService {
    private final DatabaseManager db;
    private final RoomDao roomDao;
    private final EventDao eventDao;
    private final AuthService auth;

    public RoomService(DatabaseManager db, RoomDao roomDao, EventDao eventDao, AuthService auth) {
        this.db = db;
        this.roomDao = roomDao;
        this.eventDao = eventDao;
        this.auth = auth;
    }

    /** Returns all rooms for the Room Management list (UC-3 step 2). */
    public List<Room> listRooms() {
        auth.requireRole(Role.ORGANIZER);
        return db.inTransaction(connection -> roomDao.findAll(connection));
    }

    /** Adds a room after checking the name is not blank and the capacity is positive (UC-3 steps 3–5). */
    public Room addRoom(String name, int capacity) {
        auth.requireRole(Role.ORGANIZER);
        String roomName = InputValidator.requireText("name", name);
        checkCapacity(capacity);
        return db.inTransaction(connection -> roomDao.insert(connection, new Room(roomName, capacity)));
    }

    /**
     * Changes a room's name or capacity. Throws BusinessRuleException if the new capacity is below the
     * maximum capacity of an event already assigned to the room (NFR-4(1)).
     */
    public Room updateRoom(int roomId, String name, int capacity) {
        auth.requireRole(Role.ORGANIZER);
        String roomName = InputValidator.requireText("name", name);
        checkCapacity(capacity);
        try {
            return db.inTransaction(connection -> {
                if (roomDao.findById(connection, roomId).isEmpty()) {
                    throw new BusinessRuleException("Room " + roomId + " no longer exists.");
                }
                for (Event event : eventDao.findByRoom(connection, roomId)) {
                    if (event.getMaxCapacity() > capacity) {
                        throw new BusinessRuleException("\"" + event.getName() + "\" in this room needs "
                                + event.getMaxCapacity() + " seats, so the capacity cannot go below "
                                + event.getMaxCapacity() + ".");
                    }
                }
                Room room = new Room(roomId, roomName, capacity);
                roomDao.update(connection, room);
                return room;
            });
        } catch (DataAccessException e) {
            throw BusinessRuleException.fromDatabase(e);
        }
    }

    /** Deletes a room. Throws RoomInUseException listing the assigned events if there are any (UC-3 alt 5a). */
    public void removeRoom(int roomId) {
        auth.requireRole(Role.ORGANIZER);
        db.inTransaction(connection -> {
            if (roomDao.findById(connection, roomId).isEmpty()) {
                throw new BusinessRuleException("Room " + roomId + " no longer exists.");
            }
            List<Event> assigned = eventDao.findByRoom(connection, roomId);
            if (!assigned.isEmpty()) {
                throw new RoomInUseException(assigned);
            }
            roomDao.delete(connection, roomId);
            return null;
        });
    }

    /** A room must hold at least one person (UC-3 step 4). */
    private static void checkCapacity(int capacity) {
        if (capacity <= 0) {
            throw new ValidationException("capacity", "Capacity must be greater than zero.");
        }
    }
}
