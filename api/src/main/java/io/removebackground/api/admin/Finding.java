package io.removebackground.api.admin;

/** Something an admin should look at. User and subscription are null where there is none. */
public record Finding(String type, String userId, String email, String subscriptionId, String detail) {
}
