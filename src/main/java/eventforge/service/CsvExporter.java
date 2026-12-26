package eventforge.service;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/** Writes report rows as CSV with the standard library (Design §3.1, UC-8 export). UTF-8, comma separated. */
public class CsvExporter {

    /**
     * Writes a header line, then one line per row. A value containing a comma, quote or line break is wrapped in
     * double quotes, with inner quotes doubled (RFC 4180), so names like "Lee, Sam" stay in one column.
     * Lines end with CRLF, as RFC 4180 and Excel expect. A write error becomes UncheckedIOException.
     */
    public void write(Path file, List<String> header, List<List<String>> rows) {
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            out.write(formatLine(header));
            out.write("\r\n");
            for (List<String> row : rows) {
                out.write(formatLine(row));
                out.write("\r\n");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + file, e);
        }
    }

    /** Formats one line of CSV, applying the quoting rule above. Does not add the line break. */
    public String formatLine(List<String> values) {
        return values.stream().map(CsvExporter::quote).collect(Collectors.joining(","));
    }

    /** Quotes one value if it needs it; null is written as an empty value. */
    private static String quote(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.contains(",") || value.contains("\"")
                || value.contains("\n") || value.contains("\r");
        return needsQuotes ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
    }
}
