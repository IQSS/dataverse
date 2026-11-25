package edu.harvard.iq.dataverse.dataverse.featured;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertThrows;

class DataverseFeaturedItemServiceBeanTest {

    @Test
    void rejectsPathTraversalBeforeWritingAnImage() {
        DataverseFeaturedItemServiceBean service = new DataverseFeaturedItemServiceBean();

        assertThrows(DataverseFeaturedItemServiceBean.InvalidImageFileException.class,
                () -> service.saveDataverseFeaturedItemImageFile(new ByteArrayInputStream(new byte[0]), "../../logos/poc.png", 1L));
    }

    @Test
    void rejectsExecutableImageExtensionBeforeWritingAnImage() {
        DataverseFeaturedItemServiceBean service = new DataverseFeaturedItemServiceBean();

        assertThrows(DataverseFeaturedItemServiceBean.InvalidImageFileException.class,
                () -> service.saveDataverseFeaturedItemImageFile(new ByteArrayInputStream(new byte[0]), "poc.jsp", 1L));
    }
}
