package edu.harvard.iq.dataverse.dataverse.featured;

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
}
