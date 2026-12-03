package eventforge.dao;

import eventforge.model.Role;
import eventforge.model.User;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Reads and writes the users table: staff accounts that log in (NFR-5). */
public class UserDao implements Dao<User> {
    private static final String COLUMNS = "user_id, username, password_hash, salt, role";

    @Override
    public Optional<User> findById(Connection connection, int id) {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            return first(statement);
        } catch (SQLException e) {
            throw new DataAccessException("Could not load user " + id, e);
        }
    }

    @Override
    public List<User> findAll(Connection connection) {
        String sql = "SELECT " + COLUMNS + " FROM users ORDER BY username";
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            List<User> users = new ArrayList<>();
            while (rows.next()) {
                users.add(map(rows));
            }
            return users;
        } catch (SQLException e) {
            throw new DataAccessException("Could not list users", e);
        }
    }

    @Override
    public User insert(Connection connection, User user) {
        String sql = "INSERT INTO users (username, password_hash, salt, role) VALUES (?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, user.getUsername());
            statement.setString(2, user.getPasswordHash());
            statement.setString(3, user.getSalt());
            statement.setString(4, user.getRole().name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                user.setUserId(keys.getInt(1));
            }
            return user;
        } catch (SQLException e) {
            throw new DataAccessException("Could not save user " + user.getUsername(), e);
        }
    }

    @Override
    public void update(Connection connection, User user) {
        String sql = "UPDATE users SET username = ?, password_hash = ?, salt = ?, role = ? WHERE user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, user.getUsername());
            statement.setString(2, user.getPasswordHash());
            statement.setString(3, user.getSalt());
            statement.setString(4, user.getRole().name());
            statement.setInt(5, user.getUserId());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update user " + user.getUserId(), e);
        }
    }

    @Override
    public void delete(Connection connection, int id) {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            statement.setInt(1, id);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not delete user " + id, e);
        }
    }

    /** Returns the account with this username, or empty. Used by AuthService.login. */
    public Optional<User> findByUsername(Connection connection, String username) {
        String sql = "SELECT " + COLUMNS + " FROM users WHERE username = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, username);
            return first(statement);
        } catch (SQLException e) {
            throw new DataAccessException("Could not look up user " + username, e);
        }
    }

    /** Runs a query expected to return at most one user. */
    private static Optional<User> first(PreparedStatement statement) throws SQLException {
        try (ResultSet rows = statement.executeQuery()) {
            return rows.next() ? Optional.of(map(rows)) : Optional.empty();
        }
    }

    /** Builds a User from the current row. */
    private static User map(ResultSet row) throws SQLException {
        return new User(row.getInt("user_id"), row.getString("username"), row.getString("password_hash"),
                row.getString("salt"), Role.valueOf(row.getString("role")));
    }
}
