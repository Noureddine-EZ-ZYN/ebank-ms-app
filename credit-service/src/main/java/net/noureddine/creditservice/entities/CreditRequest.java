package net.noureddine.creditservice.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditRequest {
    @Id
    private String id;

    @NotNull(message = "customerId is required")
    private Long customerId;

    @NotNull(message = "amount is required")
    @DecimalMin(value = "0.01", message = "amount must be greater than 0")
    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    @NotNull(message = "durationMonths is required")
    @Min(value = 1, message = "durationMonths must be at least 1")
    @Max(value = 480, message = "durationMonths must not exceed 480")
    private Integer durationMonths;

    @NotBlank(message = "type is required")
    private String type;

    @Enumerated(EnumType.STRING)
    private CreditStatus status;

    private LocalDateTime createdAt;

    private LocalDateTime decisionAt;

    @Size(max = 500, message = "decisionComment must not exceed 500 characters")
    private String decisionComment;
}
