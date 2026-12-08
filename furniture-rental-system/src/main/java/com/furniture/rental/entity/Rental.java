package com.furniture.rental.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "rental")
public class Rental {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    private LocalDateTime orderDate;

    private BigDecimal totalAmount;

    private String status; // PENDING, ACTIVE, RETURNED, CANCELLED

    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "payment_id")
    private Payment payment;

    @OneToOne(cascade = CascadeType.ALL)
    @JoinColumn(name = "delivery_id")
    private Delivery delivery;

    @OneToMany(mappedBy = "rental", cascade = CascadeType.ALL)
    private List<RentalItem> items;

    @OneToMany(mappedBy = "rental", cascade = CascadeType.ALL)
    private List<Penalty> penalties;

    public Rental() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public LocalDateTime getOrderDate() {
        return orderDate;
    }

    public void setOrderDate(LocalDateTime orderDate) {
        this.orderDate = orderDate;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    private LocalDate reminderDueDate;

    private String reminderStage;

    public LocalDate getReminderDueDate() {
        return reminderDueDate;
    }

    public void setReminderDueDate(LocalDate reminderDueDate) {
        this.reminderDueDate = reminderDueDate;
    }

    public String getReminderStage() {
        return reminderStage;
    }

    public void setReminderStage(String reminderStage) {
        this.reminderStage = reminderStage;
    }

    public Payment getPayment() {
        return payment;
    }

    public void setPayment(Payment payment) {
        this.payment = payment;
    }

    public Delivery getDelivery() {
        return delivery;
    }

    public void setDelivery(Delivery delivery) {
        this.delivery = delivery;
    }

    public List<RentalItem> getItems() {
        return items;
    }

    public void setItems(List<RentalItem> items) {
        this.items = items;
    }

    public List<Penalty> getPenalties() {
        return penalties;
    }

    public void setPenalties(List<Penalty> penalties) {
        this.penalties = penalties;
    }

    @Transient
    public LocalDate getDueDate() {
        if (items == null) {
            return null;
        }
        return items.stream()
                .map(RentalItem::getEndDate)
                .filter(date -> date != null)
                .max(LocalDate::compareTo)
                .orElse(null);
    }

    @Transient
    public boolean isOverdue() {
        LocalDate due = getDueDate();
        return "ACTIVE".equals(status) && due != null && LocalDate.now().isAfter(due);
    }

    @Transient
    public BigDecimal getUnpaidPenaltyTotal() {
        if (penalties == null) {
            return BigDecimal.ZERO;
        }
        return penalties.stream()
                .filter(penalty -> !penalty.isPaid() && penalty.getAmount() != null)
                .map(Penalty::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transient
    public boolean isPenaltyDue() {
        return getUnpaidPenaltyTotal().signum() > 0;
    }
}
