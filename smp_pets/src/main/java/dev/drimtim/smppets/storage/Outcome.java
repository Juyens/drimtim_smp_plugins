package dev.drimtim.smppets.storage;

/** What happened with a change, and the player's data after it. */
public record Outcome(Status status, OwnerData data) {

    public enum Status {
        SUCCESS,
        NOT_ENOUGH_FRAGMENTS,
        /** Someone else got there first, such as a double click. */
        OUTDATED
    }
}
