package edu.harvard.iq.dataverse.engine.command.impl;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class FileTermsCleanupTest {
    @Test
    @SuppressWarnings("unchecked")
    void selectsTermsForTheSpecifiedDatasetOrVersion() {
        EntityManager em = mock(EntityManager.class);
        TypedQuery<Long> query = mock(TypedQuery.class);
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(query);
        when(query.setParameter(eq("id"), anyLong())).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(1L, 2L));

        assertEquals(List.of(1L, 2L), FileTermsCleanup.forDataset(em, 10));
        assertEquals(List.of(1L, 2L), FileTermsCleanup.forVersion(em, 20));
        ArgumentCaptor<String> jpql = ArgumentCaptor.forClass(String.class);
        verify(em, times(2)).createQuery(jpql.capture(), eq(Long.class));
        assertTrue(jpql.getAllValues().get(0).contains("fm.datasetVersion.dataset.id = :id"));
        assertTrue(jpql.getAllValues().get(1).contains("fm.datasetVersion.id = :id"));
        verify(query).setParameter("id", 10L);
        verify(query).setParameter("id", 20L);
    }

    @Test
    void flushesBeforeDeletingInBatchesWithReferenceChecks() {
        EntityManager em = mock(EntityManager.class);
        Query query = mock(Query.class);
        when(em.createQuery(anyString())).thenReturn(query);
        when(query.setParameter(eq("ids"), anyList())).thenReturn(query);
        List<Long> ids = LongStream.rangeClosed(1, 501).boxed().toList();

        FileTermsCleanup.removeUnreferenced(em, ids);

        InOrder order = inOrder(em, query);
        order.verify(em).flush();
        order.verify(em).createQuery(anyString());
        order.verify(query).setParameter("ids", ids.subList(0, 500));
        order.verify(query).executeUpdate();
        order.verify(em).createQuery(anyString());
        order.verify(query).setParameter("ids", ids.subList(500, 501));
        order.verify(query).executeUpdate();
        ArgumentCaptor<String> jpql = ArgumentCaptor.forClass(String.class);
        verify(em, times(2)).createQuery(jpql.capture());
        String delete = jpql.getValue();
        assertTrue(delete.contains("NOT EXISTS (SELECT fm.id FROM FileMetadata"));
    }

    @Test
    void doesNothingWithoutCandidates() {
        EntityManager em = mock(EntityManager.class);
        FileTermsCleanup.removeUnreferenced(em, List.of());
        verifyNoInteractions(em);
    }
}
