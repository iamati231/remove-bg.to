package io.removebackground.api.admin;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface UsageDayRepository extends JpaRepository<UsageDay, String> {

    /** One statement, so that parallel jobs cannot lose each other's images. */
    @Modifying
    @Transactional
    @Query(value = "INSERT INTO usage_days (id, usage_day, source, images) VALUES (:id, :day, :source, :images) "
            + "ON CONFLICT(id) DO UPDATE SET images = images + :images", nativeQuery = true)
    void add(@Param("id") String id, @Param("day") String day, @Param("source") String source,
             @Param("images") long images);

    List<UsageDay> findByDayGreaterThanEqualOrderByDayDesc(String day);
}
