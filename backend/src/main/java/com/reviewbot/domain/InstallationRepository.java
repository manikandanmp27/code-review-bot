package com.reviewbot.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface InstallationRepository extends JpaRepository<Installation, Long> {

    Optional<Installation> findByGithubInstallationId(Long githubInstallationId);

    Optional<Installation> findByAccountLogin(String accountLogin);
}

