package dk.kimloc.workspace.event;

// A permanent error: the event itself is wrong (bad JSON, missing field, broken rule).
// Retrying can never fix it, so the error handler sends it straight to the dead letter topic.
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }
}
