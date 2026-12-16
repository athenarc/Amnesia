package amnesia.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Switch for the features that contact the internet (Zenodo, Dataverse).
 *
 * <p>Desktop editions ship with it off so that Amnesia never opens a network connection on its
 * own (offline and secure environments). Set {@code amnesia.online-services.enabled=true}
 * to allow them.</p>
 */
@Component
public class OnlineServices {

    /** The message is for the user. */
    public static class TurnedOffException extends IllegalStateException {
        TurnedOffException() {
            super("Online services (Zenodo, Dataverse) are turned off: Amnesia does not connect to the internet."
                    + " You can allow them in the menu, Settings.");
        }
    }

    private static volatile boolean enabled = false;

    public OnlineServices(@Value("${amnesia.online-services.enabled:false}") boolean enabled) {
        OnlineServices.enabled = enabled;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /** Called before any request to Zenodo or Dataverse. */
    public static void ensureEnabled() {
        if (!enabled) {
            throw new TurnedOffException();
        }
    }
}
