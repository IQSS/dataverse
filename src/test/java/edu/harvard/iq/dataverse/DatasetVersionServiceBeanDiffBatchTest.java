package edu.harvard.iq.dataverse;

import edu.harvard.iq.dataverse.datavariable.VariableMetadata;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatasetVersionServiceBeanDiffBatchTest {

    @Mock
    private EntityManager em;

    @InjectMocks
    private DatasetVersionServiceBean sut;

    @Test
    void findFileMetadatasForDiff_emptyIds_executesNoQuery() {
        List<FileMetadata> result = sut.findFileMetadatasForDiff(1L, Collections.emptyList());
        assertTrue(result.isEmpty());
        verifyNoInteractions(em);
    }

    @Test
    @SuppressWarnings("unchecked")
    void findFileMetadatasForDiff_chunksLargeIdLists() {
        int totalIds = DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE * 2 + 250;
        List<Long> ids = new ArrayList<>(totalIds);
        for (long i = 1; i <= totalIds; i++) {
            ids.add(i);
        }

        TypedQuery<FileMetadata> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(FileMetadata.class))).thenReturn(query);
        when(query.setParameter(eq("versionId"), eq(42L))).thenReturn(query);
        when(query.setParameter(eq("datafileIds"), any())).thenReturn(query);
        FileMetadata fm = new FileMetadata();
        when(query.getResultList()).thenReturn(Collections.singletonList(fm));

        List<FileMetadata> result = sut.findFileMetadatasForDiff(42L, ids);

        assertEquals(3, result.size());
        ArgumentCaptor<List<Long>> chunkCaptor = ArgumentCaptor.forClass(List.class);
        verify(query, times(3)).setParameter(eq("datafileIds"), chunkCaptor.capture());
        List<List<Long>> chunks = chunkCaptor.getAllValues();
        assertEquals(DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE, chunks.get(0).size());
        assertEquals(DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE, chunks.get(1).size());
        assertEquals(250, chunks.get(2).size());
    }

    @Test
    @SuppressWarnings("unchecked")
    void preloadVariableMetadata_chunksLargeFileMetadataLists() {
        int count = DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE + 10;
        List<FileMetadata> newFiles = new ArrayList<>(count);
        for (long i = 1; i <= count; i++) {
            FileMetadata fm = new FileMetadata();
            fm.setId(i);
            newFiles.add(fm);
        }

        TypedQuery<VariableMetadata> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(VariableMetadata.class))).thenReturn(query);
        when(query.setParameter(eq("fmIds"), any())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());

        sut.preloadVariableMetadata(newFiles, Collections.emptyList());

        ArgumentCaptor<List<Long>> chunkCaptor = ArgumentCaptor.forClass(List.class);
        verify(query, times(2)).setParameter(eq("fmIds"), chunkCaptor.capture());
        List<List<Long>> chunks = chunkCaptor.getAllValues();
        assertEquals(DatasetVersionServiceBean.IN_CLAUSE_BATCH_SIZE, chunks.get(0).size());
        assertEquals(10, chunks.get(1).size());
        assertTrue(newFiles.get(0).getVariableMetadatas().isEmpty());
    }
}
