package com.reviewbot.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RepositoryEntityRepository extends JpaRepository<RepositoryEntity, Long> {

    Optional<RepositoryEntity> findByGithubRepoId(Long githubRepoId);

    Optional<RepositoryEntity> findByFullName(String fullName);

    List<RepositoryEntity> findByInstallationId(Long installationId);
}

