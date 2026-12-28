package edu.harvard.iq.dataverse.dataaccess;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

public class DataFileZipperTest {

    @Test
    public void finalizeZipStream_adds_warnings_file_when_there_are_warnings() throws IOException {
        var out = new ByteArrayOutputStream();
        var zipper = new DataFileZipper(out);
        zipper.addToManifest("file1.txt (text/plain) 10 bytes.\r\n");
        zipper.addToWarnings("folder/erased.txt IS ERASED AND CANNOT BE DOWNLOADED\r\n");

        zipper.finalizeZipStream();

        var entries = readZip(out.toByteArray());
        assertThat(entries).containsOnlyKeys("WARNINGS.TXT", "MANIFEST.TXT");
        assertThat(entries.get("WARNINGS.TXT")).isEqualTo("folder/erased.txt IS ERASED AND CANNOT BE DOWNLOADED\r\n");
        assertThat(entries.get("MANIFEST.TXT")).isEqualTo("file1.txt (text/plain) 10 bytes.\r\n");
    }

    @Test
    public void finalizeZipStream_does_not_add_warnings_file_when_there_are_no_warnings() throws IOException {
        var out = new ByteArrayOutputStream();
        var zipper = new DataFileZipper(out);
        zipper.addToManifest("file1.txt (text/plain) 10 bytes.\r\n");

        zipper.finalizeZipStream();

        assertThat(readZip(out.toByteArray())).containsOnlyKeys("MANIFEST.TXT");
    }

    @Test
    public void setFileWarnings_replaces_warnings() throws IOException {
        var out = new ByteArrayOutputStream();
        var zipper = new DataFileZipper(out);
        zipper.addToWarnings("old warning\r\n");
        zipper.setFileWarnings("a.txt IS ERASED AND CANNOT BE DOWNLOADED\r\n");

        zipper.finalizeZipStream();

        assertThat(readZip(out.toByteArray())).containsEntry("WARNINGS.TXT", "a.txt IS ERASED AND CANNOT BE DOWNLOADED\r\n");
    }

    private Map<String, String> readZip(byte[] bytes) throws IOException {
        var entries = new LinkedHashMap<String, String>();
        try (var zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }
}
