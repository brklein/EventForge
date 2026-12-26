package eventforge.ui;

import eventforge.model.Room;
import eventforge.service.InputValidator;
import eventforge.service.ValidationException;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;

/** Add, edit and remove rooms (UC-3). Organizer only. */
public class RoomManagementController {
    private final AppContext context;

    @FXML private TableView<Room> rooms;
    @FXML private TableColumn<Room, String> idColumn;
    @FXML private TableColumn<Room, String> nameColumn;
    @FXML private TableColumn<Room, String> capacityColumn;
    @FXML private TextField name;
    @FXML private TextField capacity;
    @FXML private Button save;
    @FXML private Button remove;

    public RoomManagementController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        idColumn.setCellValueFactory(c -> text(String.valueOf(c.getValue().getRoomId())));
        nameColumn.setCellValueFactory(c -> text(c.getValue().getName()));
        capacityColumn.setCellValueFactory(c -> text(String.valueOf(c.getValue().getCapacity())));
        rooms.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            save.setDisable(selected == null);
            remove.setDisable(selected == null);
            if (selected != null) {
                name.setText(selected.getName());
                capacity.setText(String.valueOf(selected.getCapacity()));
            }
        });
        save.setDisable(true);
        remove.setDisable(true);
        refresh();
    }

    /** Adds a new room from the form (UC-3 steps 3–5). */
    @FXML
    private void onAdd() {
        try {
            context.rooms().addRoom(name.getText(), InputValidator.parsePositiveInt("capacity", capacity.getText()));
            clearForm();
            refresh();
        } catch (ValidationException e) {
            highlight(e);
            Dialogs.showError("Please check the room", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not add the room", e);
        }
    }

    /** Saves the new name or capacity of the selected room. */
    @FXML
    private void onSave() {
        Room selected = rooms.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        try {
            context.rooms().updateRoom(selected.getRoomId(), name.getText(),
                    InputValidator.parsePositiveInt("capacity", capacity.getText()));
            clearForm();
            refresh();
        } catch (ValidationException e) {
            highlight(e);
            Dialogs.showError("Please check the room", e);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not save the room", e);
        }
    }

    /** Removes the selected room after confirmation; lists blocking events if it is in use (UC-3 alt 5a). */
    @FXML
    private void onRemove() {
        Room selected = rooms.getSelectionModel().getSelectedItem();
        if (selected == null || !Dialogs.confirm("Remove " + selected.getName() + "? This cannot be undone.")) {
            return;
        }
        try {
            context.rooms().removeRoom(selected.getRoomId());
            clearForm();
            refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not remove " + selected.getName(), e);   // RoomInUseException lists events
        }
    }

    private void refresh() {
        try {
            rooms.getItems().setAll(context.rooms().listRooms());
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load rooms", e);
        }
    }

    private void highlight(ValidationException e) {
        Dialogs.highlightField(e, Map.of("name", name, "capacity", capacity));
    }

    private void clearForm() {
        rooms.getSelectionModel().clearSelection();
        name.clear();
        capacity.clear();
        Dialogs.clearHighlights(Map.of("name", name, "capacity", capacity));
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }
}
