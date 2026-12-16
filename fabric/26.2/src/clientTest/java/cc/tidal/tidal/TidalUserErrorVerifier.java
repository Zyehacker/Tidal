/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 */

package cc.tidal.tidal;

import java.io.IOException;
import java.util.concurrent.CancellationException;

public final class TidalUserErrorVerifier {
    private TidalUserErrorVerifier() {}

    public static void main(String[] args) {
        require(TidalUserError.message(new TidalSocialsClient.BackendException(
                        "auth_required", 401)).contains("Sign in again"),
                "Authentication failures need an actionable message");
        require(TidalUserError.message(new TidalSocialsClient.BackendException(
                        "permission_denied", 403)).contains("permission"),
                "Permission failures need a distinct message");
        require(TidalUserError.message(new IOException("Bearer secret-token"))
                        .contains("Check your internet connection")
                        && !TidalUserError.message(new IOException("Bearer secret-token"))
                        .contains("secret-token"),
                "Network errors exposed technical or sensitive details");
        require(TidalUserError.message(new TidalSocialsClient.BackendException(
                        "invalid_response", 502)).contains("read the service response"),
                "Malformed responses need a distinct message");
        require(TidalUserError.message(new TidalSocialsClient.BackendException(
                        "backend_failure", 503)).contains("temporarily unavailable"),
                "Server errors need an actionable retry message");
        require(TidalUserError.message(new CancellationException())
                        .equals("Request cancelled."),
                "Cancelled requests need a harmless result without a service error");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
