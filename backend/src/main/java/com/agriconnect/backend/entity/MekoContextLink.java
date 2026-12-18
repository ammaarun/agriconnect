package com.agriconnect.backend.entity;

import com.agriconnect.backend.enums.MekoContextScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "meko_context_links")
public class MekoContextLink extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "context_scope", nullable = false, length = 40)
    private MekoContextScope contextScope;

    @Column(name = "datapack_id", nullable = false, length = 120)
    private String datapackId;

    @Column(name = "datapack_name", nullable = false, length = 150)
    private String datapackName;

    @Column(name = "conversation_id", length = 120)
    private String conversationId;

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public MekoContextScope getContextScope() {
        return contextScope;
    }

    public void setContextScope(MekoContextScope contextScope) {
        this.contextScope = contextScope;
    }

    public String getDatapackId() {
        return datapackId;
    }

    public void setDatapackId(String datapackId) {
        this.datapackId = datapackId;
    }

    public String getDatapackName() {
        return datapackName;
    }

    public void setDatapackName(String datapackName) {
        this.datapackName = datapackName;
    }

    public String getConversationId() {
        return conversationId;
    }

    public void setConversationId(String conversationId) {
        this.conversationId = conversationId;
    }
}
