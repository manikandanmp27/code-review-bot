package com.reviewbot.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;

@Repository
public interface JobRepository extends JpaRepository<Job, Long> {

    @Query(
        value = "SELECT * FROM jobs WHERE status = 'PENDING' AND run_after <= CURRENT_TIMESTAMP ORDER BY created_at ASC LIMIT 1 FOR UPDATE SKIP LOCKED",
        nativeQuery = true
    )
    Optional<Job> claimNextPendingJob();

    @Modifying
    @Query("UPDATE Job j SET j.status = com.reviewbot.domain.JobStatus.PENDING, j.runAfter = :now, j.lastError = 'Worker lock timed out; reclaimed for retry', j.updatedAt = :now WHERE j.status = com.reviewbot.domain.JobStatus.PROCESSING AND j.updatedAt < :cutoff AND j.attempts < :maxAttempts")
    int reclaimStaleJobs(@Param("cutoff") Instant cutoff, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    @Modifying
    @Query("UPDATE Job j SET j.status = com.reviewbot.domain.JobStatus.FAILED, j.lastError = 'Worker lock timed out after max attempts', j.updatedAt = :now WHERE j.status = com.reviewbot.domain.JobStatus.PROCESSING AND j.updatedAt < :cutoff AND j.attempts >= :maxAttempts")
    int failTimedOutJobs(@Param("cutoff") Instant cutoff, @Param("maxAttempts") int maxAttempts, @Param("now") Instant now);

    boolean existsByRepositoryIdAndPrNumberAndHeadShaAndStatusIn(
        Long repositoryId,
        Integer prNumber,
        String headSha,
        Collection<JobStatus> statuses
    );
}
