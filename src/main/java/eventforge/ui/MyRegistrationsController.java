package eventforge.ui;

import eventforge.model.Event;
import eventforge.model.Registration;
import eventforge.model.RegistrationStatus;
import java.util.HashMap;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/** The signed-in attendee's registrations, with cancellation after confirmation (UC-6). */
public class MyRegistrationsController {
    private final AppContext context;
    private final Map<Integer, Event> eventsById = new HashMap<>();

    @FXML private TableView<Registration> registrations;
    @FXML private TableColumn<Registration, String> eventColumn;
    @FXML private TableColumn<Registration, String> whenColumn;
    @FXML private TableColumn<Registration, String> statusColumn;

    public MyRegistrationsController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        eventColumn.setCellValueFactory(c -> {
            Event event = eventsById.get(c.getValue().getEventId());
            return text(event == null ? "Event " + c.getValue().getEventId() : event.getName());
        });
        whenColumn.setCellValueFactory(c -> {
            Event event = eventsById.get(c.getValue().getEventId());
            return text(event == null ? "Not scheduled yet"
                    : event.getDate() + " " + event.getStartTime() + "–" + event.getEndTime());
        });
        statusColumn.setCellValueFactory(c -> text(c.getValue().getStatus() == RegistrationStatus.CONFIRMED
                ? "Confirmed" : "Waitlisted"));
        refresh();
    }

    /** Cancels the selected registration after the confirmation prompt (UC-6 steps 2–4). */
    @FXML
    private void onCancel() {
        Registration selected = registrations.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Dialogs.info("Select a registration in the list first.");
            return;
        }
        Event event = eventsById.get(selected.getEventId());
        String name = event == null ? "this event" : "\"" + event.getName() + "\"";
        if (!Dialogs.confirm("Cancel your registration for " + name + "? If you had a seat, it goes to the "
                + "next person on the waitlist.")) {
            return;
        }
        try {
            context.registrations().cancelRegistration(selected.getEventId());
            refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not cancel", e);
        }
    }

    private void refresh() {
        try {
            eventsById.clear();
            context.registrations().browseEvents().forEach(e -> eventsById.put(e.getEventId(), e));
            registrations.getItems().setAll(context.registrations().myRegistrations());
            registrations.refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load your registrations", e);
        }
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }
}
