package eventforge.ui;

import eventforge.model.Attendee;
import eventforge.model.BadgeType;
import eventforge.model.EventAttendance;
import eventforge.model.ReportType;
import eventforge.model.RoomUtilization;
import eventforge.service.InputValidator;
import eventforge.service.ReportService;
import eventforge.service.ValidationException;
import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

/**
 * The Administrative Dashboard (UC-8). Organizer only. Each report runs on a background JavaFX Task, so the
 * window stays responsive while it builds (NFR-1), then shows in one table and can be exported to CSV.
 */
public class ReportsController {
    private final AppContext context;
    private Report shown;                    // the last report run, for Export

    @FXML private ComboBox<ReportType> reportType;
    @FXML private TextField from;
    @FXML private TextField to;
    @FXML private ComboBox<String> badgeFilter;
    @FXML private TextField eventFilter;
    @FXML private Button run;
    @FXML private Button export;
    @FXML private Label status;
    @FXML private TableView<List<String>> table;

    /** A finished report: which type it was, its typed rows for export, and the same rows as text for display. */
    private record Report(ReportType type, List<?> rows, List<String> header, List<List<String>> text) { }

    public ReportsController(AppContext context) {
        this.context = context;
    }

    @FXML
    private void initialize() {
        reportType.getItems().setAll(ReportType.values());
        reportType.setConverter(new StringConverter<>() {      // "Event attendance", not EVENT_ATTENDANCE
            @Override
            public String toString(ReportType type) {
                return type == null ? "" : switch (type) {
                    case ATTENDEE_LIST -> "Attendee list";
                    case EVENT_ATTENDANCE -> "Event attendance";
                    case ROOM_UTILIZATION -> "Room utilization";
                };
            }

            @Override
            public ReportType fromString(String text) {
                return null;                                    // the drop-down is not editable
            }
        });
        reportType.setValue(ReportType.EVENT_ATTENDANCE);
        badgeFilter.getItems().add("All badge types");
        for (BadgeType type : BadgeType.values()) {
            badgeFilter.getItems().add(type.name());
        }
        badgeFilter.setValue("All badge types");
        reportType.valueProperty().addListener((obs, old, type) -> updateFilters(type));
        updateFilters(reportType.getValue());
        export.setDisable(true);
    }

    /** Reads the filters, then builds the report on a background thread (UC-8 steps 2–4). */
    @FXML
    private void onRun() {
        Map<String, TextField> fields = Map.of("from", from, "to", to, "eventId", eventFilter);
        ReportType type = reportType.getValue();
        LocalDate start;
        LocalDate end;
        Integer eventId;
        BadgeType badge;
        try {
            boolean needsDates = type != ReportType.ATTENDEE_LIST;
            start = needsDates ? InputValidator.parseDate("from", from.getText()) : null;
            end = needsDates ? InputValidator.parseDate("to", to.getText()) : null;
            eventId = eventFilter.getText().isBlank() ? null
                    : InputValidator.parsePositiveInt("eventId", eventFilter.getText());
            badge = badgeFilter.getValue() == null || badgeFilter.getValue().startsWith("All") ? null
                    : BadgeType.valueOf(badgeFilter.getValue());
            Dialogs.clearHighlights(fields);
        } catch (ValidationException e) {
            Dialogs.highlightField(e, fields);
            Dialogs.showError("Please check the filters", e);
            return;
        }

        ReportService reports = context.reports();
        Task<Report> task = new Task<>() {
            @Override
            protected Report call() {
                return switch (type) {
                    case ATTENDEE_LIST -> {
                        List<Attendee> rows = reports.attendeeList(context.conventionId(), badge);
                        yield new Report(type, rows, ReportService.ATTENDEE_HEADER,
                                rows.stream().map(ReportService::attendeeRow).toList());
                    }
                    case EVENT_ATTENDANCE -> {
                        List<EventAttendance> rows = reports.eventAttendance(start, end, eventId);
                        yield new Report(type, rows, EventAttendance.csvHeader(),
                                rows.stream().map(EventAttendance::toCsvRow).toList());
                    }
                    case ROOM_UTILIZATION -> {
                        List<RoomUtilization> rows = reports.roomUtilization(start, end);
                        yield new Report(type, rows, RoomUtilization.csvHeader(),
                                rows.stream().map(RoomUtilization::toCsvRow).toList());
                    }
                };
            }
        };
        task.setOnSucceeded(e -> showReport(task.getValue()));
        task.setOnFailed(e -> {
            run.setDisable(false);
            status.setText("");
            Throwable error = task.getException();
            if (error instanceof ValidationException invalid) {
                Dialogs.highlightField(invalid, fields);
            }
            Dialogs.showError("Could not run the report", error);
        });
        run.setDisable(true);
        export.setDisable(true);
        status.setText("Running…");
        Thread worker = new Thread(task, "report");
        worker.setDaemon(true);                 // never keeps the application open
        worker.start();
    }

    /** Saves the shown report as a CSV file chosen by the user (UC-8 step 5). */
    @FXML
    @SuppressWarnings("unchecked")
    private void onExport() {
        if (shown == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export report");
        chooser.setInitialFileName(shown.type().name().toLowerCase().replace('_', '-') + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        File file = chooser.showSaveDialog(table.getScene().getWindow());
        if (file == null) {
            return;                             // the user cancelled
        }
        Path path = file.toPath();
        try {
            switch (shown.type()) {
                case ATTENDEE_LIST -> context.reports().exportAttendeeList((List<Attendee>) shown.rows(), path);
                case EVENT_ATTENDANCE ->
                        context.reports().exportEventAttendance((List<EventAttendance>) shown.rows(), path);
                case ROOM_UTILIZATION ->
                        context.reports().exportRoomUtilization((List<RoomUtilization>) shown.rows(), path);
            }
            status.setText("Exported to " + path.getFileName() + ".");
        } catch (RuntimeException e) {
            Dialogs.showError("Could not export the report", e);
        }
    }

    /** Rebuilds the table's columns from the report's header and shows its rows. */
    private void showReport(Report report) {
        run.setDisable(false);
        shown = report;
        table.getColumns().clear();
        for (int i = 0; i < report.header().size(); i++) {
            int column = i;
            TableColumn<List<String>, String> col = new TableColumn<>(report.header().get(i));
            col.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().get(column)));
            table.getColumns().add(col);
        }
        table.getItems().setAll(report.text());
        export.setDisable(report.text().isEmpty());
        status.setText(report.text().isEmpty() ? "No data matches these filters." : report.text().size() + " rows.");
    }

    /** Shows only the filters that apply to the chosen report. */
    private void updateFilters(ReportType type) {
        boolean dates = type != ReportType.ATTENDEE_LIST;
        from.setDisable(!dates);
        to.setDisable(!dates);
        badgeFilter.setDisable(type != ReportType.ATTENDEE_LIST);
        eventFilter.setDisable(type != ReportType.EVENT_ATTENDANCE);
    }
}
