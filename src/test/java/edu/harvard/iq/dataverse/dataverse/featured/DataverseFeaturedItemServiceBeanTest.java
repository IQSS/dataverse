package edu.harvard.iq.dataverse.dataverse.featured;

import edu.harvard.iq.dataverse.settings.JvmSettings;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DataverseFeaturedItemServiceBeanTest {

    @Test
    void createsControlledImageNameFromFeaturedItemId() {
        assertEquals("featured-item-123.png", DataverseFeaturedItemServiceBean.getFeaturedItemImageFileName(123L));
    }

    @Test
    void requiresPersistedFeaturedItemIdForImageName() {
        assertThrows(IllegalArgumentException.class,
                () -> DataverseFeaturedItemServiceBean.getFeaturedItemImageFileName(null));
        assertThrows(IllegalArgumentException.class,
                () -> DataverseFeaturedItemServiceBean.getFeaturedItemImageFileName(0L));
    }

    @Test
    void rejectsOversizedImageWhileSpooling() {
        int configuredLimit = JvmSettings.FEATURED_ITEMS_IMAGE_MAXSIZE.lookup(Integer.class);
        CountingInputStream inputStream = new CountingInputStream(new byte[configuredLimit * 2], 4096);
        DataverseFeaturedItemServiceBean service = new DataverseFeaturedItemServiceBean();

        assertThrows(DataverseFeaturedItemServiceBean.InvalidImageFileException.class,
                () -> service.saveDataverseFeaturedItemImageFile(inputStream, 123L, 456L));

        assertTrue(inputStream.getBytesRead() < configuredLimit * 2);
    }

    private static class CountingInputStream extends ByteArrayInputStream {
        private final int maxReadSize;
        private int bytesRead;

        private CountingInputStream(byte[] content, int maxReadSize) {
            super(content);
            this.maxReadSize = maxReadSize;
        }

        @Override
        public synchronized int read(byte[] bytes, int offset, int length) {
            int read = super.read(bytes, offset, Math.min(length, maxReadSize));
            if (read > 0) {
                bytesRead += read;
            }
            return read;
        }

        private int getBytesRead() {
            return bytesRead;
        }
    }
}
