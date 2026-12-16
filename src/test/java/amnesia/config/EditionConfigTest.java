package amnesia.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

/** Guards the security-relevant defaults of each edition. */
class EditionConfigTest {

    private static Properties load(String name) throws Exception {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource(name));
    }

    @Test
    void desktopEditionsAreLockedToThisComputerAndOffline() throws Exception {
        Properties p = load("application-desktop.properties");
        assertEquals("127.0.0.1", p.getProperty("server.address"));
        assertEquals("true", p.getProperty("amnesia.security.local-only"));
        assertEquals("false", p.getProperty("amnesia.online-services.enabled"));
    }

    @Test
    void windowsAndLinuxUseTheDesktopSettings() throws Exception {
        Properties p = load("application.properties");
        assertEquals("desktop", p.getProperty("spring.profiles.group.windows"));
        assertEquals("desktop", p.getProperty("spring.profiles.group.linux"));
        assertEquals("never", p.getProperty("server.error.include-stacktrace"));
        assertEquals("strict", p.getProperty("server.servlet.session.cookie.same-site"));
    }

    @Test
    void editionIsSetByTheBuild() throws Exception {
        // Maven filters @amnesia.edition@; the default build is the windows edition.
        String edition = load("application.properties").getProperty("amnesia.edition");
        assertEquals(true, EditionSettings.EDITIONS.contains(edition), "unexpected edition " + edition);
    }
}
