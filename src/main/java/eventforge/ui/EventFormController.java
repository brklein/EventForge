package eventforge.ui;

import eventforge.model.Event;
import eventforge.service.InputValidator;
import eventforge.service.ValidationException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import javafx.fxml.FXML;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

/** Create or edit an event (UC-2). Opened from the Event List as a dialog; Organizer only. */
public class EventFormController {
    private final AppContext context;
    private Event editing;               // null when creating a new event

    @FXML private Label heading;
    @FXML private TextField name;
    @FXML private TextArea description;
    @FXML private TextField date;
    @FXML private TextField startTime;
    @FXML private TextField endTime;
    @FXML private TextField maxCapacity;

    public EventFormController(AppContext context) {
        this.context = context;
    }

    /** Fills the form with an existing event to edit, or leaves it empty for a new one (null). */
    public void setEvent(Event event) {
        this.editing = event;
        if (event == null) {
            heading.setText("New event");
            return;
        }
        heading.setText("Edit event " + event.getEventId());
        name.setText(event.getName());
        description.setText(event.getDescription() == null ? "" : event.getDescription());
        date.setText(event.getDate().toString());
        startTime.setText(event.getStartTime().toString());
        endTime.setText(event.getEndTime().toString());
        maxCapacity.setText(String.valueOf(event.getMaxCapacity()));
    }

    /** Parses the typed values with InputValidator, then creates or updates the event (UC-2 steps 4–5). */
    @FXML
    private void onSave() {
        Map<String, Control> fields = Map.of("name", name, "description", description, "date", date,
                "startTime", startTime, "endTime", endTime, "maxCapacity", maxCapacity);
        try {
            LocalDate day = InputValidator.parseDate("date", date.getText());
            LocalTime start = InputValidator.parseTime("startTime", startTime.getText());
            LocalTime end = InputValidator.parseTime("endTime", endTime.getText());
            int capacity = InputValidator.parsePositiveInt("maxCapacity", maxCapacity.getText());
            if (editing == null) {
                context.events().createEvent(context.conventionId(), name.getText(), description.getText(), day,
                        start, end, capacity);
            } else {
                context.events().updateEvent(editing.getEventId(), name.getText(), description.getText(), day,
                        start, end, capacity);
            }
            Dialogs.close(name);
        } catch (ValidationException e) {
            Dialogs.highlightField(e, fields);
            Dialogs.showError("Please check the form", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not save the event", e);
        }
    }

    @FXML
    private void onCancel() {
        Dialogs.close(name);
    }
}
