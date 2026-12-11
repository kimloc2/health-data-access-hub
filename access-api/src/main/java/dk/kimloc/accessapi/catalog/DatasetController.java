package dk.kimloc.accessapi.catalog;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The small local catalogue is read directly from its authoritative table.
@RestController
public class DatasetController {

    private final JdbcTemplate jdbc;

    public DatasetController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/datasets")
    public List<DatasetResponse> datasets() {
        // Stable ordering makes the result predictable. The demo catalogue is bounded.
        return jdbc.query("SELECT id, name, spoke FROM dataset ORDER BY id LIMIT 100",
                (row, rowNumber) -> new DatasetResponse(
                        row.getString("id"), row.getString("name"), row.getString("spoke")));
    }
}
