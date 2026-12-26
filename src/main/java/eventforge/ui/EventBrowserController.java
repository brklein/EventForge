package eventforge.ui;

import eventforge.model.Event;
import eventforge.service.RegistrationResult;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/** Scheduled events with seats left, for the signed-in attendee to register (UC-5, UC-5a). */
public class EventBrowserController {
    private final AppContext context;
    private final Map<Integer, Integer> seatsLeft = new HashMap<>();

    @FXML private TableView<Event> events;
    @FXML private TableColumn<Event, String> dateColumn;
    @FXML private TableColumn<Event, String> timeColumn;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> descriptionColumn;
    @FXML private TableColumn<Event, String> seatsColumn;

    public EventBrowserController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        dateColumn.setCellValueFactory(c -> text(c.getValue().getDate().toString()));
        timeColumn.setCellValueFactory(c -> text(c.getValue().getStartTime() + "–" + c.getValue().getEndTime()));
        nameColumn.setCellValueFactory(c -> text(c.getValue().getName()));
        descriptionColumn.setCellValueFactory(c -> text(c.getValue().getDescription() == null ? ""
                : c.getValue().getDescription()));
        seatsColumn.setCellValueFactory(c -> {
            int left = seatsLeft.getOrDefault(c.getValue().getEventId(), 0);
            return text(left == 0 ? "Full (waitlist)" : String.valueOf(left));
        });
        refresh();
    }

    /**
     * Registers for the selected event (UC-5). If it is full, offers the waitlist (UC-5a). The service decides
     * inside one locked transaction, so the seat shown here may already be gone; the result says so.
     */
    @FXML
    private void onRegister() {
        Event selected = events.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Dialogs.info("Select an event in the list first.");
            return;
        }
        try {
            RegistrationResult result = context.registrations().register(selected.getEventId());
            switch (result) {
                case CONFIRMED -> Dialogs.info("You're registered for \"" + selected.getName() + "\".");
                case ALREADY_REGISTERED -> Dialogs.info("You already have a registration for \""
                        + selected.getName() + "\". See My Registrations.");
                case FULL -> {
                    if (Dialogs.confirm("\"" + selected.getName() + "\" is full. Join the waitlist? You will "
                            + "get a seat automatically if someone cancels.")) {
                        context.registrations().joinWaitlist(selected.getEventId());
                        Dialogs.info("You're on the waitlist for \"" + selected.getName() + "\".");
                    }
                }
            }
            refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not register", e);
        }
    }

    private void refresh() {
        try {
            List<Event> scheduled = context.registrations().browseEvents();
            seatsLeft.clear();
            for (Event event : scheduled) {
                seatsLeft.put(event.getEventId(), context.registrations().remainingSeats(event.getEventId()));
            }
            events.getItems().setAll(scheduled);
            events.refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load events", e);
        }
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }
}
