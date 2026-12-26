package com.agriconnect.backend.repository;

import com.agriconnect.backend.entity.SearchTopicDailyCount;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface SearchTopicDailyCountRepository extends JpaRepository<SearchTopicDailyCount, UUID> {

    interface TopicHitCount {
        String getSanitizedTopic();
        long getTotalCount();
    }

    @Modifying
    @Query(value = """
            INSERT INTO search_topic_daily_counts (sanitized_topic, bucket_date, search_count)
            VALUES (:topic, :bucketDate, 1)
            ON CONFLICT (sanitized_topic, bucket_date)
            DO UPDATE SET search_count = search_topic_daily_counts.search_count + 1,
                          updated_at = now()
            """, nativeQuery = true)
    void incrementDailyTopic(@Param("topic") String topic, @Param("bucketDate") LocalDate bucketDate);

    @Query("""
            select s.sanitizedTopic as sanitizedTopic, sum(s.searchCount) as totalCount
            from SearchTopicDailyCount s
            where s.bucketDate >= :sinceDate
            group by s.sanitizedTopic
            having sum(s.searchCount) >= :minHits
            order by sum(s.searchCount) desc, s.sanitizedTopic asc
            """)
    List<TopicHitCount> findTopTopicsSince(@Param("sinceDate") LocalDate sinceDate,
                                           @Param("minHits") long minHits,
                                           Pageable pageable);

    int deleteByBucketDateBefore(LocalDate cutoffDate);
}
