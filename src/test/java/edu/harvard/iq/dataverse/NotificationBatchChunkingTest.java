package edu.harvard.iq.dataverse;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationBatchChunkingTest {

    @Mock
    private EntityManager em;

    @InjectMocks
    private DvObjectServiceBean dvObjectService;

    @InjectMocks
    private DataFileServiceBean dataFileService;

    @InjectMocks
    private DatasetVersionServiceBean datasetVersionService;

    @Test
    @SuppressWarnings("unchecked")
    void findDvObjectsByIds_chunksLargeIdLists() {
        List<Long> ids = rangeIds(DvObjectServiceBean.IN_CLAUSE_BATCH_SIZE * 2 + 5);
        TypedQuery<DvObject> query = mock(TypedQuery.class);
        ArgumentCaptor<String> jpqlCaptor = ArgumentCaptor.forClass(String.class);
        when(em.createQuery(jpqlCaptor.capture(), eq(DvObject.class))).thenReturn(query);
        when(query.setParameter(eq("ids"), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());

        dvObjectService.findDvObjectsByIds(ids);

        ArgumentCaptor<List<Long>> captor = ArgumentCaptor.forClass(List.class);
        verify(query, times(3)).setParameter(eq("ids"), captor.capture());
        assertEquals(DvObjectServiceBean.IN_CLAUSE_BATCH_SIZE, captor.getAllValues().get(0).size());
        assertEquals(DvObjectServiceBean.IN_CLAUSE_BATCH_SIZE, captor.getAllValues().get(1).size());
        assertEquals(5, captor.getAllValues().get(2).size());
        jpqlCaptor.getAllValues().forEach(q -> assertFalse(q.contains("storageQuota")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findFilesByIds_chunksLargeIdLists() {
        List<Long> ids = rangeIds(DataFileServiceBean.IN_CLAUSE_BATCH_SIZE + 7);
        TypedQuery<DataFile> query = mock(TypedQuery.class);
        ArgumentCaptor<String> jpqlCaptor = ArgumentCaptor.forClass(String.class);
        when(em.createQuery(jpqlCaptor.capture(), eq(DataFile.class))).thenReturn(query);
        when(query.setParameter(eq("ids"), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());

        dataFileService.findFilesByIds(ids);

        ArgumentCaptor<List<Long>> captor = ArgumentCaptor.forClass(List.class);
        verify(query, times(2)).setParameter(eq("ids"), captor.capture());
        assertEquals(DataFileServiceBean.IN_CLAUSE_BATCH_SIZE, captor.getAllValues().get(0).size());
        assertEquals(7, captor.getAllValues().get(1).size());
        jpqlCaptor.getAllValues().forEach(q -> assertFalse(q.contains("storageQuota")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findVersionsByIds_chunksLargeIdLists() {
        List<Long> ids = rangeIds(DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE + 3);
        TypedQuery<DatasetVersion> query = mock(TypedQuery.class);
        ArgumentCaptor<String> jpqlCaptor = ArgumentCaptor.forClass(String.class);
        when(em.createQuery(jpqlCaptor.capture(), eq(DatasetVersion.class))).thenReturn(query);
        when(query.setParameter(eq("ids"), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());

        datasetVersionService.findVersionsByIds(ids);

        ArgumentCaptor<List<Long>> captor = ArgumentCaptor.forClass(List.class);
        verify(query, times(2)).setParameter(eq("ids"), captor.capture());
        assertEquals(DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE, captor.getAllValues().get(0).size());
        assertEquals(3, captor.getAllValues().get(1).size());
        jpqlCaptor.getAllValues().forEach(q -> assertFalse(q.contains("storageQuota")));
    }

    private static List<Long> rangeIds(int count) {
        List<Long> ids = new ArrayList<>(count);
        for (long i = 1; i <= count; i++) {
            ids.add(i);
        }
        return ids;
    }
}
