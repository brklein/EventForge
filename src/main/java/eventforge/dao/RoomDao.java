package eventforge.dao;

import eventforge.model.Room;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads and writes the rooms table (UC-3). */
public class RoomDao implements Dao<Room> {
    private static final String COLUMNS = "room_id, name, capacity";

    @Override
    public Optional<Room> findById(Connection connection, int id) {
        return query(connection, "SELECT " + COLUMNS + " FROM rooms WHERE room_id = ?", id).stream().findFirst();
    }

    /** Every room, by name (UC-3 step 2). */
    @Override
    public List<Room> findAll(Connection connection) {
        return query(connection, "SELECT " + COLUMNS + " FROM rooms ORDER BY name, room_id");
    }

    @Override
    public Room insert(Connection connection, Room room) {
        String sql = "INSERT INTO rooms (name, capacity) VALUES (?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, room.getName());
            statement.setInt(2, room.getCapacity());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                room.setRoomId(keys.getInt(1));
            }
            return room;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save room " + room.getName(), e);
        }
    }

    /** Saves a new name and capacity. The rooms trigger refuses a capacity below an assigned event's. */
    @Override
    public void update(Connection connection, Room room) {
        String sql = "UPDATE rooms SET name = ?, capacity = ? WHERE room_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, room.getName());
            statement.setInt(2, room.getCapacity());
            statement.setInt(3, room.getRoomId());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update room " + room.getRoomId(), e);
        }
    }

    /** Deletes a room. The events foreign key (ON DELETE RESTRICT) refuses a room that still has events. */
    @Override
    public void delete(Connection connection, int id) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM rooms WHERE room_id = ?")) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not delete room " + id, e);
        }
    }

    /** Runs a SELECT with the given parameters and maps every row. */
    private static List<Room> query(Connection connection, String sql, Object... params) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                List<Room> rooms = new ArrayList<>();
                while (rows.next()) {
                    rooms.add(new Room(rows.getInt("room_id"), rows.getString("name"), rows.getInt("capacity")));
                }
                return rooms;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not read rooms", e);
        }
    }
}
