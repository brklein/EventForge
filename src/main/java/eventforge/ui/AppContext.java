package eventforge.ui;

import eventforge.service.AttendeeService;
import eventforge.service.AuthService;
import eventforge.service.CheckInService;
import eventforge.service.EventService;
import eventforge.service.RegistrationService;
import eventforge.service.ReportService;
import eventforge.service.RoomService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.util.Callback;

/**
 * Holds one instance of every service, built once by App.start (Design §7.1). Every controller receives it
 * through its constructor, so controllers never create services or touch the database themselves.
 */
public record AppContext(int conventionId, AuthService auth, AttendeeService attendees, EventService events,
                         RoomService rooms, RegistrationService registrations, CheckInService checkIn,
                         ReportService reports) {

    /** The application stylesheet, applied to the main window and every dialog. */
    public static final String STYLESHEET = "/css/eventforge.css";

    /**
     * Given to every FXMLLoader so each controller is built with this AppContext: a controller class needs a
     * public constructor that takes an AppContext.
     */
    public Callback<Class<?>, Object> controllerFactory() {
        return type -> {
            try {
                return type.getConstructor(AppContext.class).newInstance(this);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(type.getSimpleName() + " needs a public constructor that takes "
                        + "an AppContext", e);
            }
        };
    }

    /** A loader for src/main/resources/fxml/{screen}.fxml, set up with the controller factory. */
    public FXMLLoader loader(String screen) {
        URL layout = AppContext.class.getResource("/fxml/" + screen + ".fxml");
        if (layout == null) {
            throw new IllegalArgumentException("No screen layout named " + screen + ".fxml");
        }
        FXMLLoader loader = new FXMLLoader(layout);
        loader.setControllerFactory(controllerFactory());
        return loader;
    }

    /** Loads a screen and returns its root node. */
    public Parent load(String screen) {
        try {
            return loader(screen).load();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load the " + screen + " screen", e);
        }
    }
}
