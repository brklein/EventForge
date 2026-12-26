package eventforge.dao;

import eventforge.model.Event;
import eventforge.model.EventStatus;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads and writes the events table (UC-2, UC-4). Overlap queries use the room/date index (NFR-1). */
public class EventDao implements Dao<Event> {
    private static final String COLUMNS = "event_id, convention_id, name, description, event_date, start_time, "
            + "end_time, max_capacity, status, room_id";
    private static final String ORDER = " ORDER BY event_date, start_time, event_id";
    /** Times are stored as HH:MM (schema.sql), so they compare correctly as text. */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public Optional<Event> findById(Connection connection, int id) {
        return query(connection, "SELECT " + COLUMNS + " FROM events WHERE event_id = ?", id).stream().findFirst();
    }

    /** Every event, by date and start time. */
    @Override
    public List<Event> findAll(Connection connection) {
        return query(connection, "SELECT " + COLUMNS + " FROM events" + ORDER);
    }

    @Override
    public Event insert(Connection connection, Event event) {
        String sql = "INSERT INTO events (convention_id, name, description, event_date, start_time, end_time, "
                + "max_capacity, status, room_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindFields(statement, event);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                event.setEventId(keys.getInt(1));
            }
            return event;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save event " + event.getName(), e);
        }
    }

    /** Saves every field. The events triggers recheck room capacity, overlap and confirmed seats. */
    @Override
    public void update(Connection connection, Event event) {
        String sql = "UPDATE events SET convention_id = ?, name = ?, description = ?, event_date = ?, start_time = ?, "
                + "end_time = ?, max_capacity = ?, status = ?, room_id = ? WHERE event_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindFields(statement, event);
            statement.setInt(10, event.getEventId());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update event " + event.getEventId(), e);
        }
    }

    @Override
    public void delete(Connection connection, int id) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM events WHERE event_id = ?")) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not delete event " + id, e);
        }
    }

    /** Returns the events assigned to a room, ordered by date and start time (UC-3 alt 5a). */
    public List<Event> findByRoom(Connection connection, int roomId) {
        return query(connection, "SELECT " + COLUMNS + " FROM events WHERE room_id = ?" + ORDER, roomId);
    }

    /** Returns every SCHEDULED event, ordered by date and start time, for the Event Browser (UC-5 step 1). */
    public List<Event> findScheduled(Connection connection) {
        return query(connection, "SELECT " + COLUMNS + " FROM events WHERE status = ?" + ORDER,
                EventStatus.SCHEDULED.name());
    }

    /**
     * Returns the first event in the room on that date whose time overlaps start–end, ignoring excludeEventId
     * (UC-4 step 5). Overlap means start &lt; other end AND end &gt; other start, so back-to-back events do not overlap.
     */
    public Optional<Event> findOverlapping(Connection connection, int roomId, LocalDate date,
                                           LocalTime start, LocalTime end, int excludeEventId) {
        String sql = "SELECT " + COLUMNS + " FROM events WHERE room_id = ? AND event_date = ? AND event_id <> ? "
                + "AND ? < end_time AND ? > start_time" + ORDER + " LIMIT 1";
        return query(connection, sql, roomId, date.toString(), excludeEventId, TIME.format(start), TIME.format(end))
                .stream().findFirst();
    }

    /** Sets an event's room and status together (UC-4 step 6). roomId is null when unassigning. */
    public void updateAssignment(Connection connection, int eventId, Integer roomId, EventStatus status) {
        String sql = "UPDATE events SET room_id = ?, status = ? WHERE event_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (roomId == null) {
                statement.setNull(1, Types.INTEGER);
            } else {
                statement.setInt(1, roomId);
            }
            statement.setString(2, status.name());
            statement.setInt(3, eventId);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not change the room of event " + eventId, e);
        }
    }

    /** Sets parameters 1–9 in table column order, shared by insert and update. */
    private static void bindFields(PreparedStatement statement, Event event) throws SQLException {
        statement.setInt(1, event.getConventionId());
        statement.setString(2, event.getName());
        statement.setString(3, event.getDescription());
        statement.setString(4, event.getDate().toString());              // YYYY-MM-DD
        statement.setString(5, TIME.format(event.getStartTime()));
        statement.setString(6, TIME.format(event.getEndTime()));
        statement.setInt(7, event.getMaxCapacity());
        statement.setString(8, event.getStatus().name());
        if (event.getRoomId() == null) {
            statement.setNull(9, Types.INTEGER);
        } else {
            statement.setInt(9, event.getRoomId());
        }
    }

    /** Runs a SELECT with the given parameters and maps every row. */
    private static List<Event> query(Connection connection, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Event> events = new ArrayList<>();
                while (rows.next()) {
                    events.add(map(rows));
                }
                return events;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not read events", e);
        }
    }

    /** Builds an Event from the current row. A NULL room_id becomes a null roomId. */
    private static Event map(ResultSet row) throws SQLException {
        int roomId = row.getInt("room_id");
        Integer room = row.wasNull() ? null : roomId;
        return new Event(row.getInt("event_id"), row.getInt("convention_id"), row.getString("name"),
                row.getString("description"), LocalDate.parse(row.getString("event_date")),
                LocalTime.parse(row.getString("start_time")), LocalTime.parse(row.getString("end_time")),
                row.getInt("max_capacity"), EventStatus.valueOf(row.getString("status")), room);
    }
}
