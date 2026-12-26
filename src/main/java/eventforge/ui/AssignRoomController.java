package eventforge.ui;

import eventforge.model.Event;
import eventforge.model.EventStatus;
import eventforge.model.Room;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;

/** Assign a room to an event, or remove its room (UC-4). Opened from the Event List; Organizer only. */
public class AssignRoomController {
    private final AppContext context;
    private Event event;

    @FXML private Label eventSummary;
    @FXML private Label currentRoom;
    @FXML private ComboBox<Room> room;
    @FXML private Button assign;
    @FXML private Button removeRoom;

    public AssignRoomController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        room.setCellFactory(list -> new RoomCell());
        room.setButtonCell(new RoomCell());
    }

    /** Shows the event and the rooms to choose from. */
    public void setEvent(Event event) {
        this.event = event;
        eventSummary.setText(Dialogs.describe(event) + " · needs " + event.getMaxCapacity() + " seats");
        try {
            room.getItems().setAll(context.rooms().listRooms());
        } catch (RuntimeException e) {
            Dialogs.showError("Could not load rooms", e);
        }
        boolean scheduled = event.getStatus() == EventStatus.SCHEDULED;
        currentRoom.setText(scheduled ? "Current room: " + nameOf(event.getRoomId()) : "No room assigned yet.");
        assign.setDisable(scheduled);          // move an event by removing its room first
        removeRoom.setDisable(!scheduled);
    }

    /** Assigns the chosen room; the service checks capacity and overlap (UC-4 steps 4–6). */
    @FXML
    private void onAssign() {
        Room chosen = room.getValue();
        if (chosen == null) {
            Dialogs.info("Choose a room first.");
            return;
        }
        try {
            context.events().assignRoom(event.getEventId(), chosen.getRoomId());
            Dialogs.info("\"" + event.getName() + "\" is now scheduled in " + chosen.getName() + ".");
            Dialogs.close(room);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not assign the room", e);   // too small or overlapping (alt 4a, 5a)
        }
    }

    /** Takes the event out of its room; its registrations are kept. */
    @FXML
    private void onRemoveRoom() {
        if (!Dialogs.confirm("Remove the room from \"" + event.getName() + "\"? It will show as Unassigned "
                + "and attendees cannot register until it has a room again.")) {
            return;
        }
        try {
            context.events().unassignRoom(event.getEventId());
            Dialogs.close(room);
        } catch (RuntimeException e) {
            Dialogs.showError("Could not remove the room", e);
        }
    }

    @FXML
    private void onClose() {
        Dialogs.close(room);
    }

    private String nameOf(Integer roomId) {
        return room.getItems().stream().filter(r -> r.getRoomId() == roomId).map(Room::getName).findFirst()
                .orElse("Room " + roomId);
    }

    /** Shows "Room B (30 seats)" in the drop-down. */
    private static final class RoomCell extends ListCell<Room> {
        @Override
        protected void updateItem(Room item, boolean empty) {
            super.updateItem(item, empty);
            setText(empty || item == null ? null : item.getName() + " (" + item.getCapacity() + " seats)");
        }
    }
}
