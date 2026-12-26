package eventforge.ui;

import eventforge.service.InputValidator;
import eventforge.service.ValidationException;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/** The first screen: staff log in, attendees sign in with badge ID and email, or new attendees register (UC-1). */
public class LoginController {
    private final AppContext context;

    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private TextField badgeId;
    @FXML private TextField email;

    public LoginController(AppContext context) {
        this.context = context;
    }

    /** Staff login (NFR-5). On success, opens the main window with the role's menu. */
    @FXML
    private void onLogin() {
        try {
            context.auth().login(username.getText(), password.getText());
            password.clear();                       // never keep the password on screen
            openMainWindow();
        } catch (ValidationException e) {
            password.clear();
            Dialogs.highlightField(e, Map.of("username", username, "password", password));
            Dialogs.showError("Login failed", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Login failed", e);
        }
    }

    /** Attendee self-service sign-in with badge ID and email; no password (Design §7). */
    @FXML
    private void onAttendeeContinue() {
        Map<String, TextField> fields = Map.of("attendeeId", badgeId, "email", email);
        try {
            int id = InputValidator.parsePositiveInt("attendeeId", badgeId.getText());
            context.auth().loginAttendee(id, email.getText());
            openMainWindow();
        } catch (ValidationException e) {
            Dialogs.highlightField(e, fields);
            Dialogs.showError("Sign-in failed", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Sign-in failed", e);
        }
    }

    /** Opens the registration form in its own window for a new attendee, with no login (UC-1 actors). */
    @FXML
    private void onSelfRegister() {
        try {
            Dialogs.<AttendeeRegistrationController>openWindow(context, username, "attendee-registration",
                    "Register for the convention", controller -> controller.setSelfService(true));
        } catch (RuntimeException e) {
            Dialogs.showError("Could not open registration", e);
        }
    }

    private void openMainWindow() {
        username.getScene().setRoot(context.load("main"));
    }
}
