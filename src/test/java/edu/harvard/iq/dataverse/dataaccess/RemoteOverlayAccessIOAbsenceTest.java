package edu.harvard.iq.dataverse.dataaccess;

import edu.harvard.iq.dataverse.DvObject;
import org.apache.http.HttpVersion;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.message.BasicStatusLine;
import org.apache.http.protocol.HttpContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RemoteOverlayAccessIOAbsenceTest {

    private static final String DRIVER = "absencetest";
    private static final String BASE_DRIVER = "absencetestbase";

    @TempDir
    Path storageDir;
    private Map<String, String> properties;
    private final CloseableHttpClient client = mock(CloseableHttpClient.class);
    private final CloseableHttpResponse response = mock(CloseableHttpResponse.class);

    @BeforeEach
    void setUp() {
        properties = Map.of(
                "dataverse.files." + BASE_DRIVER + ".type", "file",
                "dataverse.files." + BASE_DRIVER + ".directory", storageDir.toString(),
                "dataverse.files." + DRIVER + ".type", "remote",
                "dataverse.files." + DRIVER + ".base-store", BASE_DRIVER,
                "dataverse.files." + DRIVER + ".base-url", "https://example.org/data");
        properties.forEach(System::setProperty);
    }

    @AfterEach
    void tearDown() {
        properties.keySet().forEach(System::clearProperty);
    }

    private StorageIO<DvObject> storageIO() throws IOException {
        return new RemoteOverlayAccessIO<>("1234-5678//path/to/file", DRIVER) {
            @Override
            public CloseableHttpClient getSharedHttpClient() {
                return client;
            }
        };
    }

    private void storeAnswers(int status) throws IOException {
        when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, status, ""));
        when(client.execute(any(HttpUriRequest.class), any(HttpContext.class))).thenReturn(response);
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 410})
    void absence_is_confirmed_if_the_store_says_so(int status) throws IOException {
        storeAnswers(status);
        assertTrue(storageIO().isConfirmedAbsent());
        verify(response).close();
    }

    @Test
    void absence_is_not_confirmed_if_the_file_exists() throws IOException {
        storeAnswers(200);
        assertFalse(storageIO().isConfirmedAbsent());
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 302, 400, 401, 403, 405, 429, 500, 503})
    void absence_cannot_be_determined_from_other_responses(int status) throws IOException {
        storeAnswers(status);
        StorageIO<DvObject> storageIO = storageIO();
        assertThrows(IOException.class, storageIO::isConfirmedAbsent);
        verify(response).close();
    }

    @Test
    void absence_cannot_be_determined_if_the_store_is_not_reachable() throws IOException {
        when(client.execute(any(HttpUriRequest.class), any(HttpContext.class))).thenThrow(new ConnectException("simulated"));
        StorageIO<DvObject> storageIO = storageIO();
        assertThrows(IOException.class, storageIO::isConfirmedAbsent);
    }

    @Test
    void absence_cannot_be_determined_by_drivers_that_do_not_support_it() throws IOException {
        StorageIO<DvObject> storageIO = DataAccess.getDirectStorageIO(BASE_DRIVER + "://" + storageDir.resolve("no-such-file"));
        assertThrows(IOException.class, storageIO::isConfirmedAbsent);
    }
}
