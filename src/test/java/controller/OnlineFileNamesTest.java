package controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

import dataverse.DataverseConnection;
import dataverse.DataverseFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpSession;
import zenodo.ZenodoConnection;
import zenodo.ZenodoFile;

/**
 * Loading a file from Zenodo or Dataverse: the dataset of the session is the file that was downloaded, under the
 * name it has on the disk, and nothing else. No connection is made: the two connectors are replaced.
 */
class OnlineFileNamesTest {

    enum Service { ZENODO, DATAVERSE }

    @TempDir
    Path root;

    private String storageRoot;
    private String desktopRoot;
    private MockedStatic<ZenodoConnection> zenodo;
    private MockedStatic<DataverseConnection> dataverse;
    private final MockHttpSession session = new MockHttpSession();
    private final AppCon app = new AppCon();
    private Path folder;
    private boolean fails;
    private final List<String> downloads = new ArrayList<>();

    @BeforeEach
    void start() {
        storageRoot = AppCon.storageRoot;
        desktopRoot = AppCon.desktopRoot;
        AppCon.desktopRoot = root.toString();
        AppCon.storageRoot = root.resolve("amnesiaResults").toString();
        folder = root.resolve("amnesiaResults").resolve(session.getId());
        zenodo = mockStatic(ZenodoConnection.class);
        zenodo.when(() -> ZenodoConnection.downloadFile(any(), anyString(), anyString())).thenAnswer(i -> {
            return write(i.getArgument(0, ZenodoFile.class).getFileName(), Path.of(i.getArgument(1, String.class)));
        });
        dataverse = mockStatic(DataverseConnection.class);
        dataverse.when(() -> DataverseConnection.downloadFile(anyString(), anyString(), anyString(), any())).thenAnswer(i -> {
            String name = i.getArgument(3, DataverseFile.class).getFileName();
            return write(name, amnesia.security.SafeFiles.resolve(i.getArgument(2, String.class), name).toPath());
        });
    }

    private Object write(String name, Path target) throws IOException {
        downloads.add(name);
        if (fails) {
            throw new IOException("Connection failed");
        }
        Files.writeString(target, "name,age\nfrom " + name + ",1\n");
        return true;
    }

    @AfterEach
    void stop() {
        zenodo.close();
        dataverse.close();
        AppCon.storageRoot = storageRoot;
        AppCon.desktopRoot = desktopRoot;
    }

    private void listed(String... names) {
        Map<Integer, ZenodoFile> z = new HashMap<>();
        List<DataverseFile> d = new ArrayList<>();
        Arrays.stream(names).forEach(n -> {
            z.put(z.size(), new ZenodoFile(n, "title", 3, "https://x", "", "", "", ""));
            d.add(new DataverseFile(new JSONObject(Map.of("id", 7L, "filename", n, "contentType", "text/csv", "filesize", 3L)), new JSONArray()));
        });
        session.setAttribute("zenodofiles", z);
        session.setAttribute("dataversefiles", d);
    }

    private void load(Service s, String name) throws IOException {
        if (s == Service.ZENODO) {
            app.loadzenodofile(session, name, "title", "token");
        } else {
            app.loaddataversefile(session, name, "text/csv", "3 B", "token", "https://x/");
        }
    }

    private void uploadedBefore() throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("earlier.csv"), "name,age\nEARLIER,1\n");
        session.setAttribute("inputpath", folder.toString());
        session.setAttribute("filename", "earlier.csv");
    }

    /** What the next step reads: the first lines of the dataset. */
    private String shown() throws IOException {
        return String.join("\n", Arrays.stream(app.getExampleDataSet(session)).filter(l -> l != null).toList());
    }

    @ParameterizedTest
    @EnumSource
    void theFileThatWasChosen(Service s) throws IOException {
        listed("a.csv", "b.csv", "c.csv");
        load(s, "b.csv");
        assertEquals("b.csv", session.getAttribute("filename"));
        assertEquals("name,age\nfrom b.csv,1", shown());
        assertEquals(List.of("b.csv"), downloads);
    }

    @ParameterizedTest
    @EnumSource
    void alsoAfterAnotherDataset(Service s) throws IOException {
        uploadedBefore();
        listed("a.csv", "b.csv");
        load(s, "a.csv");
        assertEquals("name,age\nfrom a.csv,1", shown());
        load(s, "b.csv");
        assertEquals("name,age\nfrom b.csv,1", shown());
    }

    @ParameterizedTest
    @EnumSource
    void theNameOnTheDisk(Service s) throws IOException {
        for (String name : List.of("a:b.csv", "../up.csv", "dir\\x.csv", "what?.csv", "\u03a0\u03cc\u03bb\u03b7.csv")) {
            listed("other.csv", name);
            load(s, name);
            String stored = (String) session.getAttribute("filename");
            assertEquals(folder, folder.resolve(stored).toAbsolutePath().normalize().getParent(), name);
            assertTrue(Files.exists(folder.resolve(stored)), name);
            assertEquals("name,age\nfrom " + name + ",1", shown());
        }
    }

    /** Only names of the list: neither a file of the computer, nor the last file instead of the one that is missing. */
    @ParameterizedTest
    @EnumSource
    void nothingThatIsNotInTheList(Service s) throws IOException {
        Files.writeString(root.resolve("secret.csv"), "SECRET,1\n");
        for (boolean before : new boolean[] {false, true}) {
            session.clearAttributes();
            if (before) {
                uploadedBefore();
            }
            listed("a.csv", "b.csv");
            for (String name : List.of("missing.csv", "../../secret.csv", "..\\..\\secret.csv", "")) {
                assertThrows(IOException.class, () -> load(s, name), name);
                assertNull(session.getAttribute("filename"), name);
            }
            session.removeAttribute("zenodofiles");
            session.removeAttribute("dataversefiles");
            assertThrows(IOException.class, () -> load(s, "../../secret.csv"));
            assertNull(session.getAttribute("filename"));
        }
        assertEquals(List.of(), downloads);
    }

    @Test
    void theTitleAndTheTypeCountToo() {
        listed("a.csv");
        assertThrows(IOException.class, () -> app.loadzenodofile(session, "a.csv", "another title", "token"));
        assertThrows(IOException.class, () -> app.loaddataversefile(session, "a.csv", "image/png", "3 B", "token", "https://x"));
        assertThrows(IOException.class, () -> app.loaddataversefile(session, "a.csv", "text/csv", "4 B", "token", "https://x"));
        assertEquals(List.of(), downloads);
    }

    /** A failed download must not leave the earlier dataset in its place. */
    @ParameterizedTest
    @EnumSource
    void aFailedDownload(Service s) throws IOException {
        uploadedBefore();
        listed("earlier.csv");
        fails = true;
        assertThrows(IOException.class, () -> load(s, "earlier.csv"));
        assertNull(session.getAttribute("filename"));
    }

    /** A name of the remote server that cannot be a file. */
    @ParameterizedTest
    @EnumSource
    void aNameThatCannotBeUsed(Service s) throws IOException {
        for (String name : List.of("..", "///", "???")) {
            uploadedBefore();
            listed(name);
            assertThrows(IllegalArgumentException.class, () -> load(s, name), name);
            assertNull(session.getAttribute("filename"), name);
        }
        assertFalse(Files.exists(root.resolve("amnesiaResults").resolve("..csv")));
    }
}
