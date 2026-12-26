package eventforge.ui;

import eventforge.model.Attendee;
import eventforge.model.Event;
import eventforge.model.EventStatus;
import java.util.List;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Day-of check-in at the convention and at individual events (UC-7). Organizer or Event Staff. */
public class CheckInController {
    private final AppContext context;

    @FXML private TextField query;
    @FXML private Label status;
    @FXML private TableView<Attendee> results;
    @FXML private TableColumn<Attendee, String> idColumn;
    @FXML private TableColumn<Attendee, String> nameColumn;
    @FXML private TableColumn<Attendee, String> badgeColumn;
    @FXML private TableColumn<Attendee, String> presentColumn;
    @FXML private ComboBox<Event> event;

    public CheckInController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        idColumn.setCellValueFactory(c -> text(String.valueOf(c.getValue().getAttendeeId())));
        nameColumn.setCellValueFactory(c -> text(c.getValue().getFirstName() + " " + c.getValue().getLastName()));
        badgeColumn.setCellValueFactory(c -> text(c.getValue().getBadgeType().name()));
        presentColumn.setCellValueFactory(c -> text(c.getValue().isCheckedIn() ? "Present" : "—"));
        event.setCellFactory(list -> new EventCell());
        event.setButtonCell(new EventCell());
        try {
            event.getItems().setAll(context.events().listEvents().stream()
                    .filter(e -> e.getStatus() == EventStatus.SCHEDULED).toList());
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load events", e);
        }
    }

    /** Finds attendees by badge ID or name (UC-7 step 1). No match suggests registering them (alt 1a). */
    @FXML
    private void onSearch() {
        try {
            List<Attendee> found = context.checkIn().searchAttendees(query.getText());
            results.getItems().setAll(found);
            status.setText(found.isEmpty()
                    ? "No attendee matches. Check the spelling or badge ID, or register them as a new attendee."
                    : found.size() + " found. Select one, then check them in.");
        } catch (RuntimeException e) {
            Dialogs.showError("Search failed", e);
        }
    }

    /** Records convention check-in for the selected attendee (UC-7 step 4). */
    @FXML
    private void onCheckIn() {
        Attendee selected = selectedOrWarn();
        if (selected == null) {
            return;
        }
        try {
            Attendee updated = context.checkIn().checkIn(selected.getAttendeeId());
            results.getItems().set(results.getItems().indexOf(selected), updated);
            status.setText(updated.getFirstName() + " " + updated.getLastName() + " is checked in.");
        } catch (RuntimeException e) {
            Dialogs.showError("Check-in failed", e);
        }
    }

    /** Records check-in to the chosen event; needs a confirmed seat. */
    @FXML
    private void onCheckInToEvent() {
        Attendee selected = selectedOrWarn();
        if (selected == null) {
            return;
        }
        if (event.getValue() == null) {
            Dialogs.info("Choose an event first.");
            return;
        }
        try {
            context.checkIn().checkInToEvent(selected.getAttendeeId(), event.getValue().getEventId());
            status.setText(selected.getFirstName() + " " + selected.getLastName() + " is checked in to \""
                    + event.getValue().getName() + "\".");
        } catch (RuntimeException e) {
            Dialogs.showError("Event check-in failed", e);
        }
    }

    private Attendee selectedOrWarn() {
        Attendee selected = results.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Dialogs.info("Select an attendee in the results first.");
        }
        return selected;
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }

    /** Shows the event's name, day and time in the drop-down. */
    private static final class EventCell extends ListCell<Event> {
        @Override
        protected void updateItem(Event item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty || item == null ? null : Dialogs.describe(item));
        }
    }
}
