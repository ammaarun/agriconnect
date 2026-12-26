package com.agriconnect.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.LocalDate;

@Entity
@Table(name = "search_topic_daily_counts")
public class SearchTopicDailyCount extends BaseEntity {

    @Column(name = "sanitized_topic", nullable = false, length = 80)
    private String sanitizedTopic;

    @Column(name = "bucket_date", nullable = false)
    private LocalDate bucketDate;

    @Column(name = "search_count", nullable = false)
    private int searchCount = 1;

    public String getSanitizedTopic() {
        return sanitizedTopic;
    }

    public void setSanitizedTopic(String sanitizedTopic) {
        this.sanitizedTopic = sanitizedTopic;
    }

    public LocalDate getBucketDate() {
        return bucketDate;
    }

    public void setBucketDate(LocalDate bucketDate) {
        this.bucketDate = bucketDate;
    }

    public int getSearchCount() {
        return searchCount;
    }

    public void setSearchCount(int searchCount) {
        this.searchCount = searchCount;
    }
}
