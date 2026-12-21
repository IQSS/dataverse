package edu.harvard.iq.dataverse.engine.command.impl;

import jakarta.persistence.EntityManager;
import java.util.List;

final class FileTermsCleanup {
    private static final int BATCH_SIZE = 500;

    private FileTermsCleanup() {
    }

    /**
     * Returns the IDs of all TermsOfUseOrLicense entities referenced by FileMetadata for the given DatasetVersion.
     * @param em the EntityManager to use for the query
     * @param datasetId the ID of the DatasetVersion
     * @return a list of TermsOfUseOrLicense IDs
     */
    static List<Long> forDataset(EntityManager em, long datasetId) {
        return em.createQuery("""
                SELECT DISTINCT fm.termsOfUseOrLicense.id FROM FileMetadata fm
                WHERE fm.datasetVersion.dataset.id = :id AND fm.termsOfUseOrLicense IS NOT NULL
                """, Long.class).setParameter("id", datasetId).getResultList();
    }

    /**
     * Returns the IDs of all TermsOfUseOrLicense entities referenced by FileMetadata for the given DatasetVersion.
     * @param em the EntityManager to use for the query
     * @param versionId the ID of the DatasetVersion
     * @return a list of TermsOfUseOrLicense IDs
     */
    static List<Long> forVersion(EntityManager em, long versionId) {
        return em.createQuery("""
                SELECT DISTINCT fm.termsOfUseOrLicense.id FROM FileMetadata fm
                WHERE fm.datasetVersion.id = :id AND fm.termsOfUseOrLicense IS NOT NULL
                """, Long.class).setParameter("id", versionId).getResultList();
    }

    /**
     * Removes all TermsOfUseOrLicense entities with the given IDs that are not referenced
     * by any FileMetadata. File-specific terms are separate from dataset and template defaults.
     * @param em the EntityManager to use for the operation
     * @param ids the IDs of the TermsOfUseOrLicense entities to remove
     */
    static void removeUnreferenced(EntityManager em, List<Long> ids) {
        if (ids.isEmpty()) {
            return;
        }
        em.flush();
        for (int start = 0; start < ids.size(); start += BATCH_SIZE) {
            List<Long> batch = ids.subList(start, Math.min(start + BATCH_SIZE, ids.size()));
            em.createQuery("""
                    DELETE FROM TermsOfUseOrLicense t
                    WHERE t.id IN :ids
                      AND NOT EXISTS (SELECT fm.id FROM FileMetadata fm WHERE fm.termsOfUseOrLicense = t)
                    """).setParameter("ids", batch).executeUpdate();
        }
    }
}
