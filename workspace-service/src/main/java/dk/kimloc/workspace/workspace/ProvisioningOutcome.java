package dk.kimloc.workspace.workspace;

// What happened when an ApplicationApproved event was handled
public enum ProvisioningOutcome {
    // A new workspace was created and a WorkspaceReady event saved in the outbox
    CREATED,
    // The same eventId was handled before: nothing was done (redelivery)
    DUPLICATE_EVENT,
    // A new eventId, but the application already has a workspace: nothing new created
    DUPLICATE_APPLICATION,
    // The approval had already expired when it arrived: stored as EXPIRED, no WorkspaceReady
    EXPIRED_ON_ARRIVAL
}
