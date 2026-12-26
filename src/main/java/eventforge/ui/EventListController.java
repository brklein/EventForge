package eventforge.ui;

import eventforge.model.Event;
import eventforge.model.EventStatus;
import eventforge.model.Room;
import eventforge.service.Permission;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;

/**
 * All events with their status (UC-2, UC-4). Organizers can create, edit and assign rooms; Event Staff see
 * the list only, and the buttons are hidden (the services refuse them anyway, NFR-5).
 */
public class EventListController {
    private final AppContext context;
    private Map<Integer, String> roomNames = Map.of();

    @FXML private TableView<Event> events;
    @FXML private TableColumn<Event, String> dateColumn;
    @FXML private TableColumn<Event, String> timeColumn;
    @FXML private TableColumn<Event, String> nameColumn;
    @FXML private TableColumn<Event, String> capacityColumn;
    @FXML private TableColumn<Event, String> statusColumn;
    @FXML private TableColumn<Event, String> roomColumn;
    @FXML private Button newEvent;
    @FXML private Button editEvent;
    @FXML private Button assignRoom;

    public EventListController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        dateColumn.setCellValueFactory(c -> text(c.getValue().getDate().toString()));
        timeColumn.setCellValueFactory(c -> text(c.getValue().getStartTime() + "–" + c.getValue().getEndTime()));
        nameColumn.setCellValueFactory(c -> text(c.getValue().getName()));
        capacityColumn.setCellValueFactory(c -> text(String.valueOf(c.getValue().getMaxCapacity())));
        statusColumn.setCellValueFactory(c -> text(c.getValue().getStatus() == EventStatus.SCHEDULED
                ? "Scheduled" : "Unassigned"));
        roomColumn.setCellValueFactory(c -> text(roomLabel(c.getValue())));

        Set<Permission> allowed = context.auth().getCurrentUser()
                .map(user -> context.auth().permissionsFor(user.getRole())).orElse(Set.of());
        show(newEvent, allowed.contains(Permission.CREATE_EVENT));
        show(editEvent, allowed.contains(Permission.CREATE_EVENT));
        show(assignRoom, allowed.contains(Permission.ASSIGN_ROOM));
        if (allowed.contains(Permission.MANAGE_ROOMS)) {      // Staff may not list rooms; they see the room ID
            roomNames = context.rooms().listRooms().stream()
                    .collect(Collectors.toMap(Room::getRoomId, Room::getName, (a, b) -> a));
        }
        refresh();
    }

    @FXML
    private void onNew() {
        openForm(null);
    }

    @FXML
    private void onEdit() {
        Event selected = selectedOrWarn();
        if (selected != null) {
            openForm(selected);
        }
    }

    /** Opens the Assign Room dialog for the selected event (UC-4). */
    @FXML
    private void onAssignRoom() {
        Event selected = selectedOrWarn();
        if (selected == null) {
            return;
        }
        try {
            Dialogs.<AssignRoomController>openWindow(context, events, "assign-room", "Assign Room",
                    controller -> controller.setEvent(selected));
            refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not open Assign Room", e);
        }
    }

    private void openForm(Event event) {
        try {
            Dialogs.<EventFormController>openWindow(context, events, "event-form",
                    event == null ? "New Event" : "Edit Event", controller -> controller.setEvent(event));
            refresh();
        } catch (RuntimeException e) {
            Dialogs.showError("Could not open the event form", e);
        }
    }

    private void refresh() {
        try {
            events.getItems().setAll(context.events().listEvents());
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load events", e);
        }
    }

    private Event selectedOrWarn() {
        Event selected = events.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Dialogs.info("Select an event in the list first.");
        }
        return selected;
    }

    private String roomLabel(Event event) {
        if (event.getRoomId() == null) {
            return "";
        }
        return roomNames.getOrDefault(event.getRoomId(), "Room " + event.getRoomId());
    }

    private static void show(Button button, boolean visible) {
        button.setVisible(visible);
        button.setManaged(visible);          // hidden buttons take no space
    }

    private static ReadOnlyStringWrapper text(String value) {
        return new ReadOnlyStringWrapper(value);
    }
}
