package eventforge.service;

import eventforge.dao.AttendeeDao;
import eventforge.dao.DatabaseManager;
import eventforge.dao.UserDao;
import eventforge.model.Attendee;
import eventforge.model.Role;
import eventforge.model.User;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Logs users in and holds the current session (NFR-5, Design §8). Other services call requireRole or
 * requireAttendee before acting, so permissions are enforced in the service layer, not only by hiding buttons.
 * Only one session is active at a time: logging in as staff ends any attendee session, and the reverse.
 */
public class AuthService {
    /** Shortest password accepted for a new staff account. */
    public static final int MIN_PASSWORD_LENGTH = 8;
    /** One message for every failed staff login, so the screen does not reveal which part was wrong. */
    static final String BAD_LOGIN = "Incorrect username or password.";

    private final DatabaseManager db;
    private final UserDao userDao;
    private final AttendeeDao attendeeDao;
    private final PasswordHasher hasher;
    private User currentUser;          // null = no staff session
    private Attendee currentAttendee;  // null = no attendee self-service session

    public AuthService(DatabaseManager db, UserDao userDao, AttendeeDao attendeeDao, PasswordHasher hasher) {
        this.db = db;
        this.userDao = userDao;
        this.attendeeDao = attendeeDao;
        this.hasher = hasher;
    }

    /**
     * Logs in an Organizer or Event Staff account. Throws ValidationException with one message for an unknown
     * username or a wrong password, so the screen does not reveal which one was wrong.
     */
    public User login(String username, String password) {
        logout();                                         // a failed attempt never leaves an old session open
        String name = InputValidator.requireText("username", username);
        InputValidator.requireText("password", password);

        Optional<User> account = db.inTransaction(connection -> userDao.findByUsername(connection, name));
        if (account.isEmpty()) {
            throw new ValidationException(BAD_LOGIN);
        }
        User user = account.get();
        if (!hasher.matches(password, user.getSalt(), user.getPasswordHash())) {
            throw new ValidationException(BAD_LOGIN);
        }
        currentUser = user;
        return user;
    }

    /**
     * Starts an attendee self-service session. Attendees identify themselves with attendee ID and email, with
     * no password (Design §7). Throws ValidationException if the pair does not match a record.
     */
    public Attendee loginAttendee(int attendeeId, String email) {
        logout();
        String typedEmail = InputValidator.requireText("email", email);
        Optional<Attendee> record = db.inTransaction(connection -> attendeeDao.findById(connection, attendeeId));
        if (record.isEmpty() || !record.get().getEmail().equalsIgnoreCase(typedEmail)) {
            throw new ValidationException("That attendee ID and email do not match our records.");
        }
        currentAttendee = record.get();
        return currentAttendee;
    }

    /** Ends the current session, staff or attendee. */
    public void logout() {
        currentUser = null;
        currentAttendee = null;
    }

    public Optional<User> getCurrentUser() {
        return Optional.ofNullable(currentUser);
    }

    public Optional<Attendee> getCurrentAttendee() {
        return Optional.ofNullable(currentAttendee);
    }

    /** Throws AccessDeniedException unless a staff user is logged in with one of the allowed roles. */
    public User requireRole(Role... allowed) {
        if (currentUser == null) {
            throw new AccessDeniedException("Please log in as an Organizer or Event Staff member to do this.");
        }
        if (!Arrays.asList(allowed).contains(currentUser.getRole())) {
            String who = Arrays.stream(allowed).map(AuthService::roleName).collect(Collectors.joining(" or "));
            throw new AccessDeniedException("Only " + who + " accounts can do this.");
        }
        return currentUser;
    }

    /**
     * Returns the ID of the attendee in the current self-service session, or throws AccessDeniedException.
     * Attendee operations take their ID from here, never from free-form input (Design §8).
     */
    public int requireAttendee() {
        if (currentAttendee == null) {
            throw new AccessDeniedException("Please sign in with your attendee ID and email to do this.");
        }
        return currentAttendee.getAttendeeId();
    }

    /**
     * Menu functions a role may use (Design §7; Matrix #1). Organizer: all. Event Staff: register and
     * search/edit attendees, view events, check in.
     */
    public Set<Permission> permissionsFor(Role role) {
        if (role == null) {
            return EnumSet.noneOf(Permission.class);
        }
        return switch (role) {
            case ORGANIZER -> EnumSet.allOf(Permission.class);
            case EVENT_STAFF -> EnumSet.of(Permission.REGISTER_ATTENDEE, Permission.SEARCH_EDIT_ATTENDEE,
                    Permission.VIEW_EVENTS, Permission.CHECK_IN);
        };
    }

    /** Creates a staff account with a new salt and hash. Organizer only. Used for setup and the demo data. */
    public User createUser(String username, String password, Role role) {
        requireRole(Role.ORGANIZER);
        String name = InputValidator.requireText("username", username);
        InputValidator.requireText("password", password);
        if (password.length() < MIN_PASSWORD_LENGTH) {
            throw new ValidationException("password",
                    "Password must be at least " + MIN_PASSWORD_LENGTH + " characters long.");
        }
        if (role == null) {
            throw new ValidationException("role", "Choose a role for the new account.");
        }
        return db.inTransaction(connection -> {
            if (userDao.findByUsername(connection, name).isPresent()) {
                throw new ValidationException("username", "The username \"" + name + "\" is already taken.");
            }
            String salt = hasher.newSalt();
            return userDao.insert(connection, new User(name, hasher.hash(password, salt), salt, role));
        });
    }

    /** "ORGANIZER" -> "Organizer", "EVENT_STAFF" -> "Event Staff", for messages. */
    private static String roleName(Role role) {
        return role == Role.ORGANIZER ? "Organizer" : "Event Staff";
    }
}
