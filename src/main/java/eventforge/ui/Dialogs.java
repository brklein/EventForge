package eventforge.ui;

import eventforge.model.Event;
import eventforge.service.BusinessRuleException;
import eventforge.service.RoomInUseException;
import eventforge.service.ValidationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Control;
import javafx.stage.Modality;
import javafx.stage.Stage;

/**
 * Shared message boxes and form helpers, so every screen reports problems the same way (NFR-2, Design §8.1).
 * Validation and rule messages are shown as written; anything unexpected is logged and shown generically.
 */
public final class Dialogs {
    /** Style class that draws a red border round a field with a validation error (eventforge.css). */
    public static final String ERROR_STYLE = "field-error";

    private static final Logger LOG = Logger.getLogger("eventforge");

    private Dialogs() { }             // static helpers only

    /**
     * Shows an error. A ValidationException or BusinessRuleException shows its own message (plus the blocking
     * events for RoomInUseException). Anything else is logged with its stack trace and shown as a generic error.
     */
    public static void showError(String title, Throwable error) {
        String text;
        if (error instanceof RoomInUseException inUse) {
            text = inUse.getMessage() + "\n\n" + inUse.getAssignedEvents().stream()
                    .map(Dialogs::describe).collect(Collectors.joining("\n"));
        } else if (error instanceof ValidationException || error instanceof BusinessRuleException) {
            text = error.getMessage();
        } else {
            LOG.log(Level.SEVERE, title, error);
            text = "Something went wrong; see " + App.LOG_FILE + ".";
        }
        Alert alert = new Alert(Alert.AlertType.ERROR, text, ButtonType.OK);
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    /** Asks an OK/Cancel question before a destructive action. Returns true if the user chose OK. */
    public static boolean confirm(String text) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, text, ButtonType.OK, ButtonType.CANCEL);
        alert.setHeaderText("Please confirm");
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    /** Shows a plain message. */
    public static void info(String text) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, text, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    /**
     * Draws a red border round the field the ValidationException names and moves the cursor there. The values
     * already typed are left alone, so the user only fixes the one field (NFR-2). Clears earlier highlights.
     */
    public static void highlightField(ValidationException error, Map<String, ? extends Control> fields) {
        fields.values().forEach(field -> field.getStyleClass().remove(ERROR_STYLE));
        Control field = fields.get(error.getField());
        if (field != null) {
            field.getStyleClass().add(ERROR_STYLE);
            field.requestFocus();
        }
    }

    /** Removes every validation highlight, after a successful save. */
    public static void clearHighlights(Map<String, ? extends Control> fields) {
        fields.values().forEach(field -> field.getStyleClass().remove(ERROR_STYLE));
    }

    /**
     * Opens a screen in its own modal window and waits until it closes. setup receives the screen's
     * controller before the window shows, for example to pass in the event being edited.
     */
    public static <C> void openWindow(AppContext context, Node owner, String screen, String title,
                                      Consumer<C> setup) {
        FXMLLoader loader = context.loader(screen);
        Parent root;
        try {
            root = loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load the " + screen + " screen", e);
        }
        setup.accept(loader.getController());
        Stage window = new Stage();
        window.initOwner(owner.getScene().getWindow());
        window.initModality(Modality.WINDOW_MODAL);
        window.setTitle(title);
        Scene scene = new Scene(root);
        scene.getStylesheets().add(Dialogs.class.getResource(AppContext.STYLESHEET).toExternalForm());
        window.setScene(scene);
        window.showAndWait();
    }

    /** Closes the window that holds this node; used by dialog Save and Cancel buttons. */
    public static void close(Node anyNodeInWindow) {
        ((Stage) anyNodeInWindow.getScene().getWindow()).close();
    }

    /** "Prop Making 101 — 2026-10-09 10:00–11:00", for lists of events in messages. */
    public static String describe(Event event) {
        return event.getName() + " — " + event.getDate() + " " + event.getStartTime() + "–" + event.getEndTime();
    }
}
