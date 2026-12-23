/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import java.io.IOException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Short, stable messages for failures shown in the UI. Keep exception detail in logs. */
final class TidalUserError {
    private static final Logger LOGGER = LoggerFactory.getLogger("Tidal Errors");

    private TidalUserError() {}

    static String message(Throwable failure) {
        Throwable cause = rootCause(failure);
        if (cause instanceof CancellationException) return "Request cancelled.";
        if (cause instanceof TidalSocialsClient.BackendException backend) {
            LOGGER.warn("User-visible backend failure: code={} status={} requestId={}",
                    backend.code(), backend.statusCode(), backend.requestId());
            return switch (backend.code()) {
                case "auth_required" -> "Your session expired. Sign in again and retry.";
                case "permission_denied" ->
                        "Your account doesn't have permission to do this.";
                case "user_not_found" -> "No account was found with that username.";
                case "username_not_unique" -> "That username matches more than one account.";
                case "friend_requests_disabled" ->
                        "This person isn't accepting friend requests.";
                case "already_friends" -> "You're already friends with this person.";
                case "blocked" -> "This action isn't allowed by the user's privacy settings.";
                case "not_friends" -> "You can message friends only.";
                case "content_rejected" -> "This message couldn't be sent. Please edit it and retry.";
                case "rate_limited" -> "Too many requests. Wait a moment and retry.";
                case "request_timeout", "network_unavailable" ->
                        "Connection unavailable. Check your internet connection and retry.";
                case "invalid_response", "catalog_unavailable" ->
                        "We couldn't read the service response. Please try again.";
                case "invalid_asset_url", "preview_unavailable" ->
                        "This preview is temporarily unavailable. Please try again later.";
                default -> backend.statusCode() == 401
                        ? "Your session expired. Sign in again and retry."
                        : backend.statusCode() == 403
                        ? "Your account doesn't have permission to do this."
                        : "This feature is temporarily unavailable. Please try again later.";
            };
        }
        if (cause instanceof TimeoutException || cause instanceof IOException
                || cause instanceof ConnectException || cause instanceof UnknownHostException) {
            LOGGER.warn("User-visible request failed: type={}", cause.getClass().getSimpleName());
            return "Connection unavailable. Check your internet connection and retry.";
        }
        if (cause instanceof SecurityException) {
            LOGGER.warn("User-visible permission failure: type={}",
                    cause.getClass().getSimpleName());
            return "Your account doesn't have permission to do this.";
        }
        if (cause instanceof IllegalArgumentException) {
            LOGGER.warn("User-visible malformed-response failure: type={}",
                    cause.getClass().getSimpleName());
            return "We couldn't read the service response. Please try again.";
        }
        LOGGER.warn("User-visible service failure: type={}",
                cause == null ? "unknown" : cause.getClass().getSimpleName());
        return "This feature is temporarily unavailable. Please try again later.";
    }

    private static Throwable rootCause(Throwable failure) {
        Throwable cause = failure;
        while (cause != null && cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }
}
