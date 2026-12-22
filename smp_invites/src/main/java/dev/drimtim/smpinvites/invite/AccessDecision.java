package dev.drimtim.smpinvites.invite;

import org.jspecify.annotations.Nullable;

/**
 * Whether a name may enter the server.
 *
 * @param expectedName the registered spelling, only present for {@link Status#WRONG_CASE}
 */
public record AccessDecision(Status status, @Nullable String expectedName) {

    public enum Status {
        ALLOWED,
        NOT_INVITED,
        WRONG_CASE
    }

    static final AccessDecision ALLOWED = new AccessDecision(Status.ALLOWED, null);
    static final AccessDecision NOT_INVITED = new AccessDecision(Status.NOT_INVITED, null);

    static AccessDecision wrongCase(String expectedName) {
        return new AccessDecision(Status.WRONG_CASE, expectedName);
    }

    public boolean isAllowed() {
        return status == Status.ALLOWED;
    }
}
