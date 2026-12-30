package com.turifa.app.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.turifa.app.enums.RaffleStatus;
import com.turifa.app.enums.TicketSalesMode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "raffles", schema = "turifa")
public class Raffle {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "raffle_id")
	private Long id;

	@Column(nullable = false, length = 160)
	private String name;

	private String description;

	@Column(name = "ticket_start_number", nullable = false)
	private Integer ticketStartNumber;

	@Column(name = "ticket_end_number", nullable = false)
	private Integer ticketEndNumber;

	@Column(name = "ticket_price", nullable = false, precision = 14, scale = 2)
	private BigDecimal ticketPrice;

	@Column(name = "max_tickets_per_order", nullable = false)
	private Integer maxTicketsPerOrder;

	@Column(name = "minimum_tickets_per_order", nullable = false)
	private Integer minimumTicketsPerOrder = 1;

	@Enumerated(EnumType.STRING)
	@Column(name = "ticket_sales_mode", nullable = false, length = 20)
	private TicketSalesMode ticketSalesMode = TicketSalesMode.BOTH;

	@Column(name = "reservation_minutes", nullable = false)
	private Integer reservationMinutes;

	@Column(name = "seller_commission_percent", nullable = false, precision = 5, scale = 2)
	private BigDecimal sellerCommissionPercent;

	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, length = 3, columnDefinition = "char(3)")
	private String currency;

	@Column(name = "sales_start_at")
	private OffsetDateTime salesStartAt;

	@Column(name = "sales_end_at")
	private OffsetDateTime salesEndAt;

	@Column(name = "draw_at")
	private OffsetDateTime drawAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private RaffleStatus status;

	@Column(name = "created_by")
	private Long createdBy;

	@Column(name = "prize_image_url", length = 2048)
	private String prizeImageUrl;

	@Column(name = "created_at", nullable = false)
	private OffsetDateTime createdAt;

	@Column(name = "updated_at", nullable = false)
	private OffsetDateTime updatedAt;

	@PrePersist
	void onCreate() {
		OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
		if (createdAt == null) {
			createdAt = now;
		}
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
	}

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Integer getTicketStartNumber() {
		return ticketStartNumber;
	}

	public void setTicketStartNumber(Integer ticketStartNumber) {
		this.ticketStartNumber = ticketStartNumber;
	}

	public Integer getTicketEndNumber() {
		return ticketEndNumber;
	}

	public void setTicketEndNumber(Integer ticketEndNumber) {
		this.ticketEndNumber = ticketEndNumber;
	}

	public BigDecimal getTicketPrice() {
		return ticketPrice;
	}

	public void setTicketPrice(BigDecimal ticketPrice) {
		this.ticketPrice = ticketPrice;
	}

	public Integer getMaxTicketsPerOrder() {
		return maxTicketsPerOrder;
	}

	public void setMaxTicketsPerOrder(Integer maxTicketsPerOrder) {
		this.maxTicketsPerOrder = maxTicketsPerOrder;
	}

	public Integer getMinimumTicketsPerOrder() {
		return minimumTicketsPerOrder;
	}

	public void setMinimumTicketsPerOrder(Integer minimumTicketsPerOrder) {
		this.minimumTicketsPerOrder = minimumTicketsPerOrder;
	}

	public TicketSalesMode getTicketSalesMode() {
		return ticketSalesMode;
	}

	public void setTicketSalesMode(TicketSalesMode ticketSalesMode) {
		this.ticketSalesMode = ticketSalesMode;
	}

	public Integer getReservationMinutes() {
		return reservationMinutes;
	}

	public void setReservationMinutes(Integer reservationMinutes) {
		this.reservationMinutes = reservationMinutes;
	}

	public BigDecimal getSellerCommissionPercent() {
		return sellerCommissionPercent;
	}

	public void setSellerCommissionPercent(BigDecimal sellerCommissionPercent) {
		this.sellerCommissionPercent = sellerCommissionPercent;
	}

	public String getCurrency() {
		return currency;
	}

	public void setCurrency(String currency) {
		this.currency = currency;
	}

	public OffsetDateTime getSalesStartAt() {
		return salesStartAt;
	}

	public void setSalesStartAt(OffsetDateTime salesStartAt) {
		this.salesStartAt = salesStartAt;
	}

	public OffsetDateTime getSalesEndAt() {
		return salesEndAt;
	}

	public void setSalesEndAt(OffsetDateTime salesEndAt) {
		this.salesEndAt = salesEndAt;
	}

	public OffsetDateTime getDrawAt() {
		return drawAt;
	}

	public void setDrawAt(OffsetDateTime drawAt) {
		this.drawAt = drawAt;
	}

	public RaffleStatus getStatus() {
		return status;
	}

	public void setStatus(RaffleStatus status) {
		this.status = status;
	}

	public Long getCreatedBy() {
		return createdBy;
	}

	public void setCreatedBy(Long createdBy) {
		this.createdBy = createdBy;
	}

	public String getPrizeImageUrl() {
		return prizeImageUrl;
	}

	public void setPrizeImageUrl(String prizeImageUrl) {
		this.prizeImageUrl = prizeImageUrl;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(OffsetDateTime createdAt) {
		this.createdAt = createdAt;
	}

	public OffsetDateTime getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(OffsetDateTime updatedAt) {
		this.updatedAt = updatedAt;
	}
}
