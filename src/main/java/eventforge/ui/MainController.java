package eventforge.ui;

import eventforge.model.Attendee;
import eventforge.model.Event;
import eventforge.model.Registration;
import eventforge.model.User;
import eventforge.service.Permission;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;

/**
 * The main window after login: a menu on the left and the chosen screen in the centre (Design §7, Figure 7).
 * Staff see the functions their role allows; an attendee sees Browse Events and My Registrations.
 */
public class MainController {
    /** Menu entries for staff, in display order: permission, button text, screen to load. */
    private static final List<MenuEntry> STAFF_MENU = List.of(
            new MenuEntry(Permission.REGISTER_ATTENDEE, "Register Attendee", "attendee-registration"),
            new MenuEntry(Permission.SEARCH_EDIT_ATTENDEE, "Search Attendees", "attendee-search"),
            new MenuEntry(Permission.VIEW_EVENTS, "Events", "event-list"),
            new MenuEntry(Permission.MANAGE_ROOMS, "Rooms", "room-management"),
            new MenuEntry(Permission.CHECK_IN, "Check-In", "check-in"),
            new MenuEntry(Permission.GENERATE_REPORT, "Reports", "reports"));

    private record MenuEntry(Permission permission, String label, String screen) { }

    private final AppContext context;

    @FXML private BorderPane root;
    @FXML private VBox menu;
    @FXML private Label signedInAs;

    public MainController(AppContext context) {
        this.context = context;
    }

    /** Builds the left menu from permissionsFor(role), or the attendee menu, and shows the first screen. */
    @FXML
    private void initialize() {
        Optional<User> user = context.auth().getCurrentUser();
        Optional<Attendee> attendee = context.auth().getCurrentAttendee();
        if (user.isPresent()) {
            signedInAs.setText(user.get().getUsername() + " · " + roleLabel(user.get()));
            Set<Permission> allowed = context.auth().permissionsFor(user.get().getRole());
            STAFF_MENU.stream().filter(entry -> allowed.contains(entry.permission()))
                    .forEach(entry -> addMenuButton(entry.label(), entry.screen()));
        } else if (attendee.isPresent()) {
            signedInAs.setText(attendee.get().getFirstName() + " " + attendee.get().getLastName()
                    + " · Badge " + attendee.get().getAttendeeId());
            addMenuButton("Browse Events", "event-browser");
            addMenuButton("My Registrations", "my-registrations");
            Platform.runLater(this::showPromotionNotices);   // after the window is on screen
        }
        if (!menu.getChildren().isEmpty()) {
            ((Button) menu.getChildren().get(0)).fire();
        }
    }

    /** Loads a screen into the centre of the window and marks its menu button as selected. */
    public void show(String screen) {
        root.setCenter(context.load(screen));
        menu.getChildren().forEach(node -> node.getStyleClass().remove("selected"));
        menu.getChildren().stream().filter(node -> screen.equals(node.getUserData()))
                .forEach(node -> node.getStyleClass().add("selected"));
    }

    /** Ends the session and returns to the Login screen. */
    @FXML
    private void onLogout() {
        context.auth().logout();
        root.getScene().setRoot(context.load("login"));
    }

    private void addMenuButton(String label, String screen) {
        Button button = new Button(label);
        button.setUserData(screen);
        button.setMaxWidth(Double.MAX_VALUE);
        button.getStyleClass().add("menu-button");
        button.setOnAction(e -> {
            try {
                show(screen);
            } catch (RuntimeException ex) {
                Dialogs.showError("Could not open " + label, ex);
            }
        });
        menu.getChildren().add(button);
    }

    /** Tells an attendee once about seats they gained from the waitlist (Design §6.3). */
    private void showPromotionNotices() {
        try {
            List<Registration> promoted = context.registrations().takePromotionNotices();
            if (promoted.isEmpty()) {
                return;
            }
            Map<Integer, Event> events = context.registrations().browseEvents().stream()
                    .collect(Collectors.toMap(Event::getEventId, Function.identity()));
            String names = promoted.stream()
                    .map(r -> events.containsKey(r.getEventId()) ? Dialogs.describe(events.get(r.getEventId()))
                            : "Event " + r.getEventId())
                    .collect(Collectors.joining("\n"));
            Dialogs.info("Good news! A seat opened up and you are now confirmed for:\n\n" + names);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load your notices", e);
        }
    }

    private static String roleLabel(User user) {
        return switch (user.getRole()) {
            case ORGANIZER -> "Organizer";
            case EVENT_STAFF -> "Event Staff";
        };
    }
}
