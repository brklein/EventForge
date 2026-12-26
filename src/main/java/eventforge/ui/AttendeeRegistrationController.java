package eventforge.ui;

import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.service.DuplicateAttendeeException;
import eventforge.service.ValidationException;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/**
 * Attendee registration form (UC-1). Used by staff from the menu and by attendees from the Login screen
 * (self-service), where it opens in its own window and closes after a successful registration.
 */
public class AttendeeRegistrationController {
    private final AppContext context;
    private boolean selfService;

    @FXML private TextField firstName;
    @FXML private TextField lastName;
    @FXML private TextField email;
    @FXML private TextField phone;
    @FXML private ComboBox<BadgeType> badgeType;
    @FXML private Label result;

    public AttendeeRegistrationController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        badgeType.getItems().setAll(BadgeType.values());
    }

    /** True when opened from the Login screen: the window closes once the attendee is registered. */
    public void setSelfService(boolean selfService) {
        this.selfService = selfService;
    }

    /**
     * Registers the attendee (UC-1 steps 4–6). If the name or email matches an existing record, lists the
     * matches and asks before saving a second record (alt 5a). Shows the new badge ID.
     */
    @FXML
    private void onSubmit() {
        Map<String, Control> fields = Map.of("firstName", firstName, "lastName", lastName, "email", email,
                "phone", phone, "badgeType", badgeType);
        try {
            Attendee saved;
            try {
                saved = register(false);
            } catch (DuplicateAttendeeException e) {
                String matches = e.getMatches().stream()
                        .map(a -> "Badge " + a.getAttendeeId() + ": " + a.getFirstName() + " " + a.getLastName()
                                + " <" + a.getEmail() + ">")
                        .collect(Collectors.joining("\n"));
                if (!Dialogs.confirm(e.getMessage() + "\n\n" + matches + "\n\nRegister this person anyway?")) {
                    return;
                }
                saved = register(true);
            }
            Dialogs.clearHighlights(fields);
            String done = "Registered " + saved.getFirstName() + " " + saved.getLastName()
                    + ". Badge ID: " + saved.getAttendeeId();
            if (selfService) {
                Dialogs.info(done + "\n\nUse this badge ID and your email to sign in.");
                Dialogs.close(firstName);
            } else {
                result.setText(done);
                clearForm();
            }
        } catch (ValidationException e) {
            Dialogs.highlightField(e, fields);
            Dialogs.showError("Please check the form", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not register the attendee", e);
        }
    }

    /** Clears the form for the next attendee. */
    @FXML
    private void onClear() {
        clearForm();
        result.setText("");
    }

    private Attendee register(boolean allowDuplicate) {
        return context.attendees().registerAttendee(context.conventionId(), firstName.getText(),
                lastName.getText(), email.getText(), phone.getText(), badgeType.getValue(), allowDuplicate);
    }

    private void clearForm() {
        firstName.clear();
        lastName.clear();
        email.clear();
        phone.clear();
        badgeType.setValue(null);
        firstName.requestFocus();
    }
}
