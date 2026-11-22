package com.agriconnect.backend.entity;

import com.agriconnect.backend.enums.FarmerOrderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "farmer_order_status_history")
public class FarmerOrderStatusHistory extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "farmer_order_id", nullable = false)
    private FarmerOrder farmerOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private FarmerOrderStatus status;

    // Who made the change; null if the system did it
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "changed_by")
    private User changedBy;

    @Column(name = "note", length = 500)
    private String note;

    public FarmerOrder getFarmerOrder() {
        return farmerOrder;
    }

    public void setFarmerOrder(FarmerOrder farmerOrder) {
        this.farmerOrder = farmerOrder;
    }

    public FarmerOrderStatus getStatus() {
        return status;
    }

    public void setStatus(FarmerOrderStatus status) {
        this.status = status;
    }

    public User getChangedBy() {
        return changedBy;
    }

    public void setChangedBy(User changedBy) {
        this.changedBy = changedBy;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}