package io.removebackground.api.admin;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface ActivityEventRepository extends JpaRepository<ActivityEvent, String> {

    List<ActivityEvent> findTop200ByOrderByAtDesc();

    @Transactional
    long deleteByAtBefore(Instant before);
}
