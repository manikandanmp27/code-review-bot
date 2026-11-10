package com.reviewbot.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FindingRepository extends JpaRepository<Finding, Long> {

    List<Finding> findByReviewId(Long reviewId);

    Optional<Finding> findByGithubCommentId(Long githubCommentId);
}

