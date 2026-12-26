package eventforge.ui;

import eventforge.dao.AttendeeDao;
import eventforge.dao.DatabaseManager;
import eventforge.dao.EventDao;
import eventforge.dao.RegistrationDao;
import eventforge.dao.ReportDao;
import eventforge.dao.RoomDao;
import eventforge.dao.UserDao;
import eventforge.service.AttendeeService;
import eventforge.service.AuthService;
import eventforge.service.CheckInService;
import eventforge.service.CsvExporter;
import eventforge.service.EventService;
import eventforge.service.PasswordHasher;
import eventforge.service.RegistrationService;
import eventforge.service.ReportService;
import eventforge.service.RoomService;
import eventforge.service.SchedulingRules;
import java.io.IOException;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

/**
 * Starts EventForge (Design §7). Wires DatabaseManager, the DAOs and the services by constructor injection,
 * then shows the Login screen. Run with: mvn javafx:run
 */
public class App extends Application {
    /** Database file created next to the application on first run. */
    public static final String DATABASE_URL = "jdbc:sqlite:eventforge.db";
    /** The convention this installation manages: the one created by seed.sql. */
    public static final int CONVENTION_ID = 1;
    /** Errors that are not the user's fault are written here with their stack traces (Design §8.1). */
    public static final String LOG_FILE = "eventforge.log";

    private static final Logger LOG = Logger.getLogger("eventforge");

    @Override
    public void start(Stage stage) {
        try {
            configureLogging();
            DatabaseManager db = new DatabaseManager(DATABASE_URL);
            db.createSchema();
            db.loadSeedDataIfEmpty();

            // One instance of each object, built in dependency order (Design §2).
            UserDao userDao = new UserDao();
            AttendeeDao attendeeDao = new AttendeeDao();
            RoomDao roomDao = new RoomDao();
            EventDao eventDao = new EventDao();
            RegistrationDao registrationDao = new RegistrationDao();
            SchedulingRules rules = new SchedulingRules();
            AuthService auth = new AuthService(db, userDao, attendeeDao, new PasswordHasher());
            AppContext context = new AppContext(CONVENTION_ID, auth,
                    new AttendeeService(db, attendeeDao, auth),
                    new EventService(db, eventDao, roomDao, rules, auth),
                    new RoomService(db, roomDao, eventDao, auth),
                    new RegistrationService(db, registrationDao, eventDao, rules, auth),
                    new CheckInService(db, attendeeDao, registrationDao, auth),
                    new ReportService(db, new ReportDao(), new CsvExporter(), auth));

            Scene scene = new Scene(context.load("login"), 1100, 720);
            scene.getStylesheets().add(App.class.getResource(AppContext.STYLESHEET).toExternalForm());
            stage.setTitle("EventForge");
            stage.setScene(scene);
            stage.show();
        } catch (RuntimeException e) {
            LOG.log(Level.SEVERE, "EventForge could not start", e);
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    "EventForge could not start: " + e.getMessage() + "\nSee " + LOG_FILE + " for details.");
            alert.setHeaderText("Start-up failed");
            alert.showAndWait();
            Platform.exit();
        }
    }

    /** Sends the "eventforge" logger to eventforge.log, appending across runs. Never logs passwords. */
    private static void configureLogging() {
        try {
            FileHandler file = new FileHandler(LOG_FILE, true);
            file.setFormatter(new SimpleFormatter());
            LOG.addHandler(file);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Could not open " + LOG_FILE + "; logging to the console only", e);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
