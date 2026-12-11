package dk.kimloc.accessapi.application;

import java.util.List;

// Expose the fixed limit and whether further records exist; pagination follows later.
public record ApplicationList(List<ApplicationDetails> items, int limit, boolean truncated) {
}
