package com.unibook.publisher.production.repository;

import com.unibook.publisher.production.entity.CoverAiAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface CoverAiAnalysisRepository extends JpaRepository<CoverAiAnalysis, UUID> {

    List<CoverAiAnalysis> findAllByOrderByCreatedAtDesc();

    List<CoverAiAnalysis> findByVerdictOrderByCreatedAtDesc(String verdict);
}
