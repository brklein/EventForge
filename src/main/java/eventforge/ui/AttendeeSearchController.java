package eventforge.ui;

import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.service.ValidationException;
import java.util.List;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Search attendees by name or badge ID and edit the selected record (UC-1). Organizer or Event Staff. */
public class AttendeeSearchController {
    private final AppContext context;

    @FXML private TextField query;
    @FXML private Label status;
    @FXML private TableView<Attendee> results;
    @FXML private TableColumn<Attendee, String> idColumn;
    @FXML private TableColumn<Attendee, String> nameColumn;
    @FXML private TableColumn<Attendee, String> emailColumn;
    @FXML private TableColumn<Attendee, String> badgeColumn;
    @FXML private TableColumn<Attendee, String> presentColumn;
    @FXML private TextField firstName;
    @FXML private TextField lastName;
    @FXML private TextField email;
    @FXML private TextField phone;
    @FXML private ComboBox<BadgeType> badgeType;
    @FXML private Button save;

    public AttendeeSearchController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        idColumn.setCellValueFactory(c -> text(String.valueOf(c.getValue().getAttendeeId())));
        nameColumn.setCellValueFactory(c -> text(c.getValue().getLastName() + ", " + c.getValue().getFirstName()));
        emailColumn.setCellValueFactory(c -> text(c.getValue().getEmail()));
        badgeColumn.setCellValueFactory(c -> text(c.getValue().getBadgeType().name()));
        presentColumn.setCellValueFactory(c -> text(c.getValue().isCheckedIn() ? "Present" : ""));
        badgeType.getItems().setAll(BadgeType.values());
        results.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> onSelect(selected));
        save.setDisable(true);
    }

    /** Searches by the start of a first or last name, or by badge ID. */
    @FXML
    private void onSearch() {
        try {
            List<Attendee> found = context.attendees().search(query.getText());
            results.getItems().setAll(found);
            status.setText(found.isEmpty() ? "No attendees match \"" + query.getText().trim() + "\"."
                    : found.size() + " found.");
        } catch (RuntimeException e) {
            Dialogs.showError("Search failed", e);
        }
    }

    /** Fills the form with the selected attendee, ready to edit. */
    private void onSelect(Attendee selected) {
        save.setDisable(selected == null);
        if (selected == null) {
            return;
        }
        firstName.setText(selected.getFirstName());
        lastName.setText(selected.getLastName());
        email.setText(selected.getEmail());
        phone.setText(selected.getPhone() == null ? "" : selected.getPhone());
        badgeType.setValue(selected.getBadgeType());
    }

    /** Saves the edited record after the same checks as registration. */
    @FXML
    private void onSave() {
        Attendee selected = results.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        Map<String, Control> fields = Map.of("firstName", firstName, "lastName", lastName, "email", email,
                "phone", phone, "badgeType", badgeType);
        try {
            Attendee edited = new Attendee(selected.getAttendeeId(), selected.getConventionId(), firstName.getText(),
                    lastName.getText(), email.getText(), phone.getText(), badgeType.getValue(),
                    selected.getCheckedInAt());
            Attendee saved = context.attendees().updateAttendee(edited);
            Dialogs.clearHighlights(fields);
            int row = results.getItems().indexOf(selected);
            results.getItems().set(row, saved);
            results.getSelectionModel().select(row);
            status.setText("Saved badge " + saved.getAttendeeId() + ".");
        } catch (ValidationException e) {
            Dialogs.highlightField(e, fields);
            Dialogs.showError("Please check the form", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not save the attendee", e);
        }
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }
}
