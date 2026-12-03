package com.example.pinkok_backend.repository;

import com.example.pinkok_backend.entity.AiRequestLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AiRequestLinkRepository extends JpaRepository<AiRequestLink, Long> {

    List<AiRequestLink> findAllByAiRequest_IdOrderByDisplayOrderAsc(Long aiRequestId);

    List<AiRequestLink> findAllByAiRequest_IdInOrderByAiRequest_IdAscDisplayOrderAsc(Collection<Long> aiRequestIds);
}
